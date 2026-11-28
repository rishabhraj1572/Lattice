package app.lattice.ui

import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import app.lattice.data.ContentBlock
import app.lattice.data.ResponseActivity
import java.util.Locale

internal fun durationLabel(ms: Long): String {
    val safe = ms.coerceAtLeast(0)
    if(safe < 1_000) return String.format(Locale.ROOT,"%.1f seconds",safe / 1000.0)
    val seconds = safe / 1_000
    return listOf(seconds / 3_600 to "hour",seconds % 3_600 / 60 to "minute",seconds % 60 to "second")
        .filter { it.first > 0 }.joinToString(" ") { (value,unit) -> "$value $unit${if(value == 1L) "" else "s"}" }
}

internal fun responseActivityTitle(activity: ResponseActivity,active: Boolean,chatMode: Boolean): String {
    // Prefer isolated, complete provider reasoning intervals. The grouped row
    // also covers tools: its response-time fallback is disclosed when expanded.
    // Never estimate a historical duration from this device's wall clock.
    val duration = activity.reasoningMs ?: activity.responseMs
    return when {
        chatMode && active -> "Thinking…"
        chatMode && activity.failed -> "Thinking · Failed"
        chatMode -> duration?.let { "Thought for ${durationLabel(it)}" } ?: "Thought · duration unavailable"
        active -> "Processing…"
        activity.failed -> "Response activity · Failed"
        activity.reasoningMs != null -> "Reasoning activity · ${durationLabel(activity.reasoningMs!!)}"
        activity.responseMs != null -> "Response activity · ${durationLabel(activity.responseMs!!)}"
        else -> "Response activity"
    }
}

/** Exactly one collapsed indicator for a logical response, even across tool-loop steps. */
@Composable internal fun ResponseActivityCard(activity: ResponseActivity,active: Boolean,chatMode: Boolean) {
    var open by rememberSaveable(activity.ownerId) { mutableStateOf(false) }
    val title = responseActivityTitle(activity,active,chatMode)
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Surface(onClick = { open = !open },color = androidx.compose.ui.graphics.Color.Transparent,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "Response activity details"
                stateDescription = if(open) "Expanded" else "Collapsed"
            }) {
            Row(Modifier.heightIn(min = 44.dp).padding(vertical = 8.dp),verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                ActivityPulse(active) { modifier ->
                    Box(modifier.padding(end = 8.dp).size(12.dp).border(1.dp,MaterialTheme.colorScheme.onSurfaceVariant,CircleShape))
                }
                Text(title,style = MaterialTheme.typography.bodyLarge,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.weight(1f))
                Icon(if(open) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.ChevronRight,null,Modifier.size(17.dp))
            }
        }
        if(open) Column(Modifier.padding(start = 18.dp,bottom = 14.dp)) {
            if(chatMode) Text("Reasoning and tool activity reported by the server.",
                style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
            if(chatMode) (activity.reasoningMs?.let { "Reported reasoning time · ${durationLabel(it)}" }
                ?: activity.responseMs?.let { "Response time · ${durationLabel(it)}" })?.let {
                Text(it,style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(if(activity.reasoningMs != null) "Union of provider-reported reasoning intervals; overlapping time counted once."
                else "Response wall time includes generation and tools; it is not isolated thinking time.",
                style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
            if(activity.details.none { it.type == "reasoning" && it.text.isNotBlank() })
                Text("No reasoning summary was exposed by the provider.",style = MaterialTheme.typography.bodySmall,modifier = Modifier.padding(vertical = 8.dp))
            activity.details.forEachIndexed { index,block -> key("${activity.ownerId}-$index-${block.id}") {
                if(block.type == "reasoning" && block.text.isNotBlank()) {
                    Text("Provider-exposed summary",style = MaterialTheme.typography.labelSmall,modifier = Modifier.padding(top = 10.dp))
                    RichText(block.text,streaming = active && block.completedAt == 0L)
                }
                if(chatMode && block.type == "tool") ActivityCard(block,
                    active = active && block.status in listOf("streaming","running","pending"),chatMode = true)
            } }
        }
    }
}

@Composable private fun ActivityPulse(active: Boolean,content: @Composable (Modifier) -> Unit) {
    val context = LocalContext.current
    val motion = remember(context) { Settings.Global.getFloat(context.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f) > 0f }
    if(active && motion) {
        val transition = rememberInfiniteTransition(label = "Activity")
        val opacity by transition.animateFloat(.38f,1f,infiniteRepeatable(tween(900),RepeatMode.Reverse),label = "Activity pulse")
        content(Modifier.alpha(opacity))
    } else content(Modifier)
}

@Composable internal fun ActivityCard(block: ContentBlock,active: Boolean,chatMode: Boolean = false) {
    var open by rememberSaveable(block.id,block.type) { mutableStateOf(false) }
    val thinking = block.type == "reasoning"
    val duration = block.durationMs?.let(::durationLabel)
    val phase = when(block.status) { "completed" -> "Done"; "error" -> "Failed"; "cancelled" -> "Cancelled"; "streaming", "pending" -> "Preparing"; else -> if(active) "Running" else "Tool activity" }
    val action = when(block.name.lowercase()) {
        "read", "read_file" -> "Read file"; "edit", "write", "apply_patch" -> "Edit files"
        "bash", "shell", "execute" -> "Run command"; "glob", "grep", "search" -> "Search workspace"
        "webfetch", "websearch" -> "Search the web"; "task", "subagent" -> "Background task"
        else -> block.name.replace('_',' ').replaceFirstChar(Char::titlecase).ifBlank { "Tool" }
    }
    val title = if(thinking) when { active -> "Thinking…"; duration != null -> "Thought for $duration"; else -> "Thinking summary" } else "$action · $phase"
    val description = if(thinking) if(open) "Hide thinking summary" else "Show thinking summary" else if(open) "Hide tool details" else "Show tool details"
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Surface(onClick = { open = !open },color = androidx.compose.ui.graphics.Color.Transparent,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = description; stateDescription = if(open) "Expanded" else "Collapsed" }) {
            Row(Modifier.heightIn(min = 44.dp).padding(vertical = 8.dp),verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if(!thinking) Icon(if(block.status == "error") Icons.Outlined.ErrorOutline else Icons.Outlined.Terminal,null,
                    Modifier.padding(end = 8.dp).size(17.dp),tint = if(block.status == "error") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                if(thinking && active) ActivityPulse(true) { modifier ->
                    Box(modifier.padding(end = 8.dp).size(12.dp).border(1.dp,MaterialTheme.colorScheme.onSurfaceVariant,CircleShape))
                }
                Column(Modifier.weight(1f,false)) {
                    // Animate only the redundant indicator, never the readable status label.
                    Text(title,style = MaterialTheme.typography.bodyLarge,color = if(block.status == "error") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    // Never subtract this phone's wall clock from the server's clock. A
                    // duration is shown only once both server timestamps are available.
                    val subtitle = if(thinking) null else listOfNotNull(if(chatMode) "Server activity · Chat" else null,duration,
                        block.progress.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { null }
                    subtitle?.let { Text(it,style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant,maxLines = 2) }
                }
                Icon(if(open) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.ChevronRight,null,Modifier.padding(start = 7.dp).size(17.dp),tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // No expand/collapse motion when Android animations are disabled; content remains selectable.
        if(open) Row(Modifier.padding(top = 7.dp,bottom = 14.dp).height(IntrinsicSize.Min)) {
            androidx.compose.foundation.layout.Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
            Column(Modifier.padding(start = 14.dp)) {
            if(thinking) {
                Text("Provider-exposed summary",style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                if(block.text.isNotBlank()) RichText(block.text,streaming = active)
                else Text("No summary text was exposed by the provider.",style = MaterialTheme.typography.bodySmall)
            } else {
                Text(block.name.ifBlank { "Tool" },style = MaterialTheme.typography.labelSmall)
                if(block.input.isNotBlank()) CodeBlock(block.input,"Input",streaming = active)
                if(block.output.isNotBlank()) CodeBlock(block.output,if(block.status == "error") "Error" else "Output")
                if(block.input.isBlank() && block.output.isBlank()) Text("Waiting for server details.",style = MaterialTheme.typography.bodySmall)
            }
            }
        }
    }
}
