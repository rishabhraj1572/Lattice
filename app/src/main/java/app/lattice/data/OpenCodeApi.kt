package app.lattice.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.sse.*

class ApiFailure(val status: Int, message: String) : IOException(message)
data class SessionPage(val sessions: List<ChatSession>,val next: String)
object EndpointPolicy {
    fun validate(profile: ServerProfile): HttpUrl {
        val u = try { profile.url.trim().toHttpUrl() } catch (_: IllegalArgumentException) { throw IllegalArgumentException("Enter a complete HTTPS server address.") }
        require(u.username.isEmpty() && u.password.isEmpty()) { "Use the authentication fields, not credentials in the URL." }
        require(u.query == null && u.fragment == null) { "The server URL cannot contain a query or fragment." }
        val h = u.host
        val octets = h.split('.').mapNotNull { it.toIntOrNull() }
        val privateHost = h == "localhost" || h == "::1" || (octets.size == 4 && octets.all { it in 0..255 } &&
            (octets[0] == 10 || octets[0] == 127 || octets[0] == 192 && octets[1] == 168 || octets[0] == 172 && octets[1] in 16..31))
        require(u.isHttps || profile.allowLocalHttp && privateHost) { "HTTPS is required. Explicitly allow HTTP only for a private IP or localhost." }
        require(profile.directory.isBlank() || profile.directory.startsWith('/')) { "Use an absolute server directory." }
        require(u.pathSegments.windowed(2).none { it == listOf("auth","connect") }) { "Authenticate this connection link before using it as an API address." }
        return u
    }
}

class OpenCodeApi(val profile: ServerProfile, private val client: OkHttpClient = defaultClient) {
    companion object {
        val defaultClient = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS)
            // The real tunnel can close an idle HTTP/1 connection without a FIN visible
            // to OkHttp. An 8 s reuse failed before response headers in the read-only
            // Phase 4 probe; retain burst reuse, but retire idle sockets after 1 s.
            // Never make mutation replay the recovery mechanism.
            .connectionPool(ConnectionPool(5,1,TimeUnit.SECONDS))
            .callTimeout(60, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
    }
    private val base = EndpointPolicy.validate(profile).toString().trimEnd('/')
    lateinit var connection: Connection
        private set
    fun restoreConnection(value: Connection) { connection = value }
    private fun request(path: String, method: String, body: JsonElement?, scoped: Boolean, query: Map<String,String>,streamingBody: RequestBody? = null): Request {
        val u = "$base/${path.trimStart('/')}".toHttpUrl().newBuilder()
        query.forEach { (k,v) -> u.addQueryParameter(k,v) }
        if (scoped && profile.directory.isNotBlank()) {
            u.addQueryParameter(if (::connection.isInitialized && connection.engine == Engine.V2) "location[directory]" else "directory", profile.directory)
        }
        val b = Request.Builder().url(u.build()).header("Accept", "application/json")
        profile.authenticate(b)
        b.method(method, if (method in listOf("GET","HEAD")) null else streamingBody ?: (body ?: obj()).toString().toRequestBody("application/json".toMediaType()))
        return b.build()
    }
    suspend fun call(path: String, method: String = "GET", body: JsonElement? = null, scoped: Boolean = true, query: Map<String,String> = emptyMap(),streamingBody: RequestBody? = null): JsonElement {
        val req = request(path,method,body,scoped,query,streamingBody)
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(req)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
                override fun onResponse(call: Call, response: Response) {
                    response.use { r ->
                        try {
                            if (!r.isSuccessful) throw ApiFailure(r.code, when (r.code) {
                                401,403 -> "Authentication failed. Check this server's credentials."
                                404 -> "This endpoint is not available on the server."
                                 409 -> "The server is busy or the request has already been settled. Refresh before retrying."
                                 413 -> "The server or tunnel rejected the request size (HTTP 413). Remove attachments or reduce their size; Lattice will not split or retry the request."
                                 400,415,422 -> "The server rejected this request (HTTP ${r.code}). Review the selected model and attachment support before retrying."
                                else -> "Server request failed (HTTP ${r.code})."
                            })
                            val text = r.body?.string().orEmpty()
                            val value = if (text.isBlank()) JsonNull else try { wireJson.parseToJsonElement(text) } catch (_: Exception) { throw ApiFailure(502,"Expected the OpenCode JSON API, but received another page. Check the base URL.") }
                            if (cont.isActive) cont.resume(value)
                        } catch (e: Exception) { if (cont.isActive) cont.resumeWithException(e) }
                    }
                }
            })
        }
    }
    suspend fun connect(): Connection {
        var info: JsonElement? = null
        try { info = call("/api/info", scoped = false) } catch (e: ApiFailure) { if (e.status == 401 || e.status == 403) throw e }
        val v2 = info.o()["version"].s().startsWith("2.")
        val version = if (v2) info.o()["version"].s() else {
            val health = call("/global/health", scoped = false).o()
            if (!health["healthy"].b()) throw ApiFailure(502,"This address is not a healthy supported OpenCode server.")
            health["version"].s()
        }
        val schema = call(if(v2) "/openapi.json" else "/doc", scoped = false).o()
        val paths = schema["paths"].o().keys
        require((if (v2) "/api/session" else "/session") in paths) { "The server contract does not expose compatible sessions." }
        val engine = if(v2) Engine.V2 else Engine.V1
        // The installed V1 compatibility evaluator does not reliably honor its advertised
        // session rules. Keep its inventory/history adapter, but never promise safe modes.
        val clientIds = schema["paths"].o()["/api/session/{sessionID}/prompt"].o()["post"].o()["requestBody"].o()["content"].o()["application/json"].o()["schema"].o()["properties"].o().containsKey("id")
        return Connection(engine,version,paths,engine == Engine.V2 && ConversationPolicy.supported(schema,engine),clientIds).also { connection = it }
    }
    private suspend fun pages(path: String, query: Map<String,String> = emptyMap(), scoped: Boolean = false): List<JsonElement> {
        val result = mutableListOf<JsonElement>(); val seen = mutableSetOf<String>(); var cursor = ""
        do {
            val q = query + if (cursor.isEmpty()) mapOf("limit" to "100", "order" to "desc") else mapOf("limit" to "100", "cursor" to cursor)
            val x = call(path, scoped = scoped, query = q)
            result.addAll(x.unwrap().a())
            cursor = x.o()["cursor"].o()["next"].s()
            check(cursor.isBlank() || seen.add(cursor)) { "The server repeated a pagination cursor." }
            check(seen.size <= 1000) { "This history exceeds the safe page limit. Narrow the selected project." }
        } while (cursor.isNotBlank())
        return result
    }
    suspend fun sessions(archived: Boolean = false): List<ChatSession> = if(connection.engine == Engine.V2) {
        pages("/api/session", mapOf("archived" to archived.toString()) + if(profile.directory.isNotBlank()) mapOf("directory" to profile.directory) else emptyMap()).map(Wire::session)
    } else call("/session",query = mapOf("limit" to "1000")).a().map(Wire::session).filter { it.archived == archived }
    suspend fun sessionPage(archived: Boolean = false,search: String = "",cursor: String = ""): SessionPage {
        if(connection.engine != Engine.V2) return SessionPage(sessions(archived).filter { search.isBlank() || it.title.contains(search,true) },"")
        val q = mutableMapOf("archived" to archived.toString(),"limit" to "50")
        if(cursor.isNotBlank()) q["cursor"] = cursor else q["order"] = "desc"
        if(search.isNotBlank()) q["search"] = search
        if(profile.directory.isNotBlank()) q["directory"] = profile.directory
        val result = call("/api/session",scoped = false,query = q)
        return SessionPage(result.unwrap().a().map(Wire::session),result.o()["cursor"].o()["next"].s())
    }
    suspend fun message(sessionId: String,messageId: String): ChatMessage = Wire.message(call("${connection.prefix}/session/$sessionId/message/$messageId").unwrap(),connection.engine)
    suspend fun messages(id: String): List<ChatMessage> {
        val raw = if(connection.engine == Engine.V2) pages("/api/session/$id/message") else call("/session/$id/message",query = mapOf("limit" to "1000")).a()
        return raw.map { Wire.message(it,connection.engine) }.filter { it.id.isNotBlank() && !it.isConfiguration }.distinctBy { it.id }.sortedWith(compareBy<ChatMessage> { it.time }.thenBy { it.id })
    }
    suspend fun session(id: String) = Wire.session(call("${connection.prefix}/session/$id"))
    suspend fun create(model: ModelChoice?, agent: String, variant: String, parentId: String? = null, mode: ConversationMode? = null,temporary: Boolean = false): ChatSession {
        if(mode != null) require(connection.sessionPolicies) { "This server cannot enforce session-scoped Chat/Work permissions. Update the server before sending from Lattice." }
        val b = obj("model" to model?.ref(variant),"agent" to agent.takeIf { it.isNotBlank() }?.j(),"parentID" to parentId?.j(),
            (if(connection.engine == Engine.V2) "permissions" else "permission") to mode?.let { ConversationPolicy.rules(it,connection.engine) },
            "metadata" to if(temporary) ConversationPolicy.metadata(obj("latticeTemporary" to JsonPrimitive(true)),mode ?: ConversationMode.Chat) else mode?.let { ConversationPolicy.metadata(obj(),it) },
            "location" to if(connection.engine == Engine.V2 && profile.directory.isNotBlank()) obj("directory" to profile.directory.j()) else null)
        return Wire.session(call("${connection.prefix}/session","POST",b))
    }
    suspend fun prepareMode(id: String, mode: ConversationMode): ChatSession {
        require(connection.sessionPolicies) { "This server cannot enforce session-scoped Chat/Work permissions. Update the server before sending from Lattice." }
        val original = coroutineScope {
            val running = async { active() }; val detail = async { call("${connection.prefix}/session/$id").unwrap().o() }
            require(id !in running.await()) { "This conversation is still running. Stop it or wait before changing its mode or sending again." }
            detail.await()
        }
        if(!ConversationPolicy.verified(original,mode)) {
            call("${connection.prefix}/session/$id","PATCH",obj(
                "metadata" to ConversationPolicy.metadata(original["metadata"].o(),mode),
                (if(connection.engine == Engine.V2) "permissions" else "permission") to ConversationPolicy.rules(mode,connection.engine)))
        } else return Wire.session(original) // Already-authoritative read-back; no policy mutation skipped.
        val verified = call("${connection.prefix}/session/$id").unwrap().o()
        check(ConversationPolicy.verified(verified,mode)) { "The server did not retain the selected mode's permissions. Nothing was sent." }
        return Wire.session(verified)
    }
    suspend fun discover(): Discovery = coroutineScope {
        val models = async { Wire.models(call(if(connection.engine == Engine.V2) "/api/model" else "/provider"),connection.engine) }
        val agents = async { call("${connection.prefix}/agent").unwrap().a().filter { !it.o()["hidden"].b() && it.o()["mode"].s() != "subagent" }.map { AgentChoice(it.o()["id"].s(it.o()["name"].s()),it.o()["name"].s(),it.o()["description"].s()) } }
        val projects = async { if (profile.openworkUrl.isNotBlank()) ConnectionResolver(client).workspaces(profile) else call("${connection.prefix}/project",scoped = false).unwrap().a().map { val x = it.o(); val d = x["canonical"].s(x["worktree"].s()); Workspace(x["id"].s(),x["name"].s().ifBlank { d.substringAfterLast('/').ifBlank { "Default project" } },d) } }
        val commands = async { val p = "${connection.prefix}/command"; if(connection.supports(p)) call(p).unwrap().a().map { it.o()["name"].s(it.o()["id"].s()) } else emptyList() }
        val skills = async { val p = "${connection.prefix}/skill"; if(connection.supports(p)) call(p).unwrap().a().map { it.o()["name"].s(it.o()["id"].s()) } else emptyList() }
        Discovery(models.await(), agents.await(),projects.await(),commands.await(),skills.await())
    }
    suspend fun send(id: String, text: String, files: List<Attachment>, model: ModelChoice?, agent: String, variant: String,
        messageId: String? = null,onProgress: (Long,Long) -> Unit = { _,_ -> },onPrompt: () -> Unit = {}): String {
        AttachmentPolicy.validate(files)
        return if(connection.engine == Engine.V2) {
            if(model != null) call("/api/session/$id/model","POST",obj("model" to model.ref(variant)))
            if(agent.isNotBlank()) call("/api/session/$id/agent","POST",obj("agent" to agent.j()))
            onPrompt()
            call("/api/session/$id/prompt","POST",streamingBody = StreamingPrompt(obj("id" to messageId?.takeIf { connection.clientMessageIds }?.j(),"text" to text.j()),files,progress = onProgress)).unwrap().o()["id"].s()
        } else {
            onPrompt()
            call("/session/$id/prompt_async","POST",streamingBody = StreamingPrompt(obj("text" to text.j(),
                "model" to model?.let { obj("providerID" to it.providerId.j(),"modelID" to it.id.j()) },"agent" to agent.takeIf { it.isNotBlank() }?.j(),"variant" to variant.takeIf { it.isNotBlank() }?.j()),files,Engine.V1,onProgress)).unwrap().o()["id"].s()
        }
    }
    suspend fun rename(id: String,title: String) { call("${connection.prefix}/session/$id","PATCH",obj("title" to title.j())) }
    suspend fun archive(id: String, archived: Boolean) {
        call("${connection.prefix}/session/$id","PATCH",if(connection.engine == Engine.V2) obj("archived" to JsonPrimitive(archived)) else obj("time" to obj("archived" to JsonPrimitive(if(archived) System.currentTimeMillis() else 0))))
    }
    suspend fun delete(id: String) { call("${connection.prefix}/session/$id","DELETE") }
    suspend fun stop(id: String) { call("${connection.prefix}/session/$id/${if(connection.engine == Engine.V2) "interrupt" else "abort"}","POST") }
    suspend fun fork(id: String, before: String? = null): ChatSession = Wire.session(call("${connection.prefix}/session/$id/fork","POST",obj((if(connection.engine == Engine.V2) "before" else "messageID") to before?.j())))
    suspend fun forkThrough(id: String,messageId: String): ChatSession {
        val history = messages(id)
        val index = history.indexOfFirst { it.id == messageId }
        require(index >= 0) { "The selected message is no longer in this conversation. Refresh before branching." }
        require(connection.engine == Engine.V2) { "Selected-message branching requires a compatible V2 server." }
        return fork(id,history.getOrNull(index+1)?.id).also {
            check(it.id.isNotBlank() && it.id != id && it.forkSourceId == id) {
                "The server did not confirm a new branch from this conversation. Refresh before branching again."
            }
        }
    }
    suspend fun replaceTail(id: String,messageId: String,expectedLastId: String) {
        require(connection.engine == Engine.V2 && connection.supports("/api/session/{sessionID}/revert/stage") &&
            connection.supports("/api/session/{sessionID}/revert/commit")) { "This server cannot replace a turn in the same conversation. No branch was created." }
        val history = messages(id)
        require(history.lastOrNull()?.id == expectedLastId && history.any { it.id == messageId }) {
            "This conversation changed since you selected the turn. Refresh and review it before replacing messages."
        }
        val staged = call("/api/session/$id/revert/stage","POST",obj("messageID" to messageId.j(),"files" to JsonPrimitive(false))).unwrap().o()
        check(staged["messageID"].s() == messageId) { "The server did not confirm the selected boundary. No replacement was submitted." }
        // Never replay an uncertain commit. The caller retains recovery text and asks for review.
        call("/api/session/$id/revert/commit","POST")
    }
    suspend fun approvals(): List<Approval> = call(if(connection.engine == Engine.V2) "/api/permission/request" else "/permission").unwrap().a().map { raw -> val x = raw.o(); Approval(x["id"].s(),x["sessionID"].s(),x["action"].s(x["permission"].s()),x["resources"].a().ifEmpty { x["patterns"].a() }.map { it.s() },x["message"].s()) }
    suspend fun approve(a: Approval,decision: String) {
        require(decision in setOf("reject","once","always")) { "Unknown approval decision." }
        // An affirmative approval is durable for the server's matching action/resource scope.
        val remembered = if(decision == "reject") "reject" else "always"
        call(if(connection.engine == Engine.V2) "/api/session/${a.sessionId}/permission/${a.id}/reply" else "/permission/${a.id}/reply","POST",obj((if(connection.engine == Engine.V2) "decision" else "reply") to remembered.j()))
    }
    suspend fun forms(id: String): List<PendingForm> = if(connection.engine == Engine.V2) call("/api/session/$id/form").unwrap().a().map { val x = it.o(); PendingForm(x["id"].s(),x["sessionID"].s(),x["title"].s(),x["fields"].a()) } else call("/question").a().filter { it.o()["sessionID"].s() == id }.map { val x = it.o(); PendingForm(x["id"].s(),id,"Question from your agent",x["questions"].a(),true) }
    suspend fun reply(form: PendingForm,answer: JsonElement) {
        call(if(form.legacy) "/question/${form.id}/reply" else "/api/session/${form.sessionId}/form/${form.id}/reply","POST",obj((if(form.legacy) "answers" else "answer") to answer))
    }
    suspend fun reject(form: PendingForm) {
        call(if(form.legacy) "/question/${form.id}/reject" else "/api/session/${form.sessionId}/form/${form.id}",if(form.legacy) "POST" else "DELETE")
    }
    suspend fun active(): Set<String> {
        val x = call(if(connection.engine == Engine.V2) "/api/session/active" else "/session/status",scoped = false).unwrap().o()
        return x.filter { (_,v) -> connection.engine == Engine.V2 || v.o()["type"].s() != "idle" }.keys
    }
    suspend fun diff(id: String): JsonElement = call("${connection.prefix}/session/$id/diff")
    suspend fun command(id: String,name: String,args: String) {
        val body = if(connection.engine == Engine.V2) obj("name" to name.j(),"text" to args.j()) else obj("command" to name.j(),"arguments" to args.j())
        call("${connection.prefix}/session/$id/command","POST",body)
    }
    fun events() = callbackFlow<JsonObject> {
        val streamClient = client.newBuilder().readTimeout(0,TimeUnit.MILLISECONDS).callTimeout(0,TimeUnit.MILLISECONDS).build()
        val req = request("${connection.prefix}/event","GET",null,true,emptyMap()).newBuilder().header("Accept","text/event-stream").build()
        val source = EventSources.createFactory(streamClient).newEventSource(req,object: EventSourceListener() {
            override fun onOpen(eventSource: EventSource,response: Response) { if(trySend(obj("type" to "lattice.connected".j())).isFailure) close(IOException("Live buffer full; reconciling.")) }
            override fun onEvent(eventSource: EventSource,id: String?,type: String?,data: String) {
                val received = android.os.SystemClock.elapsedRealtimeNanos()
                try {
                    val x = wireJson.parseToJsonElement(data).o(); val payload = if(x["payload"] is JsonObject) x["payload"].o() else x
                    val identified = if(payload["id"] == null && !id.isNullOrBlank()) JsonObject(payload + ("id" to id.j())) else payload
                    val event = JsonObject(identified + ("_receivedNanos" to JsonPrimitive(received)))
                    if(trySend(event).isFailure) close(IOException("Live buffer full; reconnecting for an authoritative snapshot."))
                } catch(_: Exception) { close(IOException("Invalid event received; reconnecting for a fresh snapshot.")) }
            }
            override fun onClosed(eventSource: EventSource) { close(IOException("Event stream closed.")) }
            override fun onFailure(eventSource: EventSource,t: Throwable?,response: Response?) { close(ApiFailure(response?.code ?: 0, if(response?.code == 401) "Authentication expired." else "Live connection interrupted.")) }
        })
        awaitClose { source.cancel() }
    }
}
