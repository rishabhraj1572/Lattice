@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.lattice.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lattice.ChatState
import app.lattice.data.*
import kotlin.math.roundToInt

/** One stable text editor across collapsed, focused, menu, variant and dictation states. */
@Composable internal fun Composer(s: ChatState,maxHeight: Dp,active: Boolean = true,onDraft: (String) -> Unit,onModels: () -> Unit,
    onAttach: (Array<String>) -> Unit,onSend: () -> Unit,onStop: () -> Unit,onRemove: (Int) -> Unit,
    onVariant: (String) -> Unit,onError: (String) -> Unit,onDictationDraft: (ChatState,String) -> Boolean,
    dictationFactory: (Context,(String) -> Unit,(String) -> Unit) -> InlineDictation = { context,result,error -> InlineDictation(context,result,error) },
    onCamera: () -> Unit = {},onCancelPreparation: () -> Unit = {},onRetryPreparation: () -> Unit = {},onCancelSubmission: () -> Unit = {},onAcknowledgeDictation: () -> Unit = {}) {
    val ownerKey = "${s.profile?.id}:${s.conversationKey}"
    var value by rememberSaveable(ownerKey,stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(s.draft,TextRange(s.draft.length))) }
    val field = if(value.text == s.draft) value else TextFieldValue(s.draft,TextRange(s.draft.length))
    SideEffect { if(value.text != s.draft) value = field }
    var focused by remember(ownerKey) { mutableStateOf(false) }
    var extras by remember(ownerKey) { mutableStateOf(false) }
    var effortOpen by remember(ownerKey) { mutableStateOf(false) }
    var consent by remember(ownerKey) { mutableStateOf(false) }
    var attachmentInfo by remember(ownerKey) { mutableStateOf(false) }
    var dictationInfo by remember(ownerKey) { mutableStateOf(false) }
    var permissionOwner by remember(ownerKey) { mutableStateOf<String?>(null) }
    var dictationBase by remember(ownerKey) { mutableStateOf<TextFieldValue?>(null) }
    var dictationSnapshot by remember(ownerKey) { mutableStateOf<ChatState?>(null) }
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    var hadIme by remember(ownerKey) { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if(hadIme && !imeVisible) focusManager.clearFocus()
        hadIme = imeVisible
    }
    val lifecycle = LocalLifecycleOwner.current
    val onResult by rememberUpdatedState<(String) -> Unit> { spoken ->
        val base = dictationBase
        val expected = dictationSnapshot
        // The editor is read-only while listening; never replace a concurrently restored draft.
        if(base != null && expected != null && active && lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && s.ownsDraft(expected)) {
            val start = base.selection.min; val end = base.selection.max
            val before = base.text.substring(0,start); val after = base.text.substring(end)
            val insertion = (if(before.isNotEmpty() && !before.last().isWhitespace()) " " else "") + spoken +
                if(after.isNotEmpty() && !after.first().isWhitespace()) " " else ""
            val text = before + insertion + after
            if(onDictationDraft(expected,text)) value = TextFieldValue(text,TextRange(before.length + insertion.length))
            else onError("The draft changed while dictating. Dictation was not inserted; your newer draft is unchanged.")
        } else onError("The draft changed while dictating. Dictation was not inserted; your newer draft is unchanged.")
        dictationBase = null; dictationSnapshot = null
    }
    val error by rememberUpdatedState(onError)
    val dictation = remember(ownerKey,context,dictationFactory) { dictationFactory(context,{ onResult(it) },{ error(it) }) }
    DisposableEffect(dictation,lifecycle) {
        val observer = LifecycleEventObserver { _,event -> if(event == Lifecycle.Event.ON_STOP) {
            permissionOwner = null; consent = false; extras = false; effortOpen = false; dictationBase = null; dictationSnapshot = null; dictation.cancel()
        } }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer); dictation.cancel() }
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(permissionOwner == ownerKey && active && lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            if(granted) { dictationBase = field; dictationSnapshot = s; dictation.start() }
            else onError("Microphone access was not granted. Your draft is unchanged; you can type instead.")
        }
        permissionOwner = null
    }
    fun startDictation() {
        if(!active || !lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            dictationBase = field; dictationSnapshot = s; dictation.start()
        } else { permissionOwner = ownerKey; microphonePermission.launch(Manifest.permission.RECORD_AUDIO) }
    }
    fun requestDictation() { if(s.dictationWarningAcknowledged) startDictation() else consent = true }
    LaunchedEffect(active) {
        if(!active) { permissionOwner = null; consent = false; extras = false; effortOpen = false; dictationBase = null; dictationSnapshot = null; dictation.cancel() }
    }
    BackHandler(extras || effortOpen || dictation.phase != DictationPhase.Idle) {
        when { dictation.phase != DictationPhase.Idle -> dictation.cancel(); effortOpen -> effortOpen = false; else -> extras = false }
    }
    val hasContent = s.draft.isNotBlank() || s.attachments.isNotEmpty()
    val expanded = maxHeight >= 130.dp && (focused && imeVisible || hasContent || effortOpen)
    val duration = motionDuration()
    val variants = s.model?.variants.orEmpty().filter(String::isNotBlank).distinct()
    LaunchedEffect(variants) { if(variants.isEmpty()) effortOpen = false }
    @Composable fun AddButton() {
        Box {
            IconButton(onClick = { extras = !extras },enabled = active,modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Add,"Add attachments or choose model",Modifier.size(27.dp)) }
            DropdownMenu(extras,{ extras = false },shape = RoundedCornerShape(22.dp),containerColor = MaterialTheme.colorScheme.surface,
                properties = PopupProperties(focusable = false,dismissOnBackPress = false)) {
                DropdownMenuItem(text = { Text("Camera") },leadingIcon = { Icon(Icons.Outlined.PhotoCamera,null) },onClick = { extras = false; onCamera() })
                DropdownMenuItem(text = { Text("Files") },leadingIcon = { Icon(Icons.Outlined.AttachFile,null) },onClick = { extras = false; onAttach(arrayOf("*/*")) })
                DropdownMenuItem(text = { Text("Photos") },leadingIcon = { Icon(Icons.Outlined.Image,null) },onClick = { extras = false; onAttach(arrayOf("image/*")) })
                DropdownMenuItem(text = { Text("Attachment limits") },leadingIcon = { Icon(Icons.Outlined.Info,null) },onClick = { extras = false; attachmentInfo = true })
                DropdownMenuItem(text = { Text("Dictation privacy") },leadingIcon = { Icon(Icons.Outlined.MicNone,null) },onClick = { extras = false; dictationInfo = true })
                if(variants.isNotEmpty()) DropdownMenuItem(text = { Text("Reasoning / model variant") },leadingIcon = { Icon(Icons.Outlined.AutoAwesome,null) },onClick = { extras = false; effortOpen = true })
                DropdownMenuItem(text = { Text(s.model?.name ?: "Server default") },leadingIcon = { Icon(Icons.Outlined.Tune,null) },onClick = { extras = false; onModels() })
            }
        }
    }
    @Composable fun SendButton() {
        val enabled = active && !s.sending && !s.preparingAttachments && (s.busy || !hasContent || s.connection?.sessionPolicies == true)
        FilledIconButton(onClick = { when { s.busy -> onStop(); hasContent -> { keyboard?.hide(); focusManager.clearFocus(); onSend() }; else -> requestDictation() } },enabled = enabled,modifier = Modifier.size(44.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = if(!hasContent && !s.busy) Pine else MaterialTheme.colorScheme.onSurface,contentColor = if(!hasContent && !s.busy) Color.White else MaterialTheme.colorScheme.surface)) {
            if(s.sending) CircularProgressIndicator(Modifier.size(16.dp),strokeWidth = 2.dp)
            else Icon(when { s.busy -> Icons.Outlined.Stop; hasContent -> Icons.Outlined.ArrowUpward; else -> VoiceIcon },when { s.busy -> "Stop generating"; hasContent -> "Send message"; else -> "Voice input" },Modifier.size(if(s.busy) 19.dp else 22.dp))
        }
    }
    GlassSurface(Modifier.fillMaxWidth().heightIn(max = maxHeight).testTag("Floating composer"),shape = RoundedCornerShape(LatticeDesign.composerRadius)) {
        Column(Modifier.animateContentSize(tween(duration)).padding(5.dp)) {
            if(dictation.phase != DictationPhase.Idle) DictationControls(dictation)
            // Keep the same editor node and focus connection; hiding it doesn't dismiss the IME.
            Column(if(dictation.phase == DictationPhase.Idle) Modifier.heightIn(max = maxHeight)
                else Modifier.height(0.dp).clipToBounds().clearAndSetSemantics { }) {
                if(s.attachments.isNotEmpty()) AttachmentStrip(s.attachments,onRemove)
                if(s.preparingAttachments || s.attachmentError != null || s.sending && s.attachments.isEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),verticalAlignment = Alignment.CenterVertically) {
                    Text(if(s.preparingAttachments) s.preparationProgress else s.attachmentError ?: if(s.uploadProgress != null) "Uploading ${(s.uploadProgress*100).toInt()}%" else "Sending…",style = MaterialTheme.typography.labelSmall,modifier = Modifier.weight(1f))
                    if(s.attachmentError != null) TextButton(onClick = onRetryPreparation) { Text("Retry") }
                    TextButton(onClick = if(s.preparingAttachments) onCancelPreparation else if(s.sending) onCancelSubmission else { {} }) { Text(if(s.sending || s.preparingAttachments) "Cancel" else "") }
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp),verticalAlignment = Alignment.CenterVertically) {
                    if(!expanded) AddButton()
                    BasicTextField(field,{ next -> if(active && dictation.phase == DictationPhase.Idle) { value = next; if(next.text != s.draft) onDraft(next.text) } },
                        modifier = Modifier.weight(1f).heightIn(min = 24.dp,max = (maxHeight - (if(expanded) 64.dp else 10.dp) - (if(s.attachments.isEmpty()) 0.dp else 102.dp)).coerceAtLeast(24.dp))
                            .padding(horizontal = if(expanded) 14.dp else 0.dp,vertical = 10.dp).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "Message input" },maxLines = if(expanded) 7 else 1,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp,color = MaterialTheme.colorScheme.onSurface),keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorationBox = { editor -> Box { if(s.draft.isEmpty()) Text(if(s.mode == ConversationMode.Chat) "Ask anything" else "Work with AI",fontSize = 16.sp,color = MaterialTheme.colorScheme.onSurfaceVariant); editor() } })
                    if(!expanded) SendButton()
                }
                if(expanded) AnimatedContent(effortOpen,transitionSpec = { fadeIn(tween(duration.coerceAtMost(140))) togetherWith fadeOut(tween(duration.coerceAtMost(100))) },label = "Composer controls") { selecting ->
                    if(selecting && variants.isNotEmpty()) VariantSelector(s.variant,variants,active && !s.busy && !s.sending,onVariant,{ effortOpen = false })
                    else Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                        AddButton(); Spacer(Modifier.weight(1f))
                        if(variants.isNotEmpty()) IconButton(onClick = { effortOpen = true },enabled = active && !s.busy && !s.sending) {
                            Icon(Icons.Outlined.AutoAwesome,"Reasoning variant: ${s.variant.ifBlank { "Server default" }}",tint = if(s.variant.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { requestDictation() },enabled = active) { Icon(Icons.Outlined.MicNone,"Dictate message",Modifier.size(23.dp)) }
                        SendButton(); Spacer(Modifier.width(1.dp))
                    }
                }
            }
        }
    }
    if(consent) AlertDialog(onDismissRequest = { consent = false },icon = { Icon(Icons.Outlined.Mic,null) },title = { Text("Dictate with Android") },
        text = { Text(dictationDisclosure) },
        confirmButton = { TextButton(onClick = { consent = false; onAcknowledgeDictation(); startDictation() }) { Text("Continue") } },dismissButton = { TextButton(onClick = { consent = false }) { Text("Cancel") } })
    if(attachmentInfo) AlertDialog(onDismissRequest = { attachmentInfo = false },title = { Text("Attachment limits") },text = { Text(AttachmentPolicy.disclosure) },confirmButton = { TextButton(onClick = { attachmentInfo = false }) { Text("OK") } })
    if(dictationInfo) AlertDialog(onDismissRequest = { dictationInfo = false },title = { Text("Dictation privacy") },text = { Text(dictationDisclosure) },confirmButton = { TextButton(onClick = { dictationInfo = false }) { Text("OK") } })
}

private const val dictationDisclosure = "Android's speech service processes microphone audio under its own privacy settings and may use its network service. Lattice uses on-device recognition when available, otherwise requests offline recognition. No audio is stored by Lattice or sent to your OpenCode server. The result becomes editable text, not a conversation or automatic send. This notice is always available under Add → Dictation privacy."

@Composable internal fun AttachmentSendGate(s: ChatState,onAcknowledge: () -> Unit,onSend: () -> Unit,content: @Composable (() -> Unit) -> Unit) {
    var review by remember(s.profile?.id,s.conversationKey) { mutableStateOf(false) }
    content { if(s.attachments.isNotEmpty() && !s.attachmentWarningAcknowledged) review = true else onSend() }
    if(review) AlertDialog(onDismissRequest = { review = false },title = { Text("Send ${s.attachments.size} attachments?") },
        text = { Text(AttachmentPolicy.disclosure + "\n\nThis notice is always available under Add → Attachment limits.") },
        confirmButton = { TextButton(onClick = { review = false; onAcknowledge(); onSend() }) { Text("Send all together") } },
        dismissButton = { TextButton(onClick = { review = false }) { Text("Review files") } })
}

@Composable private fun VariantSelector(selected: String,variants: List<String>,enabled: Boolean,onSelect: (String) -> Unit,onClose: () -> Unit) {
    val choices = remember(variants) { listOf("") + variants }
    var position by remember(choices,selected) { mutableFloatStateOf(choices.indexOf(selected).coerceAtLeast(0).toFloat()) }
    val index = position.roundToInt().coerceIn(choices.indices)
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().semantics { contentDescription = "Server-supported model variants" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(choices[index].ifBlank { "Server default" },style = MaterialTheme.typography.labelMedium,modifier = Modifier.weight(1f).padding(start = 14.dp))
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close,"Close reasoning selector") }
        }
        Slider(position,{ next ->
            if(next.roundToInt() != position.roundToInt()) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            position = next
        },enabled = enabled,valueRange = 0f..choices.lastIndex.toFloat(),steps = (choices.size-2).coerceAtLeast(0),
            onValueChangeFinished = { position = index.toFloat(); onSelect(choices[index]) },
            modifier = Modifier.padding(horizontal = 10.dp).semantics { contentDescription = "Model variant"; stateDescription = choices[index].ifBlank { "Server default" } })
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            choices.forEach { choice -> FilterChip(selected == choice,{ haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(choice) },enabled = enabled,label = { Text(choice.ifBlank { "Default" }) }) }
        }
    }
}
