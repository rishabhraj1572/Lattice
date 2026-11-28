@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package app.lattice.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import app.lattice.*
import app.lattice.R
import app.lattice.data.*
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

@Composable fun LatticeApp(vm: ChatViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _,event -> when(event) { Lifecycle.Event.ON_START -> vm.foreground(true); Lifecycle.Event.ON_STOP -> vm.foreground(false); else -> Unit } }
        owner.lifecycle.addObserver(observer)
        if(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) vm.foreground(true)
        onDispose { owner.lifecycle.removeObserver(observer); vm.foreground(false) }
    }
    LatticeTheme(state.theme,state.textSize) {
        CompositionLocalProvider(LocalAttachmentProfile provides state.profile,LocalPrivateImages provides state.temporary,
            LocalAttachmentAccess provides AttachmentAccess(state.profile,state.connection,state.current?.directory.orEmpty())) {
        Surface(Modifier.fillMaxSize(),color = MaterialTheme.colorScheme.background) {
            when {
                !state.ready -> Box(Modifier.fillMaxSize(),contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp),strokeWidth = 2.dp) }
                state.profile == null || state.profile?.url.isNullOrBlank() && !state.connecting -> ConnectionScreen(null,state.error,onSave = { vm.selectProfile(it,true) })
                else -> ChatShell(state,vm)
            }
        }
        }
    }
}

@Composable fun LatticeMark(modifier: Modifier = Modifier,size: Dp = 52.dp) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * .29f)).background(MaterialTheme.colorScheme.primaryContainer),contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Hub,"Lattice",Modifier.size(size * .52f),tint = MaterialTheme.colorScheme.primary)
    }
}
@Composable private fun ChatShell(s: ChatState,vm: ChatViewModel) {
    val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf("") }
    var editingProfile by remember { mutableStateOf<ServerProfile?>(null) }
    var selectedSession by remember { mutableStateOf<ChatSession?>(null) }
    var renameSession by remember { mutableStateOf<ChatSession?>(null) }
    var deleteSession by remember { mutableStateOf<ChatSession?>(null) }
    var deliveryReview by remember { mutableStateOf<DeliveryRecord?>(null) }
    var replacementReview by remember { mutableStateOf<Triple<ChatMessage,Boolean,String>?>(null) }
    var temporaryReview by remember { mutableStateOf(false) }
    var cameraRequest by rememberSaveable { mutableIntStateOf(0) }
    var findInChat by rememberSaveable { mutableStateOf(false) }
    var findQuery by rememberSaveable { mutableStateOf("") }
    var pendingSessionAction by remember { mutableStateOf<Pair<String,String>?>(null) }
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(granted) vm.taskNotifications(true) else vm.showError("Task notifications remain off. You can allow them later in Android notification settings.")
    }
    fun notificationSetting(enabled: Boolean) {
        when {
            !enabled -> vm.taskNotifications(false)
            TaskNotifications.allowed(context) -> vm.taskNotifications(true)
            android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context,android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED -> notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            else -> vm.showError("Allow the Task monitoring and Task updates channels in Android notification settings first.")
        }
    }
    val attachments = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri -> runCatching { context.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        vm.completeAttachmentSelection(uris)
    }
    CameraCapture(cameraRequest,vm.cameraOwnerKey(),vm.attachmentInstance,s.connected && !s.loading,vm::beginAttachmentSelection,
        { uri,file,owner,restored -> if(vm.confirmCameraAttachment(uri,owner,restored) == null) file.delete() },
        { vm.completeAttachmentSelection(emptyList()) },vm::showError)
    BackHandler(drawerOpen) { drawerOpen = false }
    BackHandler(findInChat && !drawerOpen) { findInChat = false; findQuery = "" }
    LaunchedEffect(s.current?.id) { findInChat = false; findQuery = "" }
    LaunchedEffect(s.current?.id,s.loading,pendingSessionAction) {
        pendingSessionAction?.let { (id,action) -> if(s.current?.id == id && !s.loading) {
            if(action == "find") findInChat = true else sheet = action
            pendingSessionAction = null
        } }
    }
    SlidingSidebar(drawerOpen,{ drawerOpen = it },sidebar = {
        HistoryDrawer(s,onNew = { vm.newChat(); drawerOpen = false },onRefresh = vm::refreshHistory,onSearch = vm::searchHistory,onMoreHistory = vm::moreHistory,
            onOpen = { vm.openSession(it); drawerOpen = false },onMore = { selectedSession = it },onArchived = vm::archived,
            onWorkspace = { drawerOpen = false; sheet = "workspace" },onSettings = { drawerOpen = false; sheet = "settings" },
            onExplore = { drawerOpen = false; sheet = "explore" },onModels = { drawerOpen = false; sheet = "model" })
    }) {
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            val density = LocalDensity.current
            val imeVisible = WindowInsets.ime.getBottom(density) > 0
            val composerMargin = 14.dp
            val compactControls = maxHeight < 180.dp
            val headerHeight = if(compactControls) 56.dp else 72.dp
            val composerMaxHeight = (maxHeight - headerHeight - if(compactControls) 8.dp else 28.dp).coerceAtLeast(54.dp)
            var bottomHeight by remember { mutableStateOf(76.dp) }
            val requestHeight = (maxHeight - 170.dp).coerceAtLeast(60.dp)
            if(s.current == null && s.messages.isEmpty() && !s.loading) Welcome(s,onSuggestion = vm::draft,modifier = Modifier.fillMaxSize().padding(top = headerHeight + 8.dp,bottom = bottomHeight + 12.dp))
            else Conversation(s,topInset = if(findInChat) 140.dp else 80.dp,bottomInset = bottomHeight + 20.dp,query = findQuery,
                onEdit = { replacementReview = Triple(it,false,s.messages.lastOrNull()?.id.orEmpty()) },
                onRegenerate = { replacementReview = Triple(it,true,s.messages.lastOrNull()?.id.orEmpty()) },
                onBranch = { message -> s.current?.let { current -> vm.fork(current,message.id) } },
                onReview = { token -> deliveryReview = s.deliveries.firstOrNull { it.token == token } },
                readable = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !drawerOpen && sheet.isEmpty() && !findInChat &&
                    selectedSession == null && renameSession == null && deleteSession == null && deliveryReview == null &&
                    replacementReview == null && !temporaryReview && s.notice == null && s.error == null,
                onRead = vm::readVisibleMessages)
            // Overlay controls: the list can pass underneath; no solid full-width app bar.
            Box(Modifier.fillMaxWidth().height(headerHeight).padding(horizontal = 16.dp,vertical = if(compactControls) 3.dp else 10.dp)) {
                FloatingIcon(SidebarIcon,"Open history",{ drawerOpen = true },Modifier.align(Alignment.CenterStart))
                if(s.current == null) Box(Modifier.align(Alignment.Center)) { ModeControl(s,vm::selectMode) }
                else {
                    GlassSurface(Modifier.align(Alignment.Center)) {
                        Row(Modifier.clip(CircleShape).clickable { sheet = "controls" }.padding(horizontal = 10.dp,vertical = 12.dp)
                            .semantics { contentDescription = "Conversation controls" },verticalAlignment = Alignment.CenterVertically) {
                            Text(if(s.temporary) "Temporary" else s.mode.name,fontSize = 17.sp,fontWeight = FontWeight.SemiBold)
                            Icon(Icons.Outlined.KeyboardArrowDown,null,Modifier.size(15.dp).padding(start = 2.dp))
                        }
                    }
                    GlassSurface(Modifier.align(Alignment.CenterEnd)) {
                        Row {
                            IconButton(onClick = { vm.newChat() }) { Icon(Icons.Outlined.EditNote,"New conversation",Modifier.size(24.dp)) }
                            IconButton(onClick = { selectedSession = s.current }) { Icon(Icons.Outlined.MoreHoriz,"Conversation options",Modifier.size(25.dp)) }
                        }
                    }
                }
                if(s.current == null && s.mode == ConversationMode.Chat && s.connected && !s.loading) GlassSurface(Modifier.align(Alignment.CenterEnd)) {
                    IconToggleButton(checked = s.temporary,enabled = !s.sending && !s.preparingAttachments && s.messages.isEmpty(),onCheckedChange = { if(it) temporaryReview = true else vm.setTemporary(false) }) {
                        Icon(painterResource(R.drawable.ic_incognito),"Temporary chat",tint = if(s.temporary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if(s.current == null && (!s.connected || s.loading)) IconButton(onClick = { vm.reconnect() },modifier = Modifier.align(Alignment.CenterEnd).size(44.dp)) {
                    if(s.loading) CircularProgressIndicator(Modifier.size(17.dp).semantics { contentDescription = "Connecting" },strokeWidth = 1.5.dp)
                    else Icon(Icons.Outlined.CloudOff,"Reconnect",Modifier.size(21.dp),tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if(findInChat) OutlinedTextField(findQuery,{ findQuery = it },singleLine = true,placeholder = { Text("Find in chat") },
                leadingIcon = { Icon(Icons.Outlined.Search,null) },trailingIcon = { IconButton(onClick = { findInChat = false; findQuery = "" }) { Icon(Icons.Outlined.Close,"Close find") } },
                shape = CircleShape,modifier = Modifier.padding(horizontal = 20.dp).padding(top = 76.dp).fillMaxWidth())
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { bottomHeight = with(density) { it.height.toDp() } }) {
                if(s.temporary) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 16.dp),verticalAlignment = Alignment.CenterVertically) {
                    Text("Temporary · not saved in local history · server retention applies",style = MaterialTheme.typography.labelSmall,modifier = Modifier.weight(1f))
                    TextButton(onClick = vm::newChat) { Text("End") }
                }
                if(s.replacement != null) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 16.dp),verticalAlignment = Alignment.CenterVertically) {
                    Text("Editing this turn · Send replaces it and all later messages",style = MaterialTheme.typography.labelSmall,modifier = Modifier.weight(1f))
                    TextButton(onClick = vm::cancelReplacement) { Text("Cancel replacement") }
                }
                val approvals = s.approvals.filter { it.sessionId == s.current?.id }
                if(approvals.isNotEmpty() || s.forms.isNotEmpty()) Column(Modifier.fillMaxWidth().heightIn(max = requestHeight)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).semantics { contentDescription = "Pending requests" }) {
                    approvals.forEach { ApprovalCard(it,onDecision = { d -> vm.approve(it,d) }) }
                    s.forms.forEach { FormCard(it,onReply = { a -> vm.reply(it,a) },onReject = { vm.reject(it) }) }
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = composerMargin).padding(top = if(compactControls) 0.dp else 8.dp,bottom = if(compactControls) 4.dp else 12.dp).sidebarGestureExcluded()) {
                    AttachmentSendGate(s,vm::acknowledgeAttachmentWarning,vm::send) { send ->
                    Composer(s,maxHeight = composerMaxHeight,active = !drawerOpen && sheet.isEmpty() && !findInChat && selectedSession == null && renameSession == null && deleteSession == null && deliveryReview == null && replacementReview == null && s.notice == null && s.error == null,onDraft = vm::draft,onDictationDraft = vm::commitDictation,onModels = { sheet = "model" },onAttach = { if(vm.beginAttachmentSelection()) attachments.launch(it) },
                        onSend = send,onStop = { vm.stop() },onRemove = vm::removeAttachment,onVariant = vm::selectVariant,onError = vm::showError,
                        onCamera = { cameraRequest++ },onCancelPreparation = vm::cancelAttachmentPreparation,onRetryPreparation = vm::retryAttachmentPreparation,onCancelSubmission = vm::cancelSubmission,onAcknowledgeDictation = vm::acknowledgeDictationWarning)
                    }
                }
            }
                s.error?.let { error ->
                    Surface(Modifier.align(Alignment.TopCenter).padding(horizontal = 12.dp).padding(top = 80.dp).fillMaxWidth(),shape = RoundedCornerShape(18.dp),color = MaterialTheme.colorScheme.errorContainer,shadowElevation = 2.dp) {
                        Row(Modifier.padding(start = 16.dp,top = 9.dp,bottom = 9.dp,end = 4.dp),verticalAlignment = Alignment.CenterVertically) {
                            Text(error,style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onErrorContainer,modifier = Modifier.weight(1f))
                            IconButton(onClick = vm::dismissError) { Icon(Icons.Outlined.Close,"Dismiss error",Modifier.size(18.dp)) }
                        }
                    }
                }
        }
    }
    s.notice?.let { AlertDialog(onDismissRequest = vm::dismissNotice,title = { Text("Lattice") },text = { Text(it) },confirmButton = { TextButton(onClick = vm::dismissNotice) { Text("Got it") } }) }
    if(temporaryReview) AlertDialog(onDismissRequest = { temporaryReview = false },title = { Text("Start temporary chat?") },text = { Text("Lattice will not save its message content, draft or attachments in normal local history, cache or search. Private prepared image files are used during the chat and removed when you end it. The server still stores the conversation and may retain logs, backups, billing or provider data. Ending requests server deletion once idle; failed cleanup is retried on a later connection using content-free IDs. Other clients may see it until deleted. This is not a server-side ephemeral guarantee.") },confirmButton = { TextButton(onClick = { vm.startTemporary(); temporaryReview = false }) { Text("Start temporary chat") } },dismissButton = { TextButton(onClick = { temporaryReview = false }) { Text("Cancel") } })
    replacementReview?.let { (message,regenerate,lastId) ->
        AlertDialog(onDismissRequest = { replacementReview = null },title = { Text(if(regenerate) "Regenerate in this conversation?" else "Edit this turn?") },
            text = { Text("This replaces the selected user turn and all later messages in the same server conversation. No branch is created and workspace files are not reverted. " +
                if(regenerate) "The prompt is submitted again using your current model and variant. This cannot be undone."
                else "History stays unchanged until you send the edited draft. Replacement cannot be undone after Send.") },
            confirmButton = { TextButton(onClick = { vm.replaceMessage(message,regenerate,lastId); replacementReview = null }) { Text(if(regenerate) "Replace and regenerate" else "Edit draft") } },
            dismissButton = { TextButton(onClick = { replacementReview = null }) { Text("Cancel") } })
    }
    deliveryReview?.let { record ->
        val uncertain = record.submissionStarted
        AlertDialog(onDismissRequest = { deliveryReview = null },title = { Text(if(uncertain) "Review delivery" else "Message not sent") },
            text = { Text(if(record.replacementState.isNotBlank()) "Server history may have been truncated or have a staged replacement. Refresh and review this conversation on the server before continuing. No operation is replayed automatically. Restoring text does not repeat the replacement; files must be reattached."
                else if(uncertain) "This message may already be on the server. Refresh and check this conversation before dismissing its local review marker. Lattice never retries it automatically. Dismissing does not delete server messages."
                else "This message did not reach prompt submission. You can restore its text into an empty draft, or dismiss this local copy. Files must be reattached.") },
            confirmButton = { TextButton(onClick = { vm.reviewedDelivery(record.token); deliveryReview = null }) { Text(if(uncertain) "I checked · dismiss marker" else "Dismiss local copy") } },
            dismissButton = { Row {
                if(!uncertain && record.text.isNotEmpty()) TextButton(onClick = { vm.reviewedDelivery(record.token,true); deliveryReview = null }) { Text("Restore text") }
                TextButton(onClick = { deliveryReview = null; if(uncertain) vm.refreshNow() }) { Text(if(uncertain) "Refresh history" else "Cancel") }
            } })
    }
    when(sheet) {
        "controls" -> ModalBottomSheet(onDismissRequest = { sheet = "" }) {
            Column(Modifier.padding(24.dp),verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Conversation",style = MaterialTheme.typography.titleLarge)
                ModeControl(s,vm::selectMode)
                TextButton(onClick = { sheet = "model" }) { Text(s.model?.name ?: "Server default"); Icon(Icons.Outlined.ChevronRight,null) }
                TextButton(onClick = { sheet = "mode" }) { Text("About Chat and Work modes") }
            }
        }
        "mode" -> ModalBottomSheet(onDismissRequest = { sheet = "" }) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp),verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Chat or Work",style = MaterialTheme.typography.headlineSmall)
                Text("Chat asks before tools run. Approving remembers permission for future matching requests on this server.")
                Text("Work allows tools without approval prompts, including reads, edits, commands and connected tools. Use it only with a trusted server and workspace.")
                Text("These are server permission policies, not an operating-system sandbox. The selected policy is saved for this conversation and checked before sending. Other clients or server administrators can change it.",style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                if(s.connection?.sessionPolicies != true) Text("This server does not advertise compatible session policies. Update it before sending from Lattice.",color = MaterialTheme.colorScheme.error)
            }
        }
        "model" -> ModelSheet(s,onDismiss = { sheet = "" },onModel = vm::selectModel,onAgent = vm::selectAgent,onVariant = vm::selectVariant)
        "workspace" -> WorkspaceSheet(s,onDismiss = { sheet = "" },onWorkspace = { vm.workspace(it); sheet = "" })
        "settings" -> SettingsSheet(s,onDismiss = { sheet = "" },onEdit = { editingProfile = s.profile; sheet = "connection" },onAdd = { editingProfile = null; sheet = "connection" },onProfile = { vm.selectProfile(it); sheet = "" },onForget = { vm.forgetProfile(it) },onTheme = vm::theme,onSize = vm::textSize,onCache = vm::cacheEnabled,onClear = { vm.clearCache() },onModels = { sheet = "model" },onWorkspace = { sheet = "workspace" },onModeInfo = { sheet = "mode" },onReconnect = vm::reconnect,onName = vm::displayName,
             onNotifications = ::notificationSetting,onNotificationSettings = { context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName)) },onDiagnostics = vm::diagnostics)
        "connection" -> ModalBottomSheet(onDismissRequest = { sheet = "" },modifier = Modifier.fillMaxHeight(.96f)) {
            ConnectionScreen(editingProfile,null,onSave = { vm.selectProfile(it,true); sheet = "" },compact = true)
        }
        "explore" -> ExploreSheet(s,onDismiss = { sheet = "" },onPrompt = { vm.draft(it); sheet = "" },onCommand = { name,args -> vm.command(name,args); sheet = "" })
        "diff" -> DiffSheet(vm,onDismiss = { sheet = "" })
    }
    selectedSession?.let { current ->
        fun showForSession(action: String) {
            drawerOpen = false
            if(s.current?.id != current.id || s.loading) { pendingSessionAction = current.id to action; vm.openSession(current) }
            else if(action == "find") findInChat = true else sheet = action
            selectedSession = null
        }
        SessionMenu(current,s,onDismiss = { selectedSession = null },onRename = { renameSession = current; selectedSession = null },onArchive = { vm.archive(current); selectedSession = null },onDelete = { deleteSession = current; selectedSession = null },onPin = { vm.pin(current); selectedSession = null },onFork = { vm.fork(current); selectedSession = null },onDiff = { showForSession("diff") },onFind = { showForSession("find") },onFiles = { showForSession("files") })
    }
    if(sheet == "files") ModalBottomSheet(onDismissRequest = { sheet = "" }) {
        SheetTitle("Uploaded files","Attachments in the loaded conversation")
        val files = s.messages.flatMap { GeneratedFiles.forMessage(it) }.distinctBy { it.uri }
        if(files.isEmpty()) Text("No uploaded files in this conversation.",modifier = Modifier.padding(24.dp))
        LazyColumn(Modifier.heightIn(max = 400.dp),contentPadding = PaddingValues(24.dp)) { items(files) { f -> AttachmentFileRow(f) } }
    }
    renameSession?.let { current ->
        var title by remember(current.id) { mutableStateOf(current.title) }
        AlertDialog(onDismissRequest = { renameSession = null },title = { Text("Rename conversation") },text = { OutlinedTextField(title,{ title = it },singleLine = true,label = { Text("Title") }) },confirmButton = { TextButton(enabled = title.isNotBlank(),onClick = { vm.rename(current,title); renameSession = null }) { Text("Save") } },dismissButton = { TextButton(onClick = { renameSession = null }) { Text("Cancel") } })
    }
    deleteSession?.let { current -> AlertDialog(onDismissRequest = { deleteSession = null },title = { Text("Delete this conversation?") },text = { Text("“${current.title}” and its child sessions will be permanently deleted from the server and all connected devices. This cannot be undone.") },confirmButton = { TextButton(onClick = { vm.delete(current); deleteSession = null },colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete permanently") } },dismissButton = { TextButton(onClick = { deleteSession = null }) { Text("Cancel") } }) }
}

@Composable private fun ModeControl(s: ChatState,onMode: (ConversationMode) -> Unit) {
    val offset by animateDpAsState(if(s.mode == ConversationMode.Chat) 0.dp else 76.dp,tween(motionDuration(),easing = FastOutSlowInEasing),label = "Mode selection")
    GlassSurface(Modifier.width(164.dp).height(50.dp)) {
        Box(Modifier.padding(4.dp).selectableGroup()) {
            Box(Modifier.offset(x = offset).width(76.dp).fillMaxHeight().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
            Row(Modifier.fillMaxSize()) {
                ConversationMode.entries.forEach { mode ->
                    Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                        .selectable(selected = s.mode == mode,enabled = !s.busy && !s.sending,role = Role.Tab,onClick = { onMode(mode) })
                        .semantics { contentDescription = "${mode.name} mode" },contentAlignment = Alignment.Center) {
                        Text(mode.name,fontSize = 16.sp,fontWeight = if(s.mode == mode) FontWeight.Medium else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

@Composable private fun Welcome(s: ChatState,onSuggestion: (String) -> Unit,modifier: Modifier = Modifier) {
    Box(modifier) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            val suggestions = if(s.mode == ConversationMode.Chat) listOf(
                Triple(Icons.Outlined.Lightbulb,"Make a clear plan","Help me turn an idea into a clear plan: "),
                Triple(Icons.Outlined.EditNote,"Find the right words","Help me draft "))
            else listOf(Triple(Icons.Outlined.Code,"Explore a project","Explore this project and explain its structure. Do not change files."),
                Triple(Icons.Outlined.Checklist,"Build and test an idea","Help me plan, build and test "))
            suggestions.forEach { (icon,label,prompt) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onSuggestion(prompt) }.padding(vertical = 13.dp),verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon,null,Modifier.size(23.dp),tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(label,fontSize = 16.sp,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(start = 14.dp))
                }
            }
        }
    }
}

@Composable internal fun Conversation(s: ChatState,topInset: Dp,bottomInset: Dp,query: String,onEdit: (ChatMessage) -> Unit,onRegenerate: (ChatMessage) -> Unit,onBranch: (ChatMessage) -> Unit,onReview: (String) -> Unit,
    readable: Boolean = false,onRead: (ChatState) -> Unit = {}) {
    key(s.profile?.id,s.conversationKey) {
    val list = rememberLazyListState(); val scope = rememberCoroutineScope()
    val activities = remember(s.messages) { ResponseActivities.project(s.messages) }
    val chatMode = s.mode == ConversationMode.Chat
    fun showsMessageBody(message: ChatMessage) = !chatMode || message.role != "assistant" || message.hasInlineContent(chatMode) || message.delivery.isNotBlank()
    val lastAssistant = s.messages.lastOrNull { it.role == "assistant" }?.id
    val activeOwner = if(s.busy && s.messages.lastOrNull()?.role == "assistant") activities.values.lastOrNull()?.ownerId else null
    var following by remember { mutableStateOf(true) }
    var automaticScroll by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Pair<List<Attachment>,Int>?>(null) }
    var viewingFile by remember { mutableStateOf<Attachment?>(null) }
    val maxColumns = if(LocalConfiguration.current.screenWidthDp < 340) 2 else 3
    val messageFiles = remember(s.messages) { s.messages.associate { it.uiKey to GeneratedFiles.forMessage(it) } }
    fun files(message: ChatMessage) = messageFiles[message.uiKey].orEmpty()
    fun columns(message: ChatMessage) = minOf(maxColumns,files(message).size).coerceAtLeast(1)
    val nearBottom by remember { derivedStateOf { !list.canScrollForward } }
    val hasMessages by rememberUpdatedState(s.messages.isNotEmpty())
    val readerScroll = remember(list) { object: NestedScrollConnection {
        override fun onPreScroll(available: Offset,source: NestedScrollSource): Offset {
            if(source == NestedScrollSource.UserInput && available.y > 0f) following = false
            return Offset.Zero
        }
        override fun onPostScroll(consumed: Offset,available: Offset,source: NestedScrollSource): Offset {
            // Nested scroll covers drags and their flings, not layout growth or
            // scrollToItem. A generic isScrollInProgress observer can read the
            // old bottom at the start of an accessibility jump and reclaim it.
            if(!automaticScroll && consumed.y != 0f) following = !list.canScrollForward
            return Offset.Zero
        }
    } }
    suspend fun scrollToTail() {
        automaticScroll = true
        try {
            list.scrollToItem((list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        } finally { automaticScroll = false }
    }
    LaunchedEffect(list) {
        // Progressive reveal changes layout between network packets. Follow those
        // frames too, but never reclaim a position owned by the reader.
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull { it.key != "conversation-end" }?.let { it.index to it.size } }
            .distinctUntilChanged().collect {
                if(following && hasMessages && !list.isScrollInProgress) scrollToTail()
            }
    }
    LaunchedEffect(s.messages,s.busy,s.loading,bottomInset) {
        if(following && s.messages.isNotEmpty() && !list.isScrollInProgress) {
            // A tail sentinel, not the top of a possibly very tall assistant message.
            withFrameNanos { }
            if(following) scrollToTail()
        }
    }
    LaunchedEffect(readable,following,s.messages,s.loading,s.busy,s.unreadRevision,viewing,viewingFile) {
        if(readable && following && viewing == null && viewingFile == null && !s.loading && !s.busy && s.messages.isNotEmpty()) {
            snapshotFlow { !list.canScrollForward && !list.isScrollInProgress }.first { it }
            withFrameNanos { }
            if(following && !list.canScrollForward) onRead(s)
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = list,modifier = Modifier.fillMaxSize().nestedScroll(readerScroll).semantics {
            contentDescription = "Conversation messages"
            stateDescription = if(following) "Following latest messages" else "Reading earlier messages"
            // Accessibility/semantic jumps must claim the scroll position immediately,
            // just like a drag; a sub-frame scroll can evade isScrollInProgress observers.
            scrollToIndex { index ->
                following = false
                scope.launch { list.scrollToItem(index); following = !list.canScrollForward }
                true
            }
        },contentPadding = PaddingValues(start = 16.dp,end = 16.dp,top = topInset + 40.dp,bottom = bottomInset),verticalArrangement = Arrangement.spacedBy(8.dp)) {
            s.messages.forEach { message ->
                val hasMessage = showsMessageBody(message)
                val columns = columns(message)
                val attachments = files(message)
                if(attachments.isNotEmpty()) items((attachments.size + columns - 1)/columns,key = { "${message.uiKey}:gallery:$it" },contentType = { "gallery" }) { row ->
                     SentGalleryRow(attachments,row,columns,user = message.role == "user") { index -> if(attachments[index].mime.startsWith("image/")) viewing = attachments to index else viewingFile = attachments[index] }
                }
                if(activities[message.id] != null || hasMessage) item(key = message.uiKey,contentType = message.role) {
                activities[message.id]?.let { activity ->
                    Box(Modifier.drawWithContent { drawContent(); if(message.id == activeOwner) s.current?.id?.let(InteractionMetrics::activityDrawn) }) {
                        ResponseActivityCard(activity,message.id == activeOwner,s.mode == ConversationMode.Chat)
                    }
                }
                if(hasMessage) Box(Modifier.padding(bottom = 18.dp)) { MessageCard(message,onEdit = { onEdit(message) },onRegenerate = { onRegenerate(message) },onBranch = { onBranch(message) },onReview = { onReview(message.clientKey) },
                    active = s.busy && message.id == lastAssistant,chatMode = s.mode == ConversationMode.Chat)
                }
                }
            }
            if(s.loading && s.messages.isEmpty()) items(3,key = { "chat-skeleton-$it" },contentType = { "skeleton" }) { LoadingSkeleton() }
            if(s.busy && activeOwner == null && !s.loading) item(key = "busy") { Box(Modifier.drawWithContent { drawContent(); s.current?.id?.let(InteractionMetrics::activityDrawn) }) { ResponsePulse() } }
            if(s.messages.isEmpty() && !s.loading) item { Column(Modifier.fillMaxWidth().padding(top = 90.dp),horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Outlined.ChatBubbleOutline,null,tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.height(12.dp)); Text("The beginning of a conversation",style = MaterialTheme.typography.bodyMedium,color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            item(key = "conversation-end") { Spacer(Modifier.height(1.dp)) }
        }
        ConversationTopFade(topInset + 40.dp,solidHeight = (topInset - 8.dp).coerceAtLeast(0.dp))
        // bottomInset includes 20.dp of breathing room above the measured
        // composer column. Fade across that gap; stay opaque behind controls.
        // The tail sentinel rests at the transparent edge, never underneath it.
        ConversationBottomFade(bottomInset,Modifier.align(Alignment.BottomCenter))
        if(!nearBottom) FloatingIcon(Icons.Outlined.ArrowDownward,"Jump to latest",{ following = true; scope.launch { scrollToTail() } },Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset))
        LaunchedEffect(query) {
            if(query.isNotBlank()) {
                val index = s.messages.indexOfFirst { it.text.contains(query,true) }
                if(index >= 0) { following = false; list.scrollToItem(s.messages.take(index).sumOf {
                    (if(activities[it.id] != null || showsMessageBody(it)) 1 else 0) + (files(it).size + columns(it)-1)/columns(it)
                }) }
            }
        }
        if(query.isNotBlank()) {
            val count = s.messages.count { it.text.contains(query,true) }
            Text("$count matching message${if(count == 1) "" else "s"}",style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.align(Alignment.TopEnd).padding(top = topInset,end = 20.dp))
        }
    }
    viewing?.let { (files,index) -> ImageViewer(files,index) { viewing = null } }
    viewingFile?.let { file -> AlertDialog(onDismissRequest = { viewingFile = null },title = { Text("Attachment") },text = { AttachmentFileRow(file) },confirmButton = { TextButton(onClick = { viewingFile = null }) { Text("Close") } }) }
    }
}
private fun ChatMessage.hasInlineContent(chatMode: Boolean) = text.isNotBlank() || error.isNotBlank() ||
    ((!chatMode || role == "user") && visibleBlocks.any { it.type == "tool" })

@Composable private fun MessageCard(m: ChatMessage,onEdit: () -> Unit,onRegenerate: () -> Unit,onBranch: () -> Unit,onReview: () -> Unit,active: Boolean = false,chatMode: Boolean = false) {
    val context = LocalContext.current; var menu by remember { mutableStateOf(false) }
    val user = m.role == "user"
    Column(Modifier.fillMaxWidth().drawWithContent { drawContent(); InteractionMetrics.drawn(m) },horizontalAlignment = if(user) Alignment.End else Alignment.Start) {
        if(m.hasInlineContent(chatMode)) Surface(color = if(user) LocalMessageColors.current.bubble else Color.Transparent,
            contentColor = if(user) LocalMessageColors.current.onBubble else MaterialTheme.colorScheme.onSurface,
            shape = if(user) RoundedCornerShape(23.dp) else RectangleShape,modifier = if(user) Modifier.widthIn(max = 340.dp) else Modifier.fillMaxWidth()) {
            Column(if(user) Modifier.padding(horizontal = 17.dp,vertical = 12.dp) else Modifier) {
                m.visibleBlocks.forEachIndexed { index,block -> key(block.id.ifBlank { "${block.type}-$index" }) { when(block.type) {
                    "text" -> if(block.text.isNotBlank()) { if(user) androidx.compose.foundation.text.selection.SelectionContainer { Text(block.text,style = MaterialTheme.typography.bodyLarge) } else RichText(block.text,streaming = active && m.completedAt == 0L) }
                    "tool" -> if(!chatMode || user) ActivityCard(block,active = active && block.status in listOf("streaming","running","pending"),chatMode = chatMode)
                }
                } }
                if(m.error.isNotBlank()) Text(m.error,color = MaterialTheme.colorScheme.error,style = MaterialTheme.typography.bodyMedium,modifier = Modifier.padding(top = 10.dp))
            }
        }
        if(m.delivery.isNotBlank()) {
            if(m.delivery in listOf(OutgoingMessages.UNCERTAIN,OutgoingMessages.FAILED)) TextButton(onClick = onReview) { Text("${m.delivery} · Review",style = MaterialTheme.typography.labelSmall) }
            else Text(m.delivery,style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(top = 5.dp,end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
        if(!active && m.delivery.isBlank() && (m.text.isNotBlank() || m.error.isNotBlank())) Row(Modifier.padding(top = 6.dp),verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(Icons.Outlined.ContentCopy,"Copy message") { copyText(context,m.text) }
            if(user) ActionIcon(Icons.Outlined.Edit,"Edit message",onEdit)
            else {
                ActionIcon(Icons.Outlined.Refresh,"Regenerate response",onRegenerate)
            }
            Box {
                ActionIcon(Icons.Outlined.MoreHoriz,"More message actions") { menu = true }
                DropdownMenu(expanded = menu,onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Share text") },leadingIcon = { Icon(Icons.Outlined.Share,null) },onClick = { menu = false; context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,m.text),"Share message")) })
                    DropdownMenuItem(text = { Text("Branch conversation") },leadingIcon = { Icon(Icons.Outlined.CallSplit,null) },onClick = { menu = false; onBranch() })
                }
            }
        }
    }
}
@Composable private fun ActionIcon(icon: ImageVector,label: String,onClick: () -> Unit) { IconButton(onClick = onClick,modifier = Modifier.size(40.dp)) { Icon(icon,label,Modifier.size(17.dp),tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
@Composable private fun ExpandableBlock(title: String,icon: ImageVector,body: String,code: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Surface(onClick = { open = !open },shape = RoundedCornerShape(14.dp),color = MaterialTheme.colorScheme.surfaceContainerLow,border = BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)) {
            Row(Modifier.fillMaxWidth().padding(13.dp),verticalAlignment = Alignment.CenterVertically) { Icon(icon,null,Modifier.size(17.dp),tint = MaterialTheme.colorScheme.primary); Text(title,style = MaterialTheme.typography.labelMedium,modifier = Modifier.weight(1f).padding(horizontal = 9.dp),maxLines = 2); Icon(if(open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,null,Modifier.size(18.dp)) }
        }
        AnimatedVisibility(open) { if(code) CodeBlock(body,"Tool details") else Text(body,style = MaterialTheme.typography.bodyMedium,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(13.dp)) }
    }
}

@Composable internal fun HistoryDrawer(s: ChatState,onNew: () -> Unit,onRefresh: () -> Unit,onSearch: (String) -> Unit,onMoreHistory: () -> Unit,onOpen: (ChatSession) -> Unit,onMore: (ChatSession) -> Unit,onArchived: (Boolean) -> Unit,onWorkspace: () -> Unit,onSettings: () -> Unit,onExplore: () -> Unit,onModels: () -> Unit) {
    val query = s.historyQuery
    var searching by rememberSaveable { mutableStateOf(false) }
    val historyList = rememberLazyListState()
    LaunchedEffect(historyList,s.sessions.size,s.historyCursor,s.historyLoading) {
        snapshotFlow { historyList.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }.distinctUntilChanged().collect { last ->
            if(last >= s.sessions.size - 6 && s.historyCursor.isNotBlank() && !s.historyLoading) onMoreHistory()
        }
    }
    // Search membership comes from the server (which can search beyond titles).
    val sessions = remember(s.sessions,s.pinned) { s.sessions.sortedWith(compareByDescending<ChatSession> { it.id in s.pinned }.thenByDescending { it.updated }.thenByDescending { it.id }) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 30.dp,end = 22.dp,top = 10.dp,bottom = 12.dp),verticalAlignment = Alignment.CenterVertically) {
            Text("Lattice",fontSize = 27.sp,fontWeight = FontWeight.SemiBold,letterSpacing = (-.7).sp,modifier = Modifier.weight(1f))
            FloatingIcon(Icons.Outlined.Search,"Search conversations",{ searching = !searching })
        }
        if(searching) OutlinedTextField(query,onSearch,modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp).semantics { contentDescription = "Search history" },placeholder = { Text("Search conversations",fontSize = 14.sp) },singleLine = true,shape = CircleShape)
        Column(Modifier.verticalScroll(rememberScrollState()).weight(.48f,fill = false)) {
            DrawerAction(Icons.Outlined.FolderOpen,"Workspaces",onClick = onWorkspace)
            if(s.discovery.agents.isNotEmpty()) DrawerAction(Icons.Outlined.SmartToy,"Agents & models",onClick = onModels)
            if(s.discovery.commands.isNotEmpty() || s.discovery.skills.isNotEmpty()) DrawerAction(Icons.Outlined.GridView,"Explore",onClick = onExplore)
            DrawerAction(Icons.Outlined.Archive,if(s.archived) "Recent conversations" else "Archived",onClick = { onArchived(!s.archived) })
        }
        HorizontalDivider(Modifier.padding(horizontal = 30.dp,vertical = 20.dp),color = MaterialTheme.colorScheme.outlineVariant)
        PullToRefreshBox(isRefreshing = s.historyRefreshing,onRefresh = onRefresh,modifier = Modifier.weight(1f)) {
        LazyColumn(Modifier.fillMaxSize().semantics { contentDescription = "Conversation history" },state = historyList,contentPadding = PaddingValues(horizontal = 10.dp)) {
            if(sessions.isEmpty() && !s.historyLoading && !s.historyRefreshing && !s.connecting) item { Text(if(query.isBlank()) "Your conversations will appear here." else "No matching conversations",style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(18.dp)) }
            items(sessions,key = { it.id }) { session ->
                    Surface(onClick = { onOpen(session) },shape = RoundedCornerShape(12.dp),color = if(s.current?.id == session.id) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent) {
                        Row(Modifier.padding(start = 20.dp).heightIn(min = 48.dp),verticalAlignment = Alignment.CenterVertically) {
                            if(session.forkSourceId.isNotBlank()) Icon(Icons.Outlined.CallSplit,"Branched conversation",Modifier.size(15.dp).padding(end = 3.dp))
                            else if(session.parentId.isNotBlank()) Icon(Icons.Outlined.SubdirectoryArrowRight,"Spawned conversation",Modifier.size(15.dp).padding(end = 3.dp))
                            if(session.id in s.pinned) Icon(Icons.Outlined.PushPin,null,Modifier.size(13.dp))
                            Text(session.title,fontSize = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis,modifier = Modifier.weight(1f))
                            if(session.id in s.unreadSessions) Box(Modifier.padding(start = 8.dp).size(8.dp).background(UnreadBlue,CircleShape)
                                .semantics { contentDescription = "Unread on this device" })
                            val awaiting = s.approvals.any { it.sessionId == session.id }
                            if(awaiting || session.id in s.activeSessions) Icon(if(awaiting) Icons.Outlined.PendingActions else Icons.Outlined.Sync,
                                if(awaiting) "Approval needed" else "Task running",Modifier.padding(start = 6.dp).size(16.dp),tint = MaterialTheme.colorScheme.primary)
                            IconButton(onClick = { onMore(session) },modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.MoreHoriz,"Options for ${session.title}",Modifier.size(18.dp),tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
            }
            if(s.historyLoading || s.connecting || s.historyRefreshing && sessions.isEmpty()) items(if(sessions.isEmpty()) 6 else 2,key = { "history-skeleton-$it" },contentType = { "skeleton" }) { LoadingSkeleton(history = true) }
        }
        }
        Row(Modifier.fillMaxWidth().padding(start = 32.dp,end = 24.dp,top = 16.dp,bottom = 18.dp),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.SpaceBetween) {
            Button(onClick = onNew,shape = CircleShape,colors = ButtonDefaults.buttonColors(containerColor = Pine,contentColor = Color.White),contentPadding = PaddingValues(horizontal = 20.dp,vertical = 13.dp)) {
                Icon(Icons.Outlined.EditNote,null,Modifier.size(22.dp)); Text("Chat",fontSize = 17.sp,modifier = Modifier.padding(start = 10.dp))
            }
            GlassSurface(Modifier.size(50.dp)) {
                IconButton(onClick = onSettings,modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.PersonOutline,"Settings",Modifier.size(21.dp))
                    }
                }
            }
        }
    }
}
@Composable private fun DrawerAction(icon: ImageVector,label: String,onClick: () -> Unit) { Surface(onClick = onClick,color = Color.Transparent,modifier = Modifier.fillMaxWidth()) { Row(Modifier.padding(horizontal = 30.dp,vertical = 15.dp),verticalAlignment = Alignment.CenterVertically) { Icon(icon,null,Modifier.size(22.dp)); Text(label,fontSize = 17.sp,fontWeight = FontWeight.Medium,modifier = Modifier.padding(start = 17.dp),maxLines = 1,overflow = TextOverflow.Ellipsis) } } }
private fun dateGroup(time: Long): String {
    val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY,0); set(Calendar.MINUTE,0); set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0) }.timeInMillis
    return when { time >= today -> "Today"; time >= today - 86_400_000 -> "Yesterday"; time >= today - 7*86_400_000 -> "Previous 7 days"; else -> "Earlier" }
}
