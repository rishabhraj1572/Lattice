package app.lattice

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lattice.data.*
import java.io.IOException
import kotlin.random.Random
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

data class ChatState(
    val ready: Boolean = false, val profiles: List<ServerProfile> = emptyList(), val profile: ServerProfile? = null,
    val connection: Connection? = null, val status: String = "Not connected", val connected: Boolean = false, val loading: Boolean = false,
    val connecting: Boolean = false,
    val sessions: List<ChatSession> = emptyList(), val current: ChatSession? = null, val messages: List<ChatMessage> = emptyList(),
    val discovery: Discovery = Discovery(emptyList(),emptyList(),emptyList(),emptyList(),emptyList()),
    val model: ModelChoice? = null, val agent: String = "", val variant: String = "", val draft: String = "", val attachments: List<Attachment> = emptyList(),
    val mode: ConversationMode = ConversationMode.Chat, val activeSessions: Set<String> = emptySet(),
    val busy: Boolean = false, val sending: Boolean = false, val sendingToken: String = "", val error: String? = null, val notice: String? = null,
    val approvals: List<Approval> = emptyList(), val forms: List<PendingForm> = emptyList(), val archived: Boolean = false,
    val theme: String = "System", val textSize: String = "Default", val cacheEnabled: Boolean = true, val pinned: Set<String> = emptySet(),
    val taskNotifications: Boolean = false, val watchingTasks: Boolean = false,
    val displayName: String = "",
    val conversationKey: String = "new", val deliveries: List<DeliveryRecord> = emptyList(), val diagnostics: Boolean = false,
    val draftRevision: Long = 0L,
    val replacement: TailReplacement? = null,
    val temporary: Boolean = false,
    val preparingAttachments: Boolean = false,val preparationProgress: String = "",val attachmentError: String? = null,
    val uploadProgress: Float? = null,
    val privacyChanging: Boolean = false,
    val attachmentWarningAcknowledged: Boolean = false,val dictationWarningAcknowledged: Boolean = false,
    val historyQuery: String = "",val historyCursor: String = "",val historyLoading: Boolean = false,val historyRefreshing: Boolean = false,
    val unreadSessions: Set<String> = emptySet(),
    val unreadRevision: Long = 0,
) {
    internal fun ownsDraft(expected: ChatState) = draftRevision == expected.draftRevision && draft == expected.draft &&
        profile?.id == expected.profile?.id && conversationKey == expected.conversationKey
    internal fun withoutConnection(profiles: List<ServerProfile>) = ChatState(ready = true,profiles = profiles,
        theme = theme,textSize = textSize,cacheEnabled = cacheEnabled,taskNotifications = taskNotifications,
        displayName = displayName,diagnostics = diagnostics,draftRevision = draftRevision + 1,
        attachmentWarningAcknowledged = attachmentWarningAcknowledged,dictationWarningAcknowledged = dictationWarningAcknowledged)
}
class ChatViewModel internal constructor(application: Application,private val sendPersistence: SendPersistence): AndroidViewModel(application) {
    constructor(application: Application): this(application,SettingsSendPersistence((application as LatticeApplication).settings))
    private val app = application as LatticeApplication
    private val _state = MutableStateFlow(ChatState())
    val state = _state.asStateFlow()
    private var api: OpenCodeApi? = null
    private var connectJob: Job? = null
    private var streamJob: Job? = null
    private val eventReadiness = EventReadiness()
    private var messageJob: Job? = null
    private var reconciliationJob: Job? = null
    private val drafts = DraftStore(viewModelScope,{ app.settings.string(it) },sendPersistence::writeDraft,app.settings::clearDrafts,
        onFailure = { showError("Your latest draft could not be saved on this device. Keep the app open and try again.") })
    private var draftGeneration = 0
    private var foreground = false
    private var epoch = 0
    private var viewGeneration = 0
    private var preferenceGeneration = 0
    private val attachmentRequests = AttachmentRequests()
    private val attachmentStore = AttachmentStore(application)
    private val attachmentWrites = Mutex()
    private var attachmentJob: Job? = null
    private var retryAttachments: List<Uri> = emptyList()
    val attachmentInstance = java.util.UUID.randomUUID().toString()
    private var sendJob: Job? = null
    private val temporarySubmissions = mutableSetOf<String>()
    private val pendingSessions = PendingSends()
    private val refreshLock = Mutex()
    private var lastRefresh = 0L
    private var pendingRefresh: Job? = null
    private var refreshRequested = false
    private var historyJob: Job? = null
    private var historyGeneration = 0L
    private val historyCursors = mutableSetOf<String>()
    private var historyPages = 1
    private var historyRefreshAgain = false
    private var deviceReads = DeviceReadLedger()
    private var deviceReadScope = ""
    private var unreadJob: Job? = null
    private val unreadQueue = linkedSetOf<String>()
    private var privacyJob: Job? = null
    private var nextRefreshDelay = 0L
    private var liveVersion = 0L
    private var activeVersion = 0L
    private val liveEvents = mutableListOf<JsonObject>()
    private val liveMessageIds = mutableSetOf<String>()
    private var liveFlush: Job? = null
    private var needsLiveSnapshot = false
    private val eventOrder = EventOrder()
    private val reads = ReadOwnership()
    private var eventSync = EventSyncPlan()
    private var eventSyncJob: Job? = null
    private val initialized = CompletableDeferred<Unit>()
    private val acceptedLinks = mutableSetOf<String>()
    private var monitorRequest: Pair<String,Set<String>>? = null
    private val onTemporaryTaskRemoved: () -> Unit = { exitTemporary() }
    init {
        app.temporaryTaskRemoved = onTemporaryTaskRemoved
        viewModelScope.launch { TaskNotifications.running.collect { running -> _state.update { it.copy(watchingTasks = running) } } }
        viewModelScope.launch {
            state.map { Triple(it.taskNotifications,it.profile?.let(LocalCache::scope),it.activeSessions) }.distinctUntilChanged().collect { syncTaskMonitor() }
        }
        viewModelScope.launch {
            try {
                val profiles = app.settings.profiles()
                val protectedFiles = profiles.flatMap { app.settings.deliveries(LocalCache.scope(it)) }.flatMap { it.files }
                withContext(Dispatchers.IO) { attachmentStore.clearTemporary(); attachmentStore.prune(protectedFiles) }
                _state.update { it.copy(ready = true,profiles = profiles,theme = app.settings.string("theme","System"),
                    textSize = app.settings.string("textSize","Default"),cacheEnabled = app.settings.string("cache","true") == "true",
                    taskNotifications = app.settings.string("taskNotifications","false") == "true",displayName = app.settings.string("displayName"),diagnostics = app.settings.string("diagnostics","false") == "true",
                    attachmentWarningAcknowledged = app.settings.string(WarningAcknowledgements.attachments) == "true",dictationWarningAcknowledged = app.settings.string(WarningAcknowledgements.dictation) == "true") }
                InteractionMetrics.enabled = state.value.diagnostics
                val active = app.settings.string("activeProfile")
                // A new ViewModel is a cold launch, not a return from Home or a
                // configuration change. Keep history/drafts, but do not reopen it.
                (profiles.find { it.id == active } ?: profiles.firstOrNull())?.let { selectProfile(it,startNewChat = true) }
            } catch (_: Exception) { _state.update { it.copy(ready = true,error = "Saved credentials could not be unlocked. Re-enter this connection; no credentials were logged.") } }
            finally { initialized.complete(Unit) }
        }
    }
    fun foreground(active: Boolean) {
        foreground = active
        if(active) { if(api != null && state.value.connection != null) { startEvents(); startReconciliation() }; monitorRequest = null; syncTaskMonitor() } else { streamJob?.cancel(); streamJob = null; reconciliationJob?.cancel(); reconciliationJob = null; eventReadiness.reset(); pendingRefresh?.cancel(); eventSyncJob?.cancel(); eventSyncJob = null; eventSync = EventSyncPlan(); flushLive(); drafts.flush() }
    }
    /** HTTP remains usable without SSE. Poll only while foreground and reconciliation is needed. */
    private fun startReconciliation() {
        if(reconciliationJob?.isActive == true || !foreground) return
        reconciliationJob = viewModelScope.launch {
            while(isActive && foreground) {
                delay(5_000)
                val s = state.value
                if(api != null && (!eventReadiness.ready || s.deliveries.isNotEmpty() && System.currentTimeMillis() - lastRefresh > 15_000)) refreshQuietly()
            }
        }
    }
    private fun syncTaskMonitor() {
        val s = state.value
        if(s.activeSessions.isEmpty()) { monitorRequest = null; return }
        if(!foreground || !s.taskNotifications) return
        val profile = s.profile?.takeIf { it.url.isNotBlank() } ?: return
        val request = LocalCache.scope(profile) to s.activeSessions
        if(request == monitorRequest) return
        monitorRequest = request
        if(!TaskNotifications.start(app,profile,s.activeSessions)) _state.update { it.copy(notice = "Task notifications could not start. Check Android notification settings and reopen Lattice. Server work continues independently.") }
    }
    fun taskNotifications(value: Boolean) = operation {
        if(value && !TaskNotifications.allowed(app)) return@operation showError("Allow Lattice notifications in Android Settings before enabling task updates.")
        app.settings.put("taskNotifications",value.toString())
        _state.update { it.copy(taskNotifications = value) }
        monitorRequest = null
        if(value) syncTaskMonitor() else TaskNotifications.stop(app)
    }
    fun openTaskNotification(profileId: String,scope: String,sessionId: String) = operation {
        initialized.await()
        val profile = app.settings.profiles().find { it.id == profileId && LocalCache.scope(it) == scope }
            ?: return@operation showError("This notification's connection is no longer saved.")
        if(state.value.profile?.let(LocalCache::scope) != scope || !state.value.connected) { selectProfile(profile); connectJob?.join() }
        val client = api?.takeIf { LocalCache.scope(it.profile) == scope } ?: return@operation
        val e = epoch; val v = viewGeneration
        if(sessionId.isNotBlank() && sessionId.length <= 256) {
            val session = client.session(sessionId)
            if(e == epoch && v == viewGeneration && api === client) openSession(session)
        }
    }
    fun selectProfile(profile: ServerProfile,save: Boolean = false,startNewChat: Boolean = false) {
        val previous = state.value
        val transition = privacyJob
        privacyJob?.cancel(); historyCursors.clear(); historyPages = 1; historyRefreshAgain = false
        attachmentJob?.cancel(); retryAttachments = emptyList()
        if(previous.temporary) discardTemporaryFiles(previous)
        drafts.flush(); val dg = draftGeneration
        attachmentRequests.invalidate()
        InteractionMetrics.clear()
        TaskNotifications.stop(app); monitorRequest = null
        epoch++; viewGeneration++; reads.clear(); historyJob?.cancel(); historyGeneration++; val e = epoch; val pg = ++preferenceGeneration
        unreadJob?.cancel(); unreadJob = null; unreadQueue.clear(); deviceReads = DeviceReadLedger(); deviceReadScope = ""
        connectJob?.cancel(); streamJob?.cancel(); reconciliationJob?.cancel(); reconciliationJob = null; messageJob?.cancel(); pendingRefresh?.cancel(); clearLive(); eventOrder.reset(true); eventSyncJob?.cancel(); eventSyncJob = null; eventSync = EventSyncPlan(); pendingSessions.clear()
        eventReadiness.reset()
        api = null
        val safePreview = profile.copy(url = "",secret = "")
        _state.update { it.copy(profile = safePreview,connection = null,status = "Connecting…",connected = false,loading = true,connecting = true,sessions = emptyList(),current = null,messages = emptyList(),error = null,notice = null,approvals = emptyList(),forms = emptyList(),draft = "",draftRevision = it.draftRevision + 1,attachments = emptyList(),busy = false,sending = false,sendingToken = "",archived = false,model = null,variant = "",agent = "",mode = ConversationMode.Chat,activeSessions = emptySet(),deliveries = emptyList(),conversationKey = "new",replacement = null,temporary = false,privacyChanging = false,preparingAttachments = false,attachmentError = null,uploadProgress = null,historyQuery = "",historyCursor = "",historyLoading = false,historyRefreshing = false,unreadSessions = emptySet()) }
        connectJob = viewModelScope.launch {
            try {
                // Reconnecting the same profile must not restore a manifest that
                // the cancelled privacy owner is still rolling back.
                transition?.join()
                val resolved = ConnectionResolver().resolve(profile,persistPaired = { paired ->
                    val profiles = app.settings.upsertProfile(paired)
                    _state.update { it.copy(profiles = profiles,profile = if(e == epoch) paired else it.profile) }
                }) { progress -> if(e == epoch) _state.update { it.copy(status = progress) } }
                if(e != epoch) return@launch
                // Persist the redeemed session before health/discovery: a one-time code must never be replayed on retry.
                val profile = resolved
                val profiles = if(save || resolved != state.value.profiles.find { it.id == resolved.id }) app.settings.upsertProfile(profile) else state.value.profiles
                if(e != epoch) return@launch
                _state.update { it.copy(profile = profile,profiles = profiles) }
                app.settings.put("activeProfile",profile.id)
                val scope = LocalCache.scope(profile)
                app.deviceReadWrite?.join()
                val savedReads = app.settings.string("deviceReads.$scope")
                if(e != epoch) return@launch
                deviceReadScope = scope
                deviceReads = runCatching { wireJson.decodeFromString(DeviceReadLedger.serializer(),savedReads) }.getOrDefault(DeviceReadLedger())
                _state.update { it.copy(unreadSessions = deviceReads.unread) }
                val cached = if(state.value.cacheEnabled) app.cache.sessions(scope) else emptyList()
                if(e != epoch) return@launch
                // Clear only the navigation pointer, never the conversation or
                // its scoped draft/files. Reconnect must not resurrect that pointer.
                if(startNewChat) app.settings.put("session.$scope","")
                val lastId = if(startNewChat) "" else app.settings.string("session.$scope")
                val last = cached.find { it.id == lastId && !it.archived }
                val cachedMessages = if(last != null && state.value.cacheEnabled) app.cache.messages(scope,last.id) else emptyList()
                val draft = if(state.value.cacheEnabled) drafts.read("draft.$scope.${last?.id ?: "new"}") else ""
                val pins = app.settings.string("pins.$scope").split('|').filter { it.isNotBlank() }.toSet()
                val deliveries = app.settings.deliveries(scope).filterNot { it.temporary }
                val replacement = readReplacement(scope,last?.id)
                if(e != epoch) return@launch
                _state.update { it.copy(profiles = profiles,sessions = cached.filterNot { s -> s.archived || s.temporary },current = last,messages = cachedMessages,draft = if(dg == draftGeneration) draft else it.draft,draftRevision = it.draftRevision + 1,pinned = pins,deliveries = deliveries,conversationKey = last?.id ?: "new",replacement = replacement) }
                val attachmentRestore = attachmentRequests.snapshot(attachmentOwner())
                val client = OpenCodeApi(profile)
                val conn = client.connect()
                if(e != epoch) return@launch
                api = client
                _state.update { it.copy(connection = conn,connected = true,status = "Syncing…") }
                runCatching { cleanupTemporary(client) }
                val restoredAttachments = if(state.value.cacheEnabled) withContext(Dispatchers.IO) { attachmentStore.load("${scope}.${last?.id ?: "new"}") } else emptyList()
                if(e == epoch && attachmentRequests.owns(attachmentRestore,attachmentOwner())) _state.update { it.copy(attachments = restoredAttachments,temporary = false,preparingAttachments = false,attachmentError = null) }
                if(foreground) { startEvents(); startReconciliation() }
                val discovery = client.discover()
                if(e != epoch) return@launch
                val modelKey = app.settings.string("model.$scope")
                val selected = discovery.models.find { it.key == modelKey }
                _state.update { it.copy(discovery = discovery,model = selected,status = "Connected",connecting = false) }
                val connectedView = viewGeneration
                restorePreferences(last,pg)
                refresh()
                if(last == null && lastId.isNotBlank()) {
                    val restored = try { client.session(lastId) } catch(x: ApiFailure) { if(x.status != 404) throw x; null }
                    if(e == epoch && restored != null && !restored.temporary && !restored.archived && state.value.current == null && dg == draftGeneration) openSession(restored)
                }
                if(e == epoch && connectedView == viewGeneration && state.value.current == null) _state.update { it.copy(loading = false) }
                if(foreground) startEvents()
            } catch(c: CancellationException) { throw c } catch(x: Exception) {
                if (e == epoch) _state.update { it.copy(loading = false,connecting = false,connected = false,status = if(it.profile?.url.isNullOrBlank()) "Connection needs a new link" else "Offline · cached history",error = friendly(x)) }
            }
        }
    }
    fun reconnect() { if(!state.value.connecting) state.value.profile?.takeIf { it.url.isNotBlank() }?.let { selectProfile(it) } }
    fun connectLink(raw: String) = viewModelScope.launch {
        initialized.await()
        try {
            require(ConnectionInput.pairing(raw) != null) { "Open a complete HTTPS connection link, or use Connect manually for a server address." }
            val fingerprint = java.security.MessageDigest.getInstance("SHA-256").digest(raw.trim().toByteArray()).joinToString("") { "%02x".format(it) }
            if(!acceptedLinks.add(fingerprint)) return@launch
            selectProfile(ServerProfile(name = "My OpenWork",url = raw.trim()),true)
        } catch(_: IllegalArgumentException) { showError("This connection link is invalid. Paste or scan a new complete HTTPS link.") }
    }
    fun forgetProfile(id: String) = viewModelScope.launch {
        val p = app.settings.removeProfile(id)
        _state.update { it.copy(profiles = p) }
        if(state.value.profile?.id == id) {
            drafts.flush()
            attachmentRequests.invalidate()
            InteractionMetrics.clear(); eventReadiness.reset()
            epoch++; reads.clear(); connectJob?.cancel(); streamJob?.cancel(); messageJob?.cancel(); pendingRefresh?.cancel(); clearLive(); pendingSessions.clear(); api = null
            unreadJob?.cancel(); unreadJob = null; unreadQueue.clear(); deviceReads = DeviceReadLedger(); deviceReadScope = ""
            TaskNotifications.stop(app); monitorRequest = null
            _state.update { it.withoutConnection(p) }
            p.firstOrNull()?.let { selectProfile(it) }
        }
    }
    fun workspace(directory: String) { state.value.profile?.let { profile ->
        val w = state.value.discovery.workspaces.find { it.id == directory && it.apiUrl.isNotBlank() }
        selectProfile(if(w != null) profile.copy(url = w.apiUrl,directory = w.directory,workspaceId = w.id) else profile.copy(directory = directory),true)
    } }
    private fun startEvents() {
        if(streamJob?.isActive == true || !foreground) return
        val client = api ?: return; val e = epoch
        streamJob = viewModelScope.launch {
            var attempt = 0
            while(isActive && e == epoch) {
                var opened = false
                val subscription = eventReadiness.reset()
                try {
                    client.events().collect { event ->
                        if(e != epoch) return@collect
                        val type = event["type"].s()
                        if(type == "lattice.connected" || type == "server.connected") {
                            if(opened) return@collect
                            opened = true
                            // Reconcile a new subscription once; never replay deltas onto its HTTP baseline.
                            clearLive(); reads.clear(); needsLiveSnapshot = true
                            eventOrder.reset()
                            eventReadiness.connected(subscription)
                            attempt = 0; _state.update { it.copy(connected = true,status = "Connected") }; scheduleRefresh(0)
                        } else {
                            val order = eventOrder.accept(event)
                            val sid = EventSync.sessionId(event)
                            if(order.reconcile && sid.isNotBlank()) {
                                if(sid == state.value.current?.id) { flushLive(); clearLive(); needsLiveSnapshot = true }
                                queueEventSync(EventSyncPlan(sessions = setOf(sid),conversations = setOf(sid),active = true))
                            }
                            if(!order.accept) return@collect
                            receiveEvent(event)
                            queueEventSync(EventSync.plan(event))
                            if(type in listOf("model.updated","provider.updated","agent.updated","config.updated","project.updated")) viewModelScope.launch { runCatching { client.discover() }.onSuccess { d -> if(e == epoch) _state.update { it.copy(discovery = d) } } }
                        }
                    }
                } catch(c: CancellationException) { throw c } catch(x: Exception) {
                    if(e != epoch) break
                    eventReadiness.reset()
                    _state.update { it.copy(connected = false,status = "Reconnecting…") }
                    if(x is ApiFailure && x.status in listOf(401,403)) { _state.update { it.copy(error = friendly(x),status = "Authentication required") }; break }
                    delay((1000L shl attempt.coerceAtMost(5)).coerceAtMost(30_000) + Random.nextLong(250)); attempt++
                }
            }
        }
    }
    private fun queueEventSync(plan: EventSyncPlan) {
        plan.sessions.forEach { reads.invalidate(ReadOwnership.session(it)); reads.invalidate("unread.$it") }
        (plan.conversations + plan.messages.map { it.first }).forEach { reads.invalidate(ReadOwnership.messages(it)); reads.invalidate("unread.$it") }
        plan.forms.forEach { reads.invalidate(ReadOwnership.forms(it)) }
        if(plan.approvals) reads.invalidate(ReadOwnership.approvals)
        if(plan.active) reads.invalidate(ReadOwnership.active)
        if(plan.history || plan.sessions.isNotEmpty() || plan.messages.isNotEmpty() || plan.conversations.isNotEmpty()) reads.invalidate(ReadOwnership.history)
        eventSync += plan
        if(eventSync.empty || eventSyncJob?.isActive == true || !foreground) return
        val client = api ?: return; val e = epoch
        eventSyncJob = viewModelScope.launch {
            try {
                while(!eventSync.empty && e == epoch && foreground) {
                    delay(80)
                    val batch = eventSync; eventSync = EventSyncPlan()
                    try { syncEvents(client,e,batch) }
                    catch(c: CancellationException) { throw c }
                    catch(_: Exception) {
                        // A bounded read retry, never a mutation replay or busy polling loop.
                        delay(1_000)
                        if(e == epoch && foreground) try { syncEvents(client,e,batch) } catch(c: CancellationException) { throw c } catch(_: Exception) { scheduleRefresh(5_000) }
                    }
                }
            } finally { if(e == epoch) eventSyncJob = null }
        }
    }
    private suspend fun syncEvents(client: OpenCodeApi,e: Int,batch: EventSyncPlan) {
        if(e != epoch || api !== client) return
        val v = viewGeneration; val generation = historyGeneration; val pg = preferenceGeneration
        val currentId = state.value.current?.id
        if(batch.history) loadHistory(reset = true)
        for(id in batch.sessions) {
            val ticket = reads.begin(ReadOwnership.session(id))
            val detail = try { client.session(id) } catch(x: ApiFailure) { if(x.status != 404) throw x; null }
            if(e != epoch || api !== client) return
            if(!reads.owns(ticket)) continue
            if(detail == null) {
                forgetUnread(id)
                reads.invalidate(ReadOwnership.messages(id)); reads.invalidate(ReadOwnership.forms(id))
                _state.update { it.copy(sessions = it.sessions.filterNot { row -> row.id == id },activeSessions = it.activeSessions - id) }
                if(v == viewGeneration && state.value.current?.id == id) {
                    newChat(); _state.update { it.copy(notice = "This conversation is no longer available on the server. Your other conversations are unchanged.") }
                }
                app.cache.messages(LocalCache.scope(client.profile),id,emptyList())
            } else {
                val hidden = app.settings.string("temporary.${LocalCache.scope(client.profile)}").split('|')
                if(e != epoch) return
                if(!reads.owns(ticket)) continue
                _state.update { s ->
                    val rows = s.sessions.filterNot { it.id == id }
                    val visible = !detail.temporary && id !in hidden && detail.archived == s.archived &&
                        (client.profile.directory.isBlank() || detail.directory == client.profile.directory)
                    val sameHistory = generation == historyGeneration
                    val rowsNow = if(sameHistory && s.historyQuery.isBlank()) (rows + if(visible) listOf(detail) else emptyList()).sortedWith(compareByDescending<ChatSession> { it.updated }.thenByDescending { it.id }) else s.sessions
                    val owns = v == viewGeneration && s.current?.id == id
                    val prefs = owns && pg == preferenceGeneration && !s.sending
                    val model = s.discovery.models.find { it.id == detail.modelId && it.providerId == detail.providerId }
                    s.copy(sessions = rowsNow,current = if(owns) detail else s.current,
                        mode = if(prefs) ConversationMode.entries.find { it.name == detail.mode } ?: s.mode else s.mode,
                        agent = if(prefs) detail.agent else s.agent,model = if(prefs) model ?: s.model else s.model,variant = if(prefs) detail.variant else s.variant)
                }
                val (ledger,changed) = deviceReads.history(listOf(detail))
                updateDeviceReads(ledger)
                if(id != state.value.current?.id && (id in changed || id in batch.conversations || batch.messages.any { it.first == id })) queueUnread(id)
                // The search API owns membership, including content matches and removals.
                if(generation == historyGeneration && state.value.historyQuery.isNotBlank()) loadHistory(reset = true)
            }
        }
        if(batch.active) {
            val ticket = reads.begin(ReadOwnership.active)
            val av = activeVersion; val active = client.active()
            if(e == epoch && av == activeVersion && reads.owns(ticket)) _state.update { it.copy(activeSessions = active,busy = it.current?.id in active) }
        }
        if(batch.approvals) {
            val ticket = reads.begin(ReadOwnership.approvals)
            val approvals = client.approvals()
            if(e == epoch && reads.owns(ticket)) _state.update { it.copy(approvals = approvals) }
        }
        if(currentId != null && v == viewGeneration && e == epoch) {
            if(currentId in batch.conversations || needsLiveSnapshot) refreshConversation(client,e,v,currentId)
            else {
                for((sid,mid) in batch.messages.filter { it.first == currentId }) {
                    val ticket = reads.begin(ReadOwnership.messages(sid))
                    val version = liveVersion
                    val message = try { client.message(sid,mid) } catch(x: ApiFailure) { if(x.status != 404) throw x; null }
                    if(e != epoch || v != viewGeneration || state.value.current?.id != sid) return
                    if(!reads.owns(ticket)) {
                        // Another message's event revokes the collection ticket too.
                        // Do not lose this requested ID when only that other ID is queued.
                        queueEventSync(EventSyncPlan(messages = setOf(sid to mid)))
                        continue
                    }
                    flushLive()
                    if(message != null) {
                        _state.update { s ->
                            // Live blocks win over a racing HTTP read; file/role/time metadata still fills in.
                            val live = s.messages.find { it.id == mid }
                            val row = if(message.role == "assistant" && mid in liveMessageIds && live != null) message.copy(blocks = live.blocks,
                                completedAt = if(version == liveVersion) maxOf(message.completedAt,live.completedAt) else live.completedAt) else message
                            s.copy(messages = EventSync.upsert(s.messages,row))
                        }
                        settleDeliveries(client,e,sid,listOf(message))
                        // A full snapshot also reconciles deleted replies and same-ID edits.
                        queueUnread(sid)
                    } else queueEventSync(EventSyncPlan(conversations = setOf(sid)))
                }
                if(currentId in batch.forms) {
                    val ticket = reads.begin(ReadOwnership.forms(currentId))
                    val forms = client.forms(currentId)
                    if(e == epoch && v == viewGeneration && reads.owns(ticket)) _state.update { it.copy(forms = forms) }
                }
            }
            if(e == epoch && v == viewGeneration && state.value.cacheEnabled && !state.value.temporary)
                app.cache.messages(LocalCache.scope(client.profile),currentId,state.value.messages)
        }
        batch.conversations.filter { it != currentId && it !in batch.sessions }.forEach(::queueUnread)
        if(e == epoch && state.value.cacheEnabled && state.value.historyQuery.isBlank()) app.cache.sessions(LocalCache.scope(client.profile),state.value.sessions)
        if(batch.conversations.isNotEmpty()) cleanupTemporary(client)
    }
    private fun receiveEvent(event: JsonObject) {
        val type = event["type"].s(); val d = (event["data"] ?: event["properties"]).o()
        val sid = EventSync.sessionId(event)
        if(sid.isBlank()) return
        val hasText = type.startsWith("session.text.") && (d["delta"].s().isNotBlank() || d["text"].s().isNotBlank()) ||
            type == "session.message.content.updated" && d["content"].a().any { it.o()["type"].s() == "text" && it.o()["text"].s().isNotBlank() }
        InteractionMetrics.received(sid,d["assistantMessageID"].s(d["messageID"].s()),type,event["_receivedNanos"].n().takeIf { it > 0 } ?: InteractionMetrics.now(),hasText)
        val started = type == "session.execution.started"
        val terminal = type == "session.idle" || type in listOf("session.execution.succeeded","session.execution.failed","session.execution.interrupted")
        if(started || terminal) {
            reads.invalidate(ReadOwnership.active)
            activeVersion++
            _state.update { s -> val active = if(started) s.activeSessions + sid else s.activeSessions - sid
                s.copy(activeSessions = active,busy = s.current?.id in active) }
        }
        if(sid != state.value.current?.id) return
        if(LiveMessages.isContent(type)) {
            // A reconnect/gap has no replay cursor. Drop ambiguous deltas until
            // the HTTP baseline marks the open block as resyncing; its ended
            // payload or terminal read will fill it without duplicate prefixes.
            if(needsLiveSnapshot) return
            d["assistantMessageID"].s(d["messageID"].s()).takeIf { it.isNotBlank() }?.let { liveMessageIds.add(it) }
            liveVersion++; liveEvents += event
            if(liveEvents.size >= 256) flushLive()
            if(liveFlush?.isActive != true) liveFlush = viewModelScope.launch { delay(8); flushLive() }
            // Only execution/idle and structural events reconcile. A reasoning/text boundary
            // is not an excuse to poll an entire conversation throughout a long stream.
        }
        if(terminal) flushLive()
    }
    private fun flushLive() {
        if(liveEvents.isEmpty()) return
        val batch = liveEvents.toList(); liveEvents.clear()
        _state.update { s -> s.current?.let { s.copy(messages = LiveMessages.reduce(s.messages,batch,it.id)) } ?: s }
    }
    private fun clearLive() {
        liveFlush?.cancel(); liveFlush = null; liveEvents.clear(); liveMessageIds.clear(); liveVersion++
    }
    private fun scheduleRefresh(delayMs: Long) {
        nextRefreshDelay = if(refreshRequested) minOf(nextRefreshDelay,delayMs) else delayMs
        refreshRequested = true
        if(pendingRefresh?.isActive == true) return
        pendingRefresh = viewModelScope.launch {
            do { val wait = nextRefreshDelay; refreshRequested = false; delay(wait); refreshQuietly() } while(refreshRequested)
        }
    }
    private suspend fun refreshQuietly() { try { refresh() } catch(c: CancellationException) { throw c } catch(_: Exception) { /* SSE retry or user refresh exposes connection state. */ } }
    private suspend fun refresh() = refreshLock.withLock {
        val client = api ?: return@withLock; val e = epoch; val s = state.value; val currentId = s.current?.id; val av = activeVersion; val v = viewGeneration
        loadHistory(reset = true,showLoading = s.loading && s.sessions.isEmpty())
        val approvalTicket = reads.begin(ReadOwnership.approvals); val activeTicket = reads.begin(ReadOwnership.active)
        val (approvals,serverActive) = coroutineScope {
            val approvals = async { client.approvals() }; val active = async { client.active() }
            approvals.await() to active.await()
        }
        if(e != epoch) return@withLock
        // A pending HTTP acknowledgment is not evidence that server execution is running.
        // Submission ownership remains independently guarded by pendingSessions/sendingToken.
        _state.update { val effectiveActive = if(av == activeVersion && reads.owns(activeTicket)) serverActive else it.activeSessions
            it.copy(approvals = if(reads.owns(approvalTicket)) approvals else it.approvals,activeSessions = effectiveActive,busy = it.current?.id in effectiveActive,connected = true,status = "Connected") }
        if(currentId != null) refreshConversation(client,e,v,currentId)
        else if(e == epoch && v == viewGeneration) needsLiveSnapshot = false
        lastRefresh = System.currentTimeMillis()
        cleanupTemporary(client)
    }
    private suspend fun refreshConversation(client: OpenCodeApi,e: Int,v: Int,currentId: String) {
        if(e != epoch || v != viewGeneration || api !== client || state.value.current?.id != currentId) return
        reads.invalidate("unread.$currentId")
        val messageTicket = reads.begin(ReadOwnership.messages(currentId))
        val formTicket = reads.begin(ReadOwnership.forms(currentId))
        val detailTicket = reads.begin(ReadOwnership.session(currentId))
        try {
                val version = liveVersion
                val (messages,forms,detail) = coroutineScope {
                    val messages = async { client.messages(currentId) }; val forms = async { client.forms(currentId) }; val detail = async { client.session(currentId) }
                    Triple(messages.await(),forms.await(),detail.await())
                }
                if(e != epoch || v != viewGeneration || state.value.current?.id != currentId) return
                // Structural invalidations/newer reads are independent of token versions.
                // Apply each resource only if its own read still owns the response.
                _state.update { it.copy(forms = if(reads.owns(formTicket)) forms else it.forms,
                    current = if(reads.owns(detailTicket)) detail else it.current,busy = currentId in it.activeSessions) }
                if(!reads.owns(messageTicket)) {
                    if(needsLiveSnapshot) queueEventSync(EventSyncPlan(conversations = setOf(currentId)))
                    return
                }
                // An HTTP snapshot racing newer SSE events must not roll live text backwards.
                val stable = version == liveVersion
                flushLive()
                val running = currentId in state.value.activeSessions
                val recovered = recoverDeliveries(currentId,state.value.messages)
                val merged = OutgoingMessages.reconcile(LiveMessages.reconcile(messages,recovered,if(running || !stable) liveMessageIds else emptySet(),running),recovered,setOfNotNull(pendingSessions.tokenFor(currentId)))
                if(stable && !running) clearLive()
                _state.update { it.copy(messages = merged,loading = false) }
                reads.invalidate("unread.$currentId")
                updateDeviceReads(deviceReads.observe(detail,messages))
                needsLiveSnapshot = false
                InteractionMetrics.reconciled(currentId,terminal = stable && !running)
                settleDeliveries(client,e,currentId,messages)
                if(e == epoch && v == viewGeneration && state.value.cacheEnabled && !state.value.temporary && !detail.temporary) app.cache.messages(LocalCache.scope(client.profile),currentId,merged)
                if(!stable && !running) queueEventSync(EventSyncPlan(conversations = setOf(currentId)))
            } catch(x: Exception) {
                if(x is CancellationException) throw x
                // Do not let a revoked snapshot's failure escape into the
                // opening action and end a newer read's loading state there.
                if(e != epoch || v != viewGeneration || api !== client || state.value.current?.id != currentId) return
                if(!reads.owns(messageTicket)) {
                    if(needsLiveSnapshot) queueEventSync(EventSyncPlan(conversations = setOf(currentId)))
                    return
                }
                if(x !is ApiFailure || x.status != 404) {
                    // Only the failed snapshot's owner may end this loader.
                    // Background/user refreshes can supersede the opening read.
                    if(e == epoch && v == viewGeneration && api === client && reads.owns(messageTicket) && state.value.current?.id == currentId)
                        _state.update { it.copy(loading = false) }
                    throw x
                }
                // A different client may delete the restored conversation while this device is away.
                // Missing server data is not a failed connection; never resurrect it from Room.
                if(e == epoch && v == viewGeneration && reads.owns(detailTicket) && reads.owns(messageTicket) && state.value.current?.id == currentId) {
                    forgetUnread(currentId)
                    newChat()
                    _state.update { it.copy(notice = "This conversation is no longer available on the server. Your other conversations are unchanged.") }
                    app.cache.messages(LocalCache.scope(client.profile),currentId,emptyList())
                }
            }
    }
    private suspend fun settleDeliveries(client: OpenCodeApi,e: Int,id: String,messages: List<ChatMessage>) {
        val confirmed = state.value.deliveries.filter { record -> record.sessionId == id && record.exactId.isNotBlank() && messages.any { it.id == record.exactId && it.role == "user" } }
        for(record in confirmed) {
            InteractionMetrics.mark(record.token,"reconciliation")
            sendPersistence.settleDelivery(LocalCache.scope(client.profile),record.token)
        }
        if(e == epoch && confirmed.isNotEmpty()) _state.update { it.copy(deliveries = it.deliveries.filterNot { r -> confirmed.any { c -> c.token == r.token } }) }
    }
    fun refreshNow() = operation { refresh() }
    /** Sidebar-only reads do not replace the current view, draft, requests or task. */
    fun refreshHistory() = loadHistory(reset = true,showRefresh = true)
    fun moreHistory() = loadHistory(reset = false)
    fun searchHistory(query: String) {
        if(state.value.historyQuery == query) return
        historyJob?.cancel(); historyGeneration++; historyCursors.clear(); historyPages = 1; historyRefreshAgain = false
        _state.update { it.copy(historyQuery = query,historyCursor = "",historyLoading = false,historyRefreshing = false,sessions = emptyList()) }
        historyJob = viewModelScope.launch { delay(250); historyJob = null; loadHistory(true,showLoading = true) }
    }
    private fun loadHistory(reset: Boolean,showRefresh: Boolean = false,showLoading: Boolean = false) {
        if(historyJob?.isActive == true) {
            if(reset) historyRefreshAgain = true
            if(showRefresh) _state.update { it.copy(historyLoading = true,historyRefreshing = true) }
            return
        }
        val client = api ?: return; val e = epoch; val generation = historyGeneration; val s = state.value
        if(!reset && s.historyCursor.isBlank()) return
        // Background invalidations (including deleting the last row) are silent.
        // Only explicit pulls, searches, initial loads and pagination show a loader.
        _state.update { it.copy(historyLoading = !reset || showRefresh || showLoading,historyRefreshing = showRefresh) }
        historyJob = viewModelScope.launch {
            val ticket = reads.begin(ReadOwnership.history)
            try {
                // Refresh only the loaded window, not the entire server history. Keeping
                // the same number of pages retains lazy-list keys/scroll after a pull.
                val pages = if(reset) historyPages else 1
                val seen = if(reset) mutableSetOf() else historyCursors.toMutableSet()
                val fresh = mutableListOf<ChatSession>(); var next = if(reset) "" else s.historyCursor; var loaded = 0
                do {
                    val page = client.sessionPage(s.archived,s.historyQuery,next)
                    check(page.next.isBlank() || page.next != next && seen.add(page.next)) { "The server repeated a history cursor." }
                    fresh += page.sessions; next = page.next; loaded++
                } while(loaded < pages && next.isNotBlank())
                val hidden = app.settings.string("temporary.${LocalCache.scope(client.profile)}").split('|').toSet()
                // Pins outside the loaded page remain reachable without eagerly loading history.
                if(reset && s.historyQuery.isBlank()) for(id in s.pinned.filter { pin -> fresh.none { it.id == pin } }) {
                    try { fresh += client.session(id) } catch(x: ApiFailure) { if(x.status != 404) throw x }
                }
                if(e != epoch || generation != historyGeneration) return@launch
                if(!reads.owns(ticket)) { historyRefreshAgain = true; return@launch }
                val rows = fresh.filter { !it.temporary && it.id !in hidden && it.archived == s.archived }
                _state.update { current ->
                    val merged = if(reset) rows else rows + current.sessions
                    current.copy(sessions = merged.distinctBy { it.id }.sortedWith(compareByDescending<ChatSession> { it.updated }.thenByDescending { it.id }),historyCursor = next)
                }
                val (ledger,changed) = deviceReads.history(rows)
                updateDeviceReads(ledger)
                changed.forEach(::queueUnread)
                historyPages = if(reset) loaded else historyPages + loaded
                historyCursors.clear(); historyCursors += seen
                if(state.value.cacheEnabled && s.historyQuery.isBlank()) app.cache.sessions(LocalCache.scope(client.profile),state.value.sessions)
            } catch(c: CancellationException) { throw c } catch(_: Exception) { if(e == epoch && generation == historyGeneration) showError("History could not refresh. Your current conversation and draft are unchanged.") }
            finally { if(e == epoch && generation == historyGeneration) {
                historyJob = null
                val continueRefresh = historyRefreshAgain && state.value.historyRefreshing
                _state.update { it.copy(historyLoading = continueRefresh,historyRefreshing = continueRefresh) }
                if(historyRefreshAgain) { historyRefreshAgain = false; loadHistory(true,showRefresh = continueRefresh) }
            } }
        }
    }
    fun newChat() = resetConversation(false)
    private fun updateDeviceReads(next: DeviceReadLedger) {
        if(deviceReadScope.isBlank() || next == deviceReads) return
        deviceReads = next
        _state.update { it.copy(unreadSessions = next.unread,unreadRevision = it.unreadRevision + 1) }
        val key = "deviceReads.$deviceReadScope"
        val encoded = wireJson.encodeToString(DeviceReadLedger.serializer(),next)
        val previous = app.deviceReadWrite
        // Drain writes on application scope, including quick navigation/ViewModel recreation.
        app.deviceReadWrite = app.cleanupScope.launch { previous?.join(); runCatching { app.settings.put(key,encoded) } }
    }
    private fun forgetUnread(id: String) {
        reads.invalidate("unread.$id"); unreadQueue.remove(id)
        updateDeviceReads(deviceReads.remove(id))
    }
    private fun queueUnread(id: String) {
        if(id.isBlank() || deviceReadScope.isBlank()) return
        reads.invalidate("unread.$id"); unreadQueue += id
        if(unreadJob?.isActive == true) return
        val client = api ?: return; val e = epoch
        unreadJob = viewModelScope.launch {
            try {
                while(unreadQueue.isNotEmpty() && e == epoch) {
                    val sid = unreadQueue.first(); unreadQueue.remove(sid)
                    val ticket = reads.begin("unread.$sid")
                    val version = liveVersion
                    try {
                        val detail = client.session(sid)
                        if(detail.temporary) continue
                        val messages = client.messages(sid)
                        if(e == epoch && api === client && reads.owns(ticket) &&
                            (state.value.current?.id != sid || version == liveVersion)) updateDeviceReads(deviceReads.observe(detail,messages))
                    } catch(c: CancellationException) { throw c }
                    catch(x: Exception) { if(e == epoch && reads.owns(ticket) && x is ApiFailure && x.status == 404) forgetUnread(sid) }
                }
            } finally { if(e == epoch) unreadJob = null }
        }
    }
    /** Called only after the visible UI reaches the latest messages, never just on navigation. */
    internal fun readVisibleMessages(snapshot: ChatState) {
        val current = state.value
        if(!foreground || current.loading || current.busy || snapshot.loading || snapshot.busy || snapshot.temporary ||
            current.profile?.let(LocalCache::scope) != snapshot.profile?.let(LocalCache::scope) ||
            current.current?.id != snapshot.current?.id) return
        val id = snapshot.current?.id ?: return
        updateDeviceReads(deviceReads.read(id,snapshot.messages))
    }
    private fun resetConversation(temporary: Boolean) {
        val old = state.value
        val transition = privacyJob
        privacyJob?.cancel()
        attachmentJob?.cancel(); retryAttachments = emptyList()
        if(old.temporary) discardTemporaryFiles(old)
        if(old.temporary) old.current?.id?.let { id -> api?.let { client -> operation { cleanupTemporary(client,exclude = "",only = id) } } }
        drafts.flush()
        attachmentRequests.invalidate()
        messageJob?.cancel(); clearLive(); needsLiveSnapshot = false; viewGeneration++; val v = viewGeneration; val pg = ++preferenceGeneration; val profile = state.value.profile
        // The load belongs to this navigation action, not to whatever draft happens
        // to exist after the asynchronous settings/preferences work completes.
        // Capturing inside the coroutine could reinsert text already consumed by Send.
        val dg = draftGeneration
        _state.update { it.copy(current = null,messages = emptyList(),forms = emptyList(),draft = "",draftRevision = it.draftRevision + 1,attachments = emptyList(),busy = false,sending = false,sendingToken = "",error = null,loading = false,mode = ConversationMode.Chat,conversationKey = (if(temporary) "temporary-" else "") + java.util.UUID.randomUUID().toString(),replacement = null,temporary = temporary,privacyChanging = false,preparingAttachments = false,attachmentError = null,uploadProgress = null,deliveries = it.deliveries.filterNot { r -> r.temporary }) }
        val attachmentRestore = attachmentRequests.snapshot(attachmentOwner())
        // Entering temporary chat must not consume or move the normal last-session pointer/draft.
        viewModelScope.launch { transition?.join(); profile?.let { if(!temporary) app.settings.put("session.${LocalCache.scope(it)}",""); if(v == viewGeneration) { restorePreferences(null,pg)
            if(!state.value.temporary && state.value.cacheEnabled) {
                val text = drafts.read("draft.${LocalCache.scope(it)}.new")
                val restored = withContext(Dispatchers.IO) { attachmentStore.load("${LocalCache.scope(it)}.new") }
                if(v == viewGeneration && !state.value.temporary) _state.update { st -> st.copy(
                    attachments = if(st.attachments.isEmpty() && attachmentRequests.owns(attachmentRestore,attachmentOwner())) restored else st.attachments,
                    draft = if(dg == draftGeneration) text else st.draft) }
            }
        } } }
    }
    fun openSession(session: ChatSession) {
        if(session.temporary) return showError("Temporary conversations cannot be reopened from normal history.")
        if(state.value.temporary) newChat()
        attachmentJob?.cancel(); retryAttachments = emptyList()
        drafts.flush(); val dg = draftGeneration
        attachmentRequests.invalidate()
        messageJob?.cancel(); clearLive(); needsLiveSnapshot = true; viewGeneration++; val e = epoch; val v = viewGeneration; val pg = ++preferenceGeneration
        val pendingToken = pendingSessions.tokenFor(session.id).orEmpty()
        val alreadyVisible = state.value.messages.takeIf { state.value.current?.id == session.id }.orEmpty()
        _state.update { it.copy(current = session,messages = recoverDeliveries(session.id,alreadyVisible),draft = "",draftRevision = it.draftRevision + 1,attachments = emptyList(),forms = emptyList(),error = null,loading = alreadyVisible.isEmpty(),conversationKey = session.id,replacement = null,
            busy = session.id in it.activeSessions,sending = pendingToken.isNotBlank(),sendingToken = pendingToken,mode = ConversationMode.entries.find { m -> m.name == session.mode } ?: ConversationMode.Work,
            agent = session.agent,variant = session.variant,model = it.discovery.models.find { m -> m.id == session.modelId && m.providerId == session.providerId }) }
        val attachmentRestore = attachmentRequests.snapshot(attachmentOwner())
        messageJob = viewModelScope.launch {
            try {
                val profile = state.value.profile ?: run { if(v == viewGeneration) _state.update { it.copy(loading = false) }; return@launch }; val scope = LocalCache.scope(profile)
                val cached = if(state.value.cacheEnabled) app.cache.messages(scope,session.id) else emptyList()
                if(e != epoch || v != viewGeneration || state.value.current?.id != session.id) return@launch
                flushLive()
                // Cached content is ready to read now. Publish it before draft/file
                // restoration and refresh silently; only a genuinely empty view
                // needs the initial-load skeleton while awaiting its owned snapshot.
                _state.update {
                    val merged = OutgoingMessages.reconcile(LiveMessages.reconcile(cached,it.messages,liveMessageIds,session.id in it.activeSessions),it.messages,setOfNotNull(pendingSessions.tokenFor(session.id)))
                    it.copy(messages = merged,loading = api != null && merged.isEmpty())
                }
                val draft = if(state.value.cacheEnabled) drafts.read("draft.$scope.${session.id}") else ""
                val attachments = if(state.value.cacheEnabled) withContext(Dispatchers.IO) { attachmentStore.load("$scope.${session.id}") } else emptyList()
                val replacement = readReplacement(scope,session.id)
                app.settings.put("session.$scope",session.id)
                if(e != epoch || v != viewGeneration || state.value.current?.id != session.id) return@launch
                _state.update { it.copy(draft = if(dg == draftGeneration) draft else it.draft,draftRevision = it.draftRevision + 1,attachments = if(it.attachments.isEmpty() && attachmentRequests.owns(attachmentRestore,attachmentOwner())) attachments else it.attachments,preparingAttachments = if(attachmentRequests.owns(attachmentRestore,attachmentOwner())) false else it.preparingAttachments,attachmentError = if(attachmentRequests.owns(attachmentRestore,attachmentOwner())) null else it.attachmentError,replacement = replacement) }
                restorePreferences(session,pg)
                if(api != null) refresh()
            } catch(c: CancellationException) { throw c } catch(x: Exception) {
                if(e == epoch && v == viewGeneration) _state.update {
                    // A socket lost during this read is recovered by the event subscription.
                    // Do not leave a permanent operation-error dialog after successful recovery,
                    // and never clear an unrelated user-action error as part of reconnecting.
                    if(x is IOException && x !is ApiFailure && x !is javax.net.ssl.SSLException)
                        it.copy(loading = false,connected = false,status = "Reconnecting…")
                    else it.copy(loading = false,error = friendly(x))
                }
            }
        }
    }
    fun draft(value: String) {
        draftGeneration++
        _state.update { it.copy(draft = value,draftRevision = it.draftRevision + 1) }
        persistDraft(state.value)
    }
    /** Compare against authoritative state in the same operation as insertion, not a rendered snapshot alone. */
    internal fun commitDictation(expected: ChatState,value: String): Boolean {
        while(true) {
            val current = state.value
            if(!current.ownsDraft(expected)) return false
            val next = current.copy(draft = value,draftRevision = current.draftRevision + 1)
            if(!_state.compareAndSet(current,next)) continue
            draftGeneration++
            persistDraft(next)
            return true
        }
    }
    private fun persistDraft(s: ChatState) {
        if(!s.cacheEnabled || s.temporary || s.privacyChanging) return
        val profile = s.profile ?: return; val id = s.current?.id ?: "new"
        drafts.update("draft.${LocalCache.scope(profile)}.$id",s.draft)
    }
    fun selectModel(model: ModelChoice?) {
        if(state.value.busy || state.value.sending) return showError("Wait for this task to finish before changing its model.")
        preferenceGeneration++
        _state.update { it.copy(model = model,variant = "") }
        persistPreferences()
        if(!state.value.temporary) state.value.profile?.let { p -> viewModelScope.launch { app.settings.put("model.${LocalCache.scope(p)}",model?.key.orEmpty()) } }
    }
    fun selectAgent(agent: String) { if(!state.value.busy && !state.value.sending) { preferenceGeneration++; _state.update { it.copy(agent = agent) }; persistPreferences() } }
    fun selectVariant(value: String) { if(!state.value.busy && !state.value.sending && (value.isBlank() || value in state.value.model?.variants.orEmpty())) { preferenceGeneration++; _state.update { it.copy(variant = value) }; persistPreferences() } }
    fun selectMode(mode: ConversationMode) {
        if(state.value.privacyChanging) return
        if(state.value.busy || state.value.sending) return showError("Stop this task or wait for it to finish before changing modes. Running work is not cancelled by navigation.")
        if(state.value.temporary && mode != ConversationMode.Chat) return showError("End temporary chat before starting normal Work. Temporary identity cannot change after sending.")
        preferenceGeneration++
        _state.update { it.copy(mode = mode) }; persistPreferences()
    }
    private fun preferences(s: ChatState) = ConversationPreferences(s.mode.name,s.model?.key.orEmpty(),s.agent,s.variant)
    private suspend fun savePreferences(profile: ServerProfile,id: String?,prefs: ConversationPreferences) {
        app.settings.put("preferences.${LocalCache.scope(profile)}.${id ?: "new"}",wireJson.encodeToString(ConversationPreferences.serializer(),prefs))
    }
    private fun persistPreferences() {
        val s = state.value; if(s.temporary) return; val profile = s.profile ?: return
        operation { savePreferences(profile,s.current?.id,preferences(s)) }
    }
    private suspend fun branchPreferences(profile: ServerProfile,session: ChatSession): ConversationPreferences {
        val s = state.value
        if(s.current?.id == session.id) return preferences(s)
        val saved = app.settings.string("preferences.${LocalCache.scope(profile)}.${session.id}")
        return runCatching { wireJson.decodeFromString(ConversationPreferences.serializer(),saved) }.getOrNull()
            ?: ConversationPreferences(session.mode.ifBlank { ConversationMode.Work.name },
                if(session.modelId.isBlank()) "" else "${session.providerId}/${session.modelId}",session.agent,session.variant)
    }
    private suspend fun restorePreferences(session: ChatSession?,generation: Int) {
        val s = state.value; val profile = s.profile ?: return; val e = epoch; val v = viewGeneration
        val saved = app.settings.string("preferences.${LocalCache.scope(profile)}.${session?.id ?: "new"}")
        val prefs = runCatching { wireJson.decodeFromString(ConversationPreferences.serializer(),saved) }.getOrNull()
        if(e != epoch || v != viewGeneration || generation != preferenceGeneration || state.value.current?.id != session?.id) return
        val mode = ConversationMode.entries.find { it.name == (prefs?.mode ?: session?.mode) } ?: if(session == null) ConversationMode.Chat else ConversationMode.Work
        val model = if(prefs != null) s.discovery.models.find { it.key == prefs.modelKey } else
            s.discovery.models.find { it.id == session?.modelId && it.providerId == session.providerId } ?: s.model
        val variant = prefs?.variant ?: session?.variant.orEmpty()
        _state.update { it.copy(mode = mode,model = model,agent = prefs?.agent ?: session?.agent.orEmpty(),variant = variant.takeIf { value -> model?.variants?.contains(value) == true }.orEmpty()) }
    }
    fun send() {
        val s = state.value; if(s.sending || s.busy || s.current?.id in pendingSessions || s.draft.isBlank() && s.attachments.isEmpty()) return
        if(s.preparingAttachments) return showError("Wait for attachment preparation or cancel it before sending.")
        try { AttachmentPolicy.validate(s.attachments) } catch(x: IllegalArgumentException) { return showError(x.message.orEmpty()) }
        if(s.deliveries.any { it.sessionId == s.current?.id.orEmpty() && (it.submissionStarted && it.acknowledgedId.isBlank() || it.replacementState in setOf("started","committed")) }) return showError("Review the uncertain delivery or replacement in this conversation before sending again. Lattice never retries it automatically.")
        val client = api ?: return showError("Connect to the server before sending. Your draft is kept on this device.")
        val e = epoch; val v = viewGeneration
        val token = "local-" + java.util.UUID.randomUUID().toString()
        val requestedId = if(client.connection.clientMessageIds) MessageIds.next() else ""
        val scope = LocalCache.scope(client.profile)
        val draftKey = "draft.$scope.${s.current?.id ?: "new"}"
        val draftVersion = drafts.version(draftKey)
        val optimistic = OutgoingMessages.local(token,s.draft,s.attachments,System.currentTimeMillis()).let { if(requestedId.isEmpty()) it else it.copy(id = requestedId) }
        attachmentRequests.invalidate()
        InteractionMetrics.begin(token)
        draftGeneration++
        val clearedGeneration = draftGeneration
        _state.update { it.copy(sending = true,sendingToken = token,error = null,draft = "",draftRevision = it.draftRevision + 1,attachments = emptyList(),messages = it.messages + optimistic) }
        InteractionMetrics.mark(token,"feedbackState")
        s.current?.id?.let { pendingSessions.claim(it,token) }
        // Reserve an existing temporary session synchronously, before the first
        // suspended ledger write. Navigation can otherwise delete its idle server
        // session while that write is still pending.
        if(s.temporary) s.current?.id?.let { temporarySubmissions += "$scope:$it" }
        sendJob = operation {
            var submitted = false
            var replacementStarted = false
            var targetId = s.current?.id
            var record = DeliveryRecord(token,s.current?.id.orEmpty(),s.draft,optimistic.time,hadFiles = s.attachments.isNotEmpty(),submissionStarted = false,requestedId = requestedId,files = s.attachments,temporary = s.temporary)
            var recoveryDraftKey = draftKey
            var recoveryDraftVersion = -1L
            var ledgerSaved = false
            suspend fun persistRecord() {
                // Disabling local content storage also suppresses prompt text in this safety ledger.
                sendPersistence.delivery(scope,if(s.cacheEnabled && state.value.cacheEnabled && !s.temporary) record else record.copy(text = "",files = emptyList()))
                ledgerSaved = true
                if(e == epoch) _state.update { if(s.temporary && (!it.temporary || it.conversationKey != s.conversationKey)) it else it.copy(deliveries = it.deliveries.filterNot { r -> r.token == token } + record) }
            }
            try {
                // Persist recovery BEFORE consuming the original draft or making any network request.
                persistRecord()
                if(!s.temporary) {
                    check(readReplacement(scope,s.current?.id) == s.replacement) { "The saved replacement intent changed. Reopen this conversation before sending; nothing was sent." }
                    attachmentWrites.withLock { withContext(Dispatchers.IO) { attachmentStore.clear("$scope.${s.current?.id ?: "new"}") } }
                }
                if(s.cacheEnabled && !s.temporary) {
                    if(drafts.consume(draftKey,draftVersion)) recoveryDraftVersion = drafts.version(draftKey)
                    drafts.flush()?.await()
                }
                check(e == epoch) { "The connection changed before submission. Nothing was sent." }
                val created = s.current ?: client.create(s.model,s.agent,s.variant,mode = s.mode,temporary = s.temporary)
                targetId = created.id
                record = record.copy(sessionId = created.id)
                if(s.temporary) {
                    temporarySubmissions += "$scope:${created.id}"
                    withContext(NonCancellable) { rememberTemporary(client,created.id) }
                }
                persistRecord()
                check(e == epoch) { "The connection changed before submission. Nothing was sent." }
                InteractionMetrics.bind(token,created.id)
                InteractionMetrics.mark(token,"sessionReady")
                pendingSessions.claim(created.id,token)
                if(v == viewGeneration) {
                    // Migrate a separately typed next draft when a new server session becomes known.
                    if(s.current == null && s.cacheEnabled && !s.temporary) {
                        recoveryDraftKey = "draft.$scope.${created.id}"
                        val nextDraft = state.value.draft
                        drafts.update(recoveryDraftKey,nextDraft)
                        recoveryDraftVersion = if(nextDraft.isEmpty()) drafts.version(recoveryDraftKey) else -1L
                        // This is a move of the next draft, not another consumption of the sent text.
                        drafts.consume(draftKey,drafts.version(draftKey))
                    }
                    if(e == epoch && v == viewGeneration) {
                        _state.update { it.copy(current = created) }
                        drafts.flush()?.await()
                        check(e == epoch) { "The connection changed before submission. Nothing was sent." }
                        if(!s.temporary) app.settings.put("session.$scope",created.id)
                    }
                }
                check(e == epoch) { "The connection changed before submission. Nothing was sent." }
                val session = client.prepareMode(created.id,s.mode)
                check(e == epoch) { "The connection changed before submission. Nothing was sent." }
                InteractionMetrics.mark(token,"policyVerified")
                if(!s.temporary) savePreferences(client.profile,session.id,preferences(s))
                if(e == epoch && v == viewGeneration) _state.update { it.copy(current = session) }
                s.replacement?.let { replacement ->
                    check(replacement.sessionId == session.id) { "The conversation changed. Nothing was replaced." }
                    record = record.copy(replacementState = "started")
                    persistRecord()
                    replacementStarted = true
                    client.replaceTail(session.id,replacement.messageId,replacement.expectedLastId)
                    record = record.copy(replacementState = "committed")
                    persistRecord()
                    if(e == epoch && v == viewGeneration) _state.update {
                        val boundary = it.messages.indexOfFirst { m -> m.id == replacement.messageId }
                        it.copy(replacement = null,messages = (if(boundary >= 0) it.messages.take(boundary) else it.messages.filter { m -> m.clientKey != token }) + optimistic)
                    }
                }
                // Start the live stream opportunistically; POST does not depend on its readiness.
                check(foreground) { "Keep Lattice open while starting this message. Nothing was sent." }
                startEvents()
                startReconciliation()
                // Durable review marker precedes any possibly delivered POST. It is not a retry queue.
                record = record.copy(submissionStarted = true)
                persistRecord()
                check(e == epoch && foreground) { "The live connection changed before submission. Nothing was sent." }
                _state.update { it.copy(messages = it.messages.map { m -> if(m.clientKey == token) m.copy(delivery = OutgoingMessages.SUBMITTING) else m }) }
                val acknowledgedId = client.send(session.id,s.draft,s.attachments,s.model,s.agent,s.variant,messageId = requestedId.takeIf { it.isNotBlank() },onProgress = { sent,total ->
                    if(e == epoch && v == viewGeneration) _state.update { it.copy(uploadProgress = if(total > 0) sent.toFloat()/total else null) }
                }) {
                    check(e == epoch && foreground) { "The connection changed before submission. Nothing was sent." }
                    submitted = true; InteractionMetrics.mark(token,"promptSubmission")
                }
                check(acknowledgedId.isNotBlank()) { "The server did not return a message identifier. Refresh and review this conversation before sending again." }
                check(requestedId.isBlank() || acknowledgedId == requestedId) { "The acknowledgement did not match the requested message ID. Refresh and review; do not resend." }
                InteractionMetrics.mark(token,"acknowledgment")
                record = record.copy(acknowledgedId = acknowledgedId)
                persistRecord()
                if(e != epoch) return@operation
                if(state.value.current?.id == session.id) {
                    _state.update {
                        it.copy(busy = session.id in it.activeSessions,sending = if(it.sendingToken == token) false else it.sending,sendingToken = if(it.sendingToken == token) "" else it.sendingToken,
                            messages = OutgoingMessages.acknowledge(it.messages,token,acknowledgedId))
                    }
                }
                pendingSessions.release(session.id,token)
                refreshQuietly()
                InteractionMetrics.report(token)
            } catch(x: Exception) { withContext(NonCancellable) {
                // User cancellation after POST is uncertain, not a confirmed failure. Recovery was persisted first.
                // Finish the entire recovery transaction even when its original job was cancelled.
                InteractionMetrics.mark(token,"failure")
                if(x is ApiFailure && x.status in setOf(400,401,403,413,415,422) && record.acknowledgedId.isBlank()) submitted = false
                record = record.copy(submissionStarted = submitted)
                var restored = !submitted && !replacementStarted && if(s.cacheEnabled && state.value.cacheEnabled && !s.temporary) drafts.restoreIfUnchangedEmpty(recoveryDraftKey,recoveryDraftVersion,s.draft)
                    else e == epoch && v == viewGeneration && draftGeneration == clearedGeneration
                // Failed preparation cannot lose the consumed draft on reconnect/process death.
                // A separately typed draft wins; retain the old text as an explicit Not sent row.
                // A first-ledger failure leaves the original disk draft untouched.
                if(!ledgerSaved && !submitted && draftGeneration == clearedGeneration && e == epoch && v == viewGeneration) restored = true
                var recoverySaved = true
                try {
                    if(restored) {
                        if(s.cacheEnabled && state.value.cacheEnabled && !s.temporary) attachmentWrites.withLock { withContext(Dispatchers.IO) { attachmentStore.save("$scope.${targetId ?: "new"}",s.attachments) } }
                        if(s.cacheEnabled) drafts.flush()?.await()
                        if(ledgerSaved) sendPersistence.settleDelivery(scope,token)
                        if(e == epoch) _state.update { it.copy(deliveries = it.deliveries.filterNot { r -> r.token == token }) }
                    } else persistRecord()
                } catch(c: CancellationException) { throw c } catch(_: Exception) {
                    recoverySaved = false
                    if(e == epoch) _state.update { it.copy(deliveries = it.deliveries.filterNot { r -> r.token == token } + record) }
                }
                if(e == epoch && (v == viewGeneration || state.value.current?.id == targetId && targetId != null)) _state.update {
                    it.copy(sending = if(it.sendingToken == token) false else it.sending,sendingToken = if(it.sendingToken == token) "" else it.sendingToken,
                        draft = if(restored && it.draft.isEmpty()) s.draft else it.draft,
                        draftRevision = if(restored && it.draft.isEmpty()) it.draftRevision + 1 else it.draftRevision,
                        attachments = if(restored && it.attachments.isEmpty()) s.attachments else it.attachments,
                        messages = if(restored) it.messages.filterNot { m -> m.clientKey == token }
                            else if(record.acknowledgedId.isNotBlank()) OutgoingMessages.acknowledge(it.messages,token,record.acknowledgedId)
                            else it.messages.map { m -> if(m.clientKey == token) m.copy(delivery = if(submitted) OutgoingMessages.UNCERTAIN else OutgoingMessages.FAILED) else m },
                        error = if(it.sending && it.sendingToken != token) it.error
                            else (if(record.acknowledgedId.isNotBlank()) "The server acknowledged this message, but its local delivery confirmation could not be saved. Refresh this conversation; do not resend it."
                            else friendly(x) + (if(submitted) " Delivery may be uncertain; refresh and review the conversation. It will not be retried automatically." else if(replacementStarted) " No replacement prompt was submitted, but server history may have been truncated or staged. Refresh and review before restoring the saved text. Nothing will be replayed automatically." else " Nothing was sent.")) +
                            if(!recoverySaved) " Recovery could not be saved. Keep Lattice open and copy any unsent text before leaving." else "")
                }
                if(submitted) scheduleRefresh(0)
                InteractionMetrics.report(token)
            }
            } finally {
                targetId?.let { temporarySubmissions -= "$scope:$it" }
                if(s.temporary && (e != epoch || v != viewGeneration)) {
                    withContext(NonCancellable + Dispatchers.IO) { attachmentStore.discard(s.attachments) }
                    // Earlier navigation cleanup deliberately skipped an uploading
                    // session. Retry after releasing that reservation, including when
                    // the final terminal event arrived before the HTTP acknowledgment.
                    targetId?.let { id -> app.cleanupScope.launch { runCatching { cleanupTemporary(client,exclude = "",only = id) } } }
                }
                if(e == epoch) {
                    targetId?.let { pendingSessions.release(it,token) }
                    _state.update { if(it.sendingToken == token) it.copy(sending = false,sendingToken = "",uploadProgress = null) else it }
                }
            }
        }
    }
    private fun recoverDeliveries(sessionId: String,visible: List<ChatMessage>): List<ChatMessage> {
        val missing = state.value.deliveries.filter { r -> r.sessionId == sessionId && visible.none { it.clientKey == r.token || r.exactId.isNotBlank() && it.id == r.exactId } }
        return visible + missing.map(OutgoingMessages::restore)
    }
    /** Called only after an explicit user confirmation that server history was checked. */
    fun reviewedDelivery(token: String,restore: Boolean = false) = operation {
        val s = state.value; val profile = s.profile ?: return@operation; val e = epoch; val v = viewGeneration
        val rows = s.deliveries.filter { it.token == token && it.sessionId == s.current?.id.orEmpty() }
        if(restore) {
            require(s.draft.isBlank()) { "Keep or clear your current draft before restoring this message." }
            val row = rows.singleOrNull() ?: return@operation
            require(!row.submissionStarted) { "Review a possibly delivered message in server history before copying it. It is never retried automatically." }
            draft(row.text)
            drafts.flush()?.await()
            if(row.files.isNotEmpty()) {
                _state.update { it.copy(attachments = row.files) }
                if(s.cacheEnabled && !s.temporary) attachmentWrites.withLock { withContext(Dispatchers.IO) { attachmentStore.save(attachmentDraftKey(state.value),row.files) } }
            } else if(row.hadFiles) _state.update { it.copy(notice = "The text was restored. File recovery was unavailable; reattach and review the files before sending.") }
        }
        rows.forEach { sendPersistence.settleDelivery(LocalCache.scope(profile),it.token) }
        if(e == epoch) _state.update { it.copy(deliveries = it.deliveries.filterNot { r -> rows.any { old -> old.token == r.token } },
            messages = if(v == viewGeneration) it.messages.filterNot { m -> rows.any { r -> r.token == m.clientKey } } else it.messages,error = if(v == viewGeneration) null else it.error) }
    }
    fun diagnostics(value: Boolean) { InteractionMetrics.enabled = value; _state.update { it.copy(diagnostics = value) }; operation { app.settings.put("diagnostics",value.toString()) } }
    fun stop() = operation { val id = state.value.current?.id ?: return@operation; api?.stop(id); refresh() }
    fun cancelSubmission() { sendJob?.cancel(CancellationException("Submission cancelled. Refresh and review before retrying.")) }
    private fun invalidateSessionReads(id: String) {
        reads.invalidate("unread.$id")
        reads.invalidate(ReadOwnership.session(id)); reads.invalidate(ReadOwnership.messages(id))
        reads.invalidate(ReadOwnership.forms(id)); reads.invalidate(ReadOwnership.history)
    }
    fun rename(session: ChatSession,title: String) = operation {
        require(title.isNotBlank()); val client = api ?: return@operation; val e = epoch
        invalidateSessionReads(session.id)
        client.rename(session.id,title.trim())
        if(e != epoch || api !== client) return@operation
        // A mutation acknowledgement revokes reads dispatched during the request too.
        // SSE may be disconnected, so local mutations own this independently of events.
        invalidateSessionReads(session.id)
        _state.update { s -> s.copy(current = s.current?.let { if(it.id == session.id) it.copy(title = title.trim()) else it },
            sessions = s.sessions.map { if(it.id == session.id) it.copy(title = title.trim()) else it }) }
        refresh()
    }
    fun archive(session: ChatSession) = operation {
        val client = api ?: return@operation; val e = epoch; val v = viewGeneration
        invalidateSessionReads(session.id); client.archive(session.id,!session.archived)
        if(e != epoch || api !== client) return@operation
        invalidateSessionReads(session.id)
        _state.update { it.copy(sessions = it.sessions.filterNot { row -> row.id == session.id }) }
        if(v == viewGeneration && state.value.current?.id == session.id) newChat()
        refresh()
    }
    fun delete(session: ChatSession) = operation {
        val client = api ?: return@operation; val e = epoch; val v = viewGeneration
        invalidateSessionReads(session.id); client.delete(session.id)
        if(e != epoch || api !== client) return@operation
        invalidateSessionReads(session.id)
        _state.update { it.copy(sessions = it.sessions.filterNot { row -> row.id == session.id }) }
        forgetUnread(session.id)
        if(v == viewGeneration && state.value.current?.id == session.id) newChat()
        refresh()
    }
    fun fork(session: ChatSession,before: String? = null) = operation {
        require(!session.temporary && !state.value.temporary) { "Temporary conversations cannot branch into normal history." }
        val client = api ?: throw IllegalStateException("Connect before branching a conversation.")
        val prefs = branchPreferences(client.profile,session); val v = viewGeneration; val e = epoch
        require(client.connection.engine != Engine.V2 || client.messages(session.id).isNotEmpty()) { "Send a message before branching this conversation. OpenCode V2 cannot branch an empty session." }
        val fork = if(before == null) client.fork(session.id) else client.forkThrough(session.id,before)
        savePreferences(client.profile,fork.id,prefs); refresh()
        if(v == viewGeneration && e == epoch) openSession(fork)
    }
    /** UI confirmation captures both the boundary and tail. Edits do not mutate history until Send. */
    fun replaceMessage(message: ChatMessage,regenerate: Boolean,expectedLastId: String) {
        val s = state.value; val index = s.messages.indexOfFirst { it.id == message.id }
        if(index < 0 || s.messages.lastOrNull()?.id != expectedLastId) return showError("This conversation changed. Select the message again and review the replacement.")
        val user = s.messages.take(index.coerceAtLeast(0) + if(message.role == "user") 1 else 0).lastOrNull { it.role == "user" }
            ?: return showError("No user turn was found to replace.")
        val current = s.current ?: return
        if(s.busy || s.sending) return showError("Wait for the current task before replacing a turn.")
        if(s.draft.isNotEmpty() || s.attachments.isNotEmpty()) return showError("Keep or clear your current draft before replacing a turn. It has not been overwritten.")
        val intent = TailReplacement(current.id,user.id,expectedLastId)
        val e = epoch; val v = viewGeneration
        operation {
            val scope = s.profile?.let(LocalCache::scope) ?: return@operation
            if(!s.temporary) app.settings.put("replacement.$scope.${current.id}",wireJson.encodeToString(TailReplacement.serializer(),intent))
            if(e != epoch || v != viewGeneration || !state.value.ownsDraft(s)) return@operation
            _state.update { it.copy(replacement = intent,attachments = user.files) }
            draft(user.text)
            if(!s.temporary && s.cacheEnabled) attachmentWrites.withLock { withContext(Dispatchers.IO) { attachmentStore.save("$scope.${current.id}",user.files) } }
            if(regenerate && e == epoch && v == viewGeneration) send()
        }
    }
    private suspend fun readReplacement(scope: String,id: String?): TailReplacement? {
        if(id == null) return null
        val stored = app.settings.string("replacement.$scope.$id")
        return if(stored.isBlank()) null else wireJson.decodeFromString(TailReplacement.serializer(),stored)
    }
    fun cancelReplacement() = operation {
        val s = state.value; val replacement = s.replacement ?: return@operation; val e = epoch; val v = viewGeneration
        if(!s.temporary) s.profile?.let { app.settings.put("replacement.${LocalCache.scope(it)}.${replacement.sessionId}","") }
        if(e == epoch && v == viewGeneration) _state.update { it.copy(replacement = null,notice = "Replacement cancelled. Your edited text remains a draft; sending it now adds a new turn without deleting history.") }
    }
    fun startTemporary() {
        setTemporary(true)
    }
    fun setTemporary(value: Boolean): Job = operation {
        val s = state.value; val e = epoch; val v = viewGeneration
        require(s.current == null && s.messages.isEmpty() && !s.sending && !s.preparingAttachments && !s.privacyChanging && s.mode == ConversationMode.Chat) { "Choose privacy on a new Chat. It is fixed after the first send." }
        if(value == s.temporary) return@operation
        val p = s.profile ?: return@operation; val key = "${LocalCache.scope(p)}.new"
        attachmentRequests.invalidate()
        // Fail closed before any suspension: text typed while copying must never
        // enter the normal draft queue. Disabling stays private until committed.
        _state.update { it.copy(temporary = true,privacyChanging = true,preparingAttachments = true) }
        if(value) drafts.update("draft.$key","")
        var copied = emptyList<Attachment>(); var committed = false
        try {
            attachmentWrites.withLock {
                if(value) {
                    drafts.flush()?.await()
                    withContext(Dispatchers.IO) { attachmentStore.clear(key) }
                }
                // Assign inside IO: prompt cancellation on returning to Main must
                // not strand a successfully copied batch outside rollback ownership.
                withContext(Dispatchers.IO) { copied = attachmentStore.copyForPrivacy(s.attachments,value) }
                check(e == epoch && v == viewGeneration) { "The draft changed. Nothing was sent." }
                withContext(Dispatchers.IO) { if(value || !s.cacheEnabled) attachmentStore.clear(key) else attachmentStore.save(key,copied) }
                if(e == epoch && v == viewGeneration) {
                    _state.update { it.copy(temporary = value,privacyChanging = false,attachments = copied) }; committed = true
                    if(!value) persistDraft(state.value)
                    withContext(NonCancellable + Dispatchers.IO) { attachmentStore.discard(s.attachments.filter { old -> copied.none { it.uri == old.uri } }) }
                }
            }
        } catch(c: CancellationException) { throw c } catch(x: Exception) {
            if(e == epoch && v == viewGeneration) showError("Privacy conversion could not complete. This draft remains temporary in memory; a previously saved local copy may remain. Retry the toggle or leave this draft. Nothing was sent. " + friendly(x))
        } finally {
            if(!committed) withContext(NonCancellable) { attachmentWrites.withLock { withContext(Dispatchers.IO) {
                // Never erase a newer owner's manifest on navigation.
                try {
                    if(value) attachmentStore.clearIfMatches(key,s.attachments)
                    if(!value && copied.isNotEmpty()) attachmentStore.clearIfMatches(key,copied)
                } finally { attachmentStore.discard(copied.filter { file -> s.attachments.none { it.uri == file.uri } }) }
            } } }
            if(e == epoch && v == viewGeneration) _state.update { it.copy(privacyChanging = false,preparingAttachments = false) }
        }
    }.also { privacyJob = it }
    private suspend fun rememberTemporary(client: OpenCodeApi,id: String) {
        app.settings.updateTemporary(LocalCache.scope(client.profile),add = setOf(id))
    }
    private fun discardTemporaryFiles(old: ChatState) {
        val transition = privacyJob
        app.cleanupScope.launch {
            transition?.join()
            val files = old.attachments + old.messages.filterNot { old.sending && it.clientKey == old.sendingToken }.flatMap { it.files }
            attachmentWrites.withLock { withContext(Dispatchers.IO) { attachmentStore.discard(files) } }
        }
    }
    /** Explicit finish or a supported task-removal callback, never ON_STOP. */
    fun exitTemporary() {
        val old = state.value
        if(!old.temporary) return
        privacyJob?.cancel(); attachmentJob?.cancel(); attachmentRequests.invalidate()
        messageJob?.cancel(); clearLive(); viewGeneration++
        _state.update { it.copy(temporary = false,privacyChanging = false,current = null,messages = emptyList(),draft = "",draftRevision = it.draftRevision + 1,attachments = emptyList(),preparingAttachments = false,forms = emptyList(),sending = false,sendingToken = "",busy = false,deliveries = it.deliveries.filterNot { row -> row.temporary }) }
        discardTemporaryFiles(old)
        val client = api ?: return
        app.cleanupScope.launch { try { cleanupTemporary(client,exclude = "") } catch(_: Exception) { /* Content-free registry retries on connection. */ } }
    }
    override fun onCleared() {
        if(app.temporaryTaskRemoved === onTemporaryTaskRemoved) app.temporaryTaskRemoved = null
        super.onCleared()
    }
    /** Delete only IDs this installation created as temporary. No content is retained in this registry. */
    private suspend fun cleanupTemporary(client: OpenCodeApi,exclude: String = state.value.current?.takeIf { state.value.temporary }?.id.orEmpty(),only: String = "") {
        val key = "temporary.${LocalCache.scope(client.profile)}"
        val ids = app.settings.string(key).split('|').filter(String::isNotBlank).toSet()
        if(ids.isEmpty()) return
        val active = client.active()
        val done = mutableSetOf<String>()
        for(id in ids.filter { it != exclude && it !in active && (only.isEmpty() || only == it) }) {
            // An idle session can still be preparing/uploading a prompt after the user navigates.
            if("${LocalCache.scope(client.profile)}:$id" in temporarySubmissions ||
                state.value.temporary && state.value.profile?.let(LocalCache::scope) == LocalCache.scope(client.profile) && state.value.current?.id == id) continue
            try { client.delete(id); done += id } catch(x: ApiFailure) { if(x.status == 404) done += id }
            catch(_: IOException) { /* Retry cleanup on the next connection, never replay a prompt. */ }
        }
        app.settings.updateTemporary(LocalCache.scope(client.profile),remove = done)
        app.settings.deliveries(LocalCache.scope(client.profile)).filter { it.temporary && it.sessionId in done }.forEach { sendPersistence.settleDelivery(LocalCache.scope(client.profile),it.token) }
    }
    fun archived(value: Boolean) {
        historyJob?.cancel(); historyGeneration++; historyCursors.clear(); historyPages = 1; historyRefreshAgain = false
        _state.update { it.copy(archived = value,sessions = emptyList(),historyCursor = "",historyLoading = false,historyRefreshing = false) }; loadHistory(true)
    }
    fun approve(value: Approval,decision: String) = operation {
        val client = api ?: return@operation
        client.approve(value,decision); refresh()
    }
    fun reply(value: PendingForm,answer: JsonElement) = operation { api?.reply(value,answer); refresh() }
    fun reject(value: PendingForm) = operation { api?.reject(value); refresh() }
    suspend fun diff(): String { val id = state.value.current?.id ?: return ""; return api?.diff(id)?.let { wireJson.encodeToString(JsonElement.serializer(),it) }.orEmpty() }
    fun command(name: String,args: String) = operation {
        val c = api ?: return@operation; val s = state.value
        require(!s.temporary) { "Commands are unavailable in temporary chat. Start a normal Work conversation for workspace commands." }
        require(s.mode == ConversationMode.Work) { "Commands require Work mode. Switch modes to start a workspace command." }
        require(!s.busy && !s.sending) { "Wait for the running task before starting a command." }
        val id = s.current?.id ?: c.create(s.model,s.agent,s.variant,mode = s.mode).also { _state.update { st -> st.copy(current = it) } }.id
        c.prepareMode(id,s.mode); savePreferences(c.profile,id,preferences(s)); c.command(id,name,args); refresh()
    }
    private fun attachmentOwner() = AttachmentRequests.Owner(epoch,viewGeneration,state.value.conversationKey)
    fun cameraOwnerKey() = attachmentDraftKey(state.value)
    fun confirmCameraAttachment(uri: Uri,ownerKey: String,restored: Boolean): Job? {
        if(ownerKey != cameraOwnerKey() || state.value.loading || !state.value.connected || restored && state.value.temporary) {
            showError("This photo no longer belongs to the open draft. Capture it again; nothing was attached or sent.")
            return null
        }
        if(restored && !attachmentRequests.resume(attachmentOwner())) {
            showError("Another attachment selection is active. Finish it before adding this photo.")
            return null
        }
        return completeAttachmentSelection(listOf(uri)).also {
            if(it == null) showError("The photo selection expired. Capture it again for this draft; nothing was sent.")
        }
    }
    fun beginAttachmentSelection(): Boolean {
        if(state.value.preparingAttachments) { showError("Wait for preparation or cancel it before adding more files."); return false }
        if(state.value.attachments.size >= AttachmentPolicy.count) { showError("At most 100 files can be attached to a message. Nothing was discarded."); return false }
        return attachmentRequests.begin(attachmentOwner())
    }
    /** A cancelled/stale picker never falls back to whichever draft happens to be visible. */
    fun completeAttachmentSelection(uris: List<Uri>): Job? {
        val ticket = attachmentRequests.take() ?: return null
        if(uris.isEmpty() || !attachmentRequests.owns(ticket,attachmentOwner())) return null
        val existing = state.value.attachments
        if(existing.size + uris.size > AttachmentPolicy.count) { showError("This selection exceeds 100 attachments. Nothing was added or discarded; choose a smaller selection."); return null }
        val ownerState = state.value
        _state.update { it.copy(preparingAttachments = true,preparationProgress = "Preparing 0 / ${uris.size}",attachmentError = null) }
        retryAttachments = uris
        return viewModelScope.launch {
            val added = mutableListOf<Attachment>()
            var committed = false
            var manifestSaved = false
            try {
                val current = withContext(Dispatchers.IO) {
                    for((i,uri) in uris.withIndex()) {
                        ensureActive()
                        added += attachmentStore.prepare(uri,ownerState.temporary)
                        AttachmentPolicy.validate(existing + added)
                        if(attachmentRequests.owns(ticket,attachmentOwner())) _state.update { it.copy(preparationProgress = "Preparing ${i+1} / ${uris.size}") }
                    }
                    existing + added
                }
                if(attachmentRequests.owns(ticket,attachmentOwner())) {
                    attachmentWrites.withLock {
                        if(!attachmentRequests.owns(ticket,attachmentOwner())) return@withLock
                        if(state.value.cacheEnabled && !ownerState.temporary) withContext(Dispatchers.IO) { attachmentStore.save(attachmentDraftKey(ownerState),current); manifestSaved = true }
                        if(!attachmentRequests.owns(ticket,attachmentOwner()) || !state.value.cacheEnabled && ownerState.cacheEnabled) {
                            withContext(NonCancellable + Dispatchers.IO) { if(state.value.cacheEnabled && !ownerState.temporary) attachmentStore.save(attachmentDraftKey(ownerState),existing) else attachmentStore.clear(attachmentDraftKey(ownerState)) }
                            manifestSaved = false
                            return@withLock
                        }
                        attachmentRequests.invalidate()
                        retryAttachments = emptyList()
                        _state.update { it.copy(attachments = current,preparingAttachments = false,preparationProgress = "") }
                        committed = true
                        withContext(Dispatchers.IO) { attachmentStore.discardCaptures(uris) }
                    }
                } else withContext(Dispatchers.IO) { attachmentStore.discard(added) }
            } catch(c: CancellationException) { throw c } catch(x: Exception) {
                // A failing old read must not open an error dialog over a different conversation.
                if(attachmentRequests.owns(ticket,attachmentOwner())) _state.update { it.copy(attachmentError = friendly(x) + " No files were added.") }
            } finally {
                if(attachmentRequests.owns(ticket,attachmentOwner())) _state.update { it.copy(preparingAttachments = false,preparationProgress = "") }
                if(!committed) withContext(NonCancellable) {
                    attachmentWrites.withLock { withContext(Dispatchers.IO) {
                        if(manifestSaved && attachmentStore.load(attachmentDraftKey(ownerState)) == existing + added) {
                            if(state.value.cacheEnabled) attachmentStore.save(attachmentDraftKey(ownerState),existing) else attachmentStore.clear(attachmentDraftKey(ownerState))
                        }
                        attachmentStore.discard(added)
                    } }
                }
            }
        }.also { attachmentJob = it }
    }
    private fun attachmentDraftKey(s: ChatState) = "${s.profile?.let(LocalCache::scope)}.${s.current?.id ?: "new"}"
    fun cancelAttachmentPreparation() { if(state.value.privacyChanging) return; attachmentJob?.cancel(); attachmentRequests.invalidate(); _state.update { it.copy(preparingAttachments = false,preparationProgress = "",attachmentError = "Preparation cancelled. Existing attachments are unchanged.") } }
    fun retryAttachmentPreparation() { val uris = retryAttachments; if(uris.isNotEmpty() && beginAttachmentSelection()) completeAttachmentSelection(uris) }
    fun removeAttachment(index: Int) {
        if(state.value.privacyChanging) return
        if(index !in state.value.attachments.indices) return
        attachmentRequests.invalidate()
        attachmentJob?.cancel(); retryAttachments = emptyList()
        _state.update { it.copy(attachments = it.attachments.filterIndexed { i,_ -> i != index },preparingAttachments = false,preparationProgress = "") }
        val s = state.value
        if(s.cacheEnabled && !s.temporary) operation { attachmentWrites.withLock { if(state.value.cacheEnabled) withContext(Dispatchers.IO) { attachmentStore.save(attachmentDraftKey(s),s.attachments) } } }
    }
    fun theme(value: String) { _state.update { it.copy(theme = value) }; operation { app.settings.put("theme",value) } }
    fun textSize(value: String) { _state.update { it.copy(textSize = value) }; operation { app.settings.put("textSize",value) } }
    /** A local label only, never sent as server identity or authentication. */
    fun displayName(value: String) {
        val name = value.filterNot(Char::isISOControl).trim().take(40)
        _state.update { it.copy(displayName = name) }
        operation { app.settings.put("displayName",name) }
    }
    fun cacheEnabled(value: Boolean) { _state.update { it.copy(cacheEnabled = value) }; val cleared = if(!value) drafts.clear() else null; operation { app.settings.put("cache",value.toString()); if(!value) { app.cache.clear(); cleared?.await(); app.settings.clearDeliveryText(); attachmentWrites.withLock { withContext(Dispatchers.IO) { attachmentStore.clearManifests() } } } } }
    fun clearCache(): Job { val cleared = drafts.clear(); return operation { app.cache.clear(); cleared.await(); app.settings.clearDeliveryText(); attachmentWrites.withLock { withContext(Dispatchers.IO) { attachmentStore.clearManifests() } }; _state.update { it.copy(notice = "Local history and saved drafts cleared. Delivery review markers remain without saved text. Server conversations are unchanged.") } } }
    fun pin(session: ChatSession) = operation {
        val scope = state.value.profile?.let { LocalCache.scope(it) } ?: return@operation
        val pins = state.value.pinned.let { if(session.id in it) it - session.id else it + session.id }
        reads.invalidate(ReadOwnership.history)
        _state.update { it.copy(pinned = pins) }; app.settings.put("pins.$scope",pins.joinToString("|"))
    }
    fun dismissError() { _state.update { it.copy(error = null) } }
    fun acknowledgeAttachmentWarning() = operation {
        app.settings.put(WarningAcknowledgements.attachments,"true")
        _state.update { it.copy(attachmentWarningAcknowledged = true) }
    }
    fun acknowledgeDictationWarning() = operation {
        app.settings.put(WarningAcknowledgements.dictation,"true")
        _state.update { it.copy(dictationWarningAcknowledged = true) }
    }
    fun dismissNotice() { _state.update { it.copy(notice = null) } }
    fun showError(value: String) { _state.update { it.copy(error = value) } }
    private fun operation(block: suspend () -> Unit) = viewModelScope.launch {
        // General actions do not own conversation loading. Their failure must
        // not expose an empty state while a separate snapshot is still pending.
        try { block() } catch(c: CancellationException) { throw c } catch(x: Exception) { _state.update { it.copy(error = friendly(x)) } }
    }
    private fun friendly(e: Exception): String = when(e) {
        is ApiFailure -> e.message.orEmpty()
        is javax.net.ssl.SSLException -> "TLS verification failed. Use a valid server certificate; Lattice never bypasses certificate checks."
        is java.net.ConnectException, is java.net.SocketTimeoutException, is java.net.UnknownHostException -> "Cannot reach the server. Check its address, Wi-Fi or VPN, and whether it is listening for remote clients."
        is IllegalArgumentException, is IllegalStateException -> e.message ?: "The server returned an unsupported response."
        else -> "The operation could not finish. Your server data has not been replaced locally. Check the connection and refresh."
    }
}
