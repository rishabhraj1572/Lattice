package app.lattice.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Pairing codes are single-use credentials. Never include a raw input or response in an error. */
object ConnectionInput {
    class Pairing(val urls: List<HttpUrl>, val code: String) {
        override fun toString() = "Pairing([redacted])"
    }
    fun pairing(raw: String, allowLocalHttp: Boolean = false): Pairing? {
        val text = raw.trim()
        require(text.length <= 16_384) { "This connection input is too long." }
        require(text.none { it.isISOControl() && it !in "\n\r\t" }) { "This connection input is invalid." }
        if (text.startsWith("{")) {
            val payload = try { wireJson.parseToJsonElement(text) as? JsonObject } catch (_: Exception) { null } ?: invalid()
            val code = (payload["code"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
            val urls = payload["urls"] as? JsonArray ?: invalid()
            require(validCode(code) && urls.size in 1..8) { "This QR code is not a valid OpenCode pairing code." }
            val addresses = urls.map { value ->
                val rawAddress = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: invalid()
                address(rawAddress, allowLocalHttp)
            }.distinct()
            require(addresses.all { it.encodedPath == "/" }) { "Pairing addresses must not contain an API path." }
            return Pairing(addresses, code)
        }
        require(text.none { it.isISOControl() }) { "This connection link is invalid." }
        require(text.startsWith("https://", true) || text.startsWith("http://", true)) { "Enter a complete HTTPS connection link." }
        require('\\' !in text) { "This connection link is invalid." }
        val url = text.toHttpUrlOrNull() ?: invalid()
        val segments = url.pathSegments
        val looksLikePairing = segments.firstOrNull() == "auth" && segments.getOrNull(1) == "connect"
        if (!looksLikePairing) return null
        require(url.query == null && url.fragment == null && url.username.isEmpty() && url.password.isEmpty() &&
            segments.size == 3 && validCode(segments[2]) && url.encodedPath == "/auth/connect/${segments[2]}") {
            "This connection link is incomplete or invalid. Paste or scan the complete link."
        }
        address(url.newBuilder().encodedPath("/").build().toString(), allowLocalHttp)
        return Pairing(listOf(url.newBuilder().encodedPath("/").build()), segments[2])
    }
    fun validate(profile: ServerProfile) {
        require(profile.service in listOf("OpenCode", "OpenWork")) { "Choose a supported server type." }
        require(profile.auth in listOf("None", "Basic", "Bearer")) { "Choose a supported authentication type." }
        require(profile.secret.none { it.isISOControl() } && profile.username.none { it.isISOControl() || it == ':' }) { "The authentication fields contain unsupported characters." }
        if (pairing(profile.url, profile.allowLocalHttp) == null) address(profile.url, profile.allowLocalHttp)
        require(profile.directory.isBlank() || profile.directory.startsWith('/')) { "Use an absolute server directory." }
    }
    private fun validCode(code: String) = code.length in 16..256 && code.all { it.isLetterOrDigit() && it.code < 128 || it == '_' || it == '-' }
    private fun address(raw: String, allowLocalHttp: Boolean): HttpUrl {
        require(raw.none { it.isISOControl() }) { "This connection address is invalid." }
        require('\\' !in raw && (raw.startsWith("https://", true) || raw.startsWith("http://", true))) { "Enter a complete HTTPS server address." }
        require(raw.toHttpUrlOrNull() != null) { "Enter a complete HTTPS server address or connection link." }
        return EndpointPolicy.validate(ServerProfile(url = raw, allowLocalHttp = allowLocalHttp))
    }
    private fun invalid(): Nothing = throw IllegalArgumentException("Enter a complete HTTPS server address or connection link.")
}

class ConnectionResolver(private val client: OkHttpClient = OpenCodeApi.defaultClient) {
    suspend fun resolve(input: ServerProfile, persistPaired: suspend (ServerProfile) -> Unit, progress: (String) -> Unit = {}): ServerProfile {
        ConnectionInput.validate(input)
        val pairing = ConnectionInput.pairing(input.url, input.allowLocalHttp)
        var profile = input
        if (pairing != null) {
            progress("Authenticating connection link…")
            var unreachable = false
            var redeemed: ServerProfile? = null
            for (address in pairing.urls) {
                currentCoroutineContext().ensureActive()
                val url = address.newBuilder().addPathSegments("auth/connect").addPathSegment(pairing.code).build()
                // Once dispatch begins, cancellation must not discard a one-use credential before it is saved.
                // A short transport deadline bounds this critical region; navigation itself remains responsive.
                withContext(NonCancellable) {
                    val result = try {
                        exchange(Request.Builder().url(url).header("Accept", "application/json").build(), pairing = true)
                    } catch (e: ApiFailure) {
                        if(e.status in listOf(401,403,410)) throw ApiFailure(410,"This connection link expired or was already used. Generate a new link and try again.")
                        throw e
                    } catch (e: ConnectionAttemptFailure) {
                        if(e.mayHaveReachedServer) throw ApiFailure(0,"Authentication was interrupted after the link was sent. It may have been used. Generate a new link; Lattice will not replay this one.")
                        unreachable = true
                        null
                    }
                    if(result != null) {
                        val token = (result["token"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
                        require(token.isNotBlank() && token.length <= 8192 && token.none { it.isISOControl() }) { "The server returned an invalid pairing response. Generate a new connection link." }
                        val paired = input.copy(url = address.toString().trimEnd('/'), auth = "Basic", username = "opencode", secret = token,
                            service = "OpenCode", openworkUrl = "", workspaceId = "")
                        try { persistPaired(paired) } catch (_: Exception) {
                            throw IllegalStateException("The link authenticated, but its credential could not be saved securely. Do not retry that link. Check device storage and generate a new link.")
                        }
                        redeemed = paired
                    }
                }
                if(redeemed != null) break
            }
            profile = redeemed ?: throw ApiFailure(0, if (unreachable) "Cannot reach the pairing server. Check your network; the code may still be valid."
                else "The connection link could not be authenticated.")
            currentCoroutineContext().ensureActive()
        }
        if (profile.service == "OpenWork") {
            progress("Finding OpenWork workspaces…")
            val host = profile.openworkUrl.ifBlank { profile.url }.trimEnd('/')
            val workspaces = workspaces(profile.copy(url = host))
            require(workspaces.isNotEmpty()) { "This OpenWork host has no accessible workspaces." }
            val selected = if (profile.workspaceId.isBlank()) workspaces.first() else workspaces.find { it.id == profile.workspaceId }
                ?: throw IllegalStateException("The selected workspace is no longer available. Choose another workspace.")
            profile = profile.copy(url = selected.apiUrl, directory = selected.directory, openworkUrl = host, workspaceId = selected.id)
        }
        progress("Checking server compatibility…")
        return profile
    }
    suspend fun workspaces(profile: ServerProfile): List<Workspace> {
        val base = EndpointPolicy.validate(profile.copy(url = profile.openworkUrl.ifBlank { profile.url }))
        val url = base.newBuilder().addPathSegment("workspaces").build()
        val request = Request.Builder().url(url).header("Accept", "application/json")
        profile.authenticate(request)
        val result = exchange(request.build())
        val items = (result["items"] as? JsonArray) ?: (result["workspaces"] as? JsonArray)
            ?: throw IllegalArgumentException("This address did not return an OpenWork workspace list.")
        return items.mapNotNull { raw ->
            val w = raw.o(); val id = w["id"].s()
            if (!id.matches(Regex("[A-Za-z0-9_-]{1,128}"))) null else Workspace(id, w["name"].s().ifBlank { "Workspace" },
                w["opencode"].o()["directory"].s(w["path"].s()),
                base.newBuilder().addPathSegment("workspace").addPathSegment(id).addPathSegment("opencode2").build().toString().trimEnd('/'))
        }.distinctBy { it.id }
    }
    private class ConnectionAttemptFailure(val mayHaveReachedServer: Boolean): IOException("The connection server could not be reached.")
    private suspend fun exchange(request: Request, pairing: Boolean = false): JsonObject = suspendCancellableCoroutine { continuation ->
        val dispatched = AtomicBoolean(false)
        val builder = client.newBuilder().followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .eventListener(object: EventListener() { override fun requestHeadersStart(call: Call) { dispatched.set(true) } })
        if(pairing) builder.callTimeout(15,TimeUnit.SECONDS).readTimeout(15,TimeUnit.SECONDS)
        val call = builder.build().newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object: Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(ConnectionAttemptFailure(dispatched.get()))
            }
            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    try {
                        if (!r.isSuccessful) throw ApiFailure(r.code, when (r.code) {
                            in 300..399 -> "The connection server redirected unexpectedly. Use a fresh complete connection link or the final API address."
                            401,403,410 -> "The connection expired or authentication was refused."
                            else -> "Connection request failed (HTTP ${r.code})."
                        })
                        val contentType = r.body?.contentType()
                        require(contentType?.subtype == "json" || contentType?.subtype?.endsWith("+json") == true) { "The server did not return a compatible JSON connection response." }
                        val limit = if(pairing) 16 * 1024 else 1024 * 1024
                        val bytes = r.body?.byteStream()?.readBounded(limit + 1) ?: ByteArray(0)
                        require(bytes.size <= limit) { "The server returned an oversized connection response." }
                        val result = try { wireJson.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as? JsonObject }
                            catch (_: Exception) { null }
                        require(result != null) { "The server did not return a compatible JSON connection response." }
                        if (continuation.isActive) continuation.resume(result)
                    } catch (e: Exception) {
                        val safe = if(e is IOException && e !is ApiFailure) ConnectionAttemptFailure(dispatched.get()) else e
                        if (continuation.isActive) continuation.resumeWithException(safe)
                    }
                }
            }
        })
    }
}

internal fun ServerProfile.authenticate(builder: Request.Builder) {
    when (auth) {
        "Basic" -> builder.header("Authorization", Credentials.basic(username, secret))
        "Bearer" -> builder.header("Authorization", "Bearer $secret")
    }
}
