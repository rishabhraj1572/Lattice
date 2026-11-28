package app.lattice.ui

import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Small, shared geometry values; no device-specific pixel positions or iOS chrome. */
internal object LatticeDesign {
    val headerButton = 48.dp
    val icon = 23.dp
    val composerRadius = 29.dp
    val surfaceRadius = 26.dp
    val messageMargin = 16.dp
    const val transitionMs = 240
}

@Composable internal fun motionDuration(): Int {
    val context = LocalContext.current
    // Compose also observes Android's duration scale. This explicit zero avoids
    // indefinitely-running effects in reduced-motion accessibility acceptance.
    return if(Settings.Global.getFloat(context.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f) == 0f) 0 else LatticeDesign.transitionMs
}

/** Lightweight glass fallback: alpha + hairline + low elevation, no offscreen blur. */
@Composable internal fun GlassSurface(modifier: Modifier = Modifier,shape: Shape = CircleShape,content: @Composable () -> Unit) {
    Surface(modifier,shape = shape,color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(.6.dp,MaterialTheme.colorScheme.outlineVariant),shadowElevation = 1.dp,content = content)
}

@Composable internal fun FloatingIcon(icon: ImageVector,label: String,onClick: () -> Unit,modifier: Modifier = Modifier) {
    GlassSurface(modifier.size(LatticeDesign.headerButton)) {
        IconButton(onClick = onClick,modifier = Modifier.fillMaxSize()) { Icon(icon,label,Modifier.size(LatticeDesign.icon)) }
    }
}

/** Two clean strokes, matching the reference rather than a Material hamburger. */
internal val SidebarIcon: ImageVector by lazy {
    ImageVector.Builder("Sidebar",24.dp,24.dp,24f,24f).apply {
        path(stroke = SolidColor(Color.Black),strokeLineWidth = 1.8f,strokeLineCap = StrokeCap.Round) {
            moveTo(4f,8f); lineTo(20f,8f); moveTo(4f,16f); lineTo(14f,16f)
        }
    }.build()
}
internal val VoiceIcon: ImageVector by lazy {
    ImageVector.Builder("Voice",24.dp,24.dp,24f,24f).apply {
        path(stroke = SolidColor(Color.Black),strokeLineWidth = 2.2f,strokeLineCap = StrokeCap.Round) {
            moveTo(4f,10f); lineTo(4f,14f); moveTo(8f,6f); lineTo(8f,18f)
            moveTo(12f,3f); lineTo(12f,21f); moveTo(16f,7f); lineTo(16f,17f); moveTo(20f,10f); lineTo(20f,14f)
        }
    }.build()
}

internal fun sidebarDestination(progress: Float,velocity: Float,flingThreshold: Float): Boolean =
    if(abs(velocity) >= flingThreshold) velocity > 0 else progress >= .5f

private val LocalSidebarExclusions = compositionLocalOf<MutableMap<Any,Rect>?> { null }
/** Editors own their horizontal selection gestures, even before they consume touch slop. */
internal fun Modifier.sidebarGestureExcluded(): Modifier = composed {
    val bounds = LocalSidebarExclusions.current; val key = remember { Any() }
    DisposableEffect(bounds) { onDispose { bounds?.remove(key) } }
    onGloballyPositioned { bounds?.set(key,it.boundsInRoot()) }
}

/** Sidebar lives behind the translated conversation. Children get first refusal:
 * vertical scrolling, code scrollers and selection keep their gestures. */
@Composable internal fun SlidingSidebar(open: Boolean,onOpenChange: (Boolean) -> Unit,
    sidebar: @Composable () -> Unit,content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val panelWidth = maxWidth * .78f
        val distance = with(density) { panelWidth.toPx() }
        val scope = rememberCoroutineScope()
        val duration = motionDuration()
        val haptic = LocalHapticFeedback.current
        val direction = LocalLayoutDirection.current
        val backInset = with(density) { WindowInsets.systemGestures.getLeft(this,direction).toDp() }.coerceAtLeast(24.dp)
        val stripStart = with(density) { backInset.toPx() }
        val exclusions = remember { mutableMapOf<Any,Rect>() }
        var origin by remember { mutableStateOf(Offset.Zero) }
        val desiredOpen by rememberUpdatedState(open)
        val flingThreshold = with(density) { 400.dp.toPx() }
        var progress by remember { mutableFloatStateOf(if(open) 1f else 0f) }
        var dragging by remember { mutableStateOf(false) }
        var target by remember { mutableStateOf(open) }
        var settling by remember { mutableStateOf<Job?>(null) }
        fun settle(next: Boolean,velocity: Float = 0f) {
            settling?.cancel(); target = next
            settling = scope.launch {
                val ownJob = coroutineContext[Job]
                try {
                    val end = if(next) 1f else 0f
                    if(duration == 0) progress = end
                    else animate(progress,end,initialVelocity = velocity / distance.coerceAtLeast(1f),
                        animationSpec = spring(dampingRatio = 1f,stiffness = 650f,visibilityThreshold = .001f)) { value,_ -> progress = value.coerceIn(0f,1f) }
                } finally {
                    // Job.isActive is not snapshot state. Publish completion so draggable
                    // stops intercepting child taps once settling ends; old jobs own no newer settle.
                    if(settling === ownJob) settling = null
                }
            }
        }
        LaunchedEffect(open,duration) {
            if(!dragging && (target != open || settling?.isActive != true && progress != (if(open) 1f else 0f))) settle(open)
        }
        val dragState = rememberDraggableState { delta -> progress = (progress + delta / distance.coerceAtLeast(1f)).coerceIn(0f,1f) }
        val beginDrag: suspend CoroutineScope.(androidx.compose.ui.geometry.Offset) -> Unit = {
            settling?.cancel(); dragging = true
        }
        val endDrag: suspend CoroutineScope.(Float) -> Unit = { velocity ->
            dragging = false
            val next = sidebarDestination(progress,velocity,flingThreshold)
            if(next != target) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            settle(next,velocity); onOpenChange(next)
        }
        CompositionLocalProvider(LocalSidebarExclusions provides exclusions) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.localToRoot(Offset.Zero) }.pointerInput(open,distance,stripStart) {
            if(open) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false,pass = PointerEventPass.Main)
                if(down.position.x < stripStart || exclusions.values.any { it.contains(down.position + origin) }) return@awaitEachGesture
                val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis,down.position) }
                var movement = Offset.Zero
                var accepted: PointerInputChange? = null
                // Main bubbles from child to parent. Never steal a consumed code/
                // selection gesture, vertical drag, multi-touch or Android back edge.
                while(true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    if(event.changes.count { it.pressed } > 1) break
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if(!change.pressed || change.isConsumed) break
                    tracker.addPosition(change.uptimeMillis,change.position)
                    movement += change.positionChange()
                    if(abs(movement.y) > viewConfiguration.touchSlop && abs(movement.y) > abs(movement.x)) break
                    if(movement.x < -viewConfiguration.touchSlop) break
                    if(movement.x > viewConfiguration.touchSlop && movement.x > abs(movement.y) * 1.25f) {
                        change.consume(); settling?.cancel(); dragging = true
                        val over = movement.x - kotlin.math.sign(movement.x) * viewConfiguration.touchSlop
                        progress = (progress + over / distance.coerceAtLeast(1f)).coerceIn(0f,1f)
                        accepted = change; break
                    }
                }
                val drag = accepted ?: return@awaitEachGesture
                try {
                    var completed = false
                    while(true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if(event.changes.count { it.pressed } > 1) break
                        val change = event.changes.firstOrNull { it.id == drag.id } ?: break
                        if(change.isConsumed) break
                        tracker.addPosition(change.uptimeMillis,change.position)
                        if(!change.pressed) { completed = true; change.consume(); break }
                        progress = (progress + change.positionChange().x / distance.coerceAtLeast(1f)).coerceIn(0f,1f)
                        change.consume()
                    }
                    dragging = false
                    val velocity = if(completed) tracker.calculateVelocity().x else 0f
                    val next = sidebarDestination(progress,velocity,flingThreshold)
                    if(next != target) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    settle(next,velocity); onOpenChange(next)
                } finally {
                    // Navigation/configuration can cancel a suspended pointer owner.
                    // Never leave an invisible drag suppressing the new logical target.
                    if(dragging) { dragging = false; settle(desiredOpen) }
                }
            }
        }) {
        if(open || progress > .001f) Box(Modifier.width(panelWidth).fillMaxHeight()
            .draggable(dragState,Orientation.Horizontal,startDragImmediately = settling?.isActive == true,onDragStarted = beginDrag,onDragStopped = endDrag)) { sidebar() }
        Box(Modifier.fillMaxSize().graphicsLayer {
            translationX = distance * progress
            shape = RoundedCornerShape((32 * progress).dp)
            clip = progress > 0f
            shadowElevation = with(density) { (12 * progress).dp.toPx() }
        }.background(MaterialTheme.colorScheme.background)) {
            content()
            if(open || dragging || progress > .001f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .045f * progress))
                .semantics { contentDescription = "Close history" }
                .clickable { onOpenChange(false) }
                .draggable(dragState,Orientation.Horizontal,startDragImmediately = settling?.isActive == true,onDragStarted = beginDrag,onDragStopped = endDrag))
        }
        }
        }
    }
}
