@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package app.lattice.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.lattice.*
import app.lattice.data.ServerProfile

/** Full-screen grouped settings. The profile label belongs only to this device. */
@Composable fun SettingsSheet(s: ChatState,onDismiss: () -> Unit,onEdit: () -> Unit,onAdd: () -> Unit,
    onProfile: (ServerProfile) -> Unit,onForget: (String) -> Unit,onTheme: (String) -> Unit,onSize: (String) -> Unit,
    onCache: (Boolean) -> Unit,onClear: () -> Unit,onNotifications: (Boolean) -> Unit,onNotificationSettings: () -> Unit,onDiagnostics: (Boolean) -> Unit,
    onModels: () -> Unit,onWorkspace: () -> Unit,onModeInfo: () -> Unit,onReconnect: () -> Unit,onName: (String) -> Unit) {
    var detail by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(s.displayName) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss,properties = DialogProperties(usePlatformDefaultWidth = false,decorFitsSystemWindows = false)) {
        val canvas = if(MaterialTheme.colorScheme.background.red > .5f) Color(0xFFF0F1F5) else MaterialTheme.colorScheme.surfaceContainerLow
        Box(Modifier.fillMaxSize().background(canvas).statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 88.dp,bottom = 32.dp),horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(82.dp)) {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(MaterialTheme.colorScheme.outline.copy(alpha = .50f)),contentAlignment = Alignment.Center) {
                        if(s.displayName.isBlank()) Icon(Icons.Outlined.PersonOutline,null,Modifier.size(39.dp),tint = MaterialTheme.colorScheme.surface)
                        else Text(s.displayName.split(' ').filter(String::isNotBlank).take(2).mapNotNull { it.firstOrNull() }.joinToString("").uppercase(),fontSize = 28.sp,color = MaterialTheme.colorScheme.surface)
                    }
                    GlassSurface(Modifier.align(Alignment.BottomEnd).size(34.dp)) {
                        IconButton(onClick = { name = s.displayName; detail = "name" }) { Icon(Icons.Outlined.Edit,"Edit local profile",Modifier.size(18.dp)) }
                    }
                }
                Text(s.displayName.ifBlank { "Local profile" },fontSize = 21.sp,fontWeight = FontWeight.SemiBold,modifier = Modifier.padding(top = 12.dp))
                Text("Only on this device",style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(top = 4.dp,bottom = 28.dp))
                SettingsGroup {
                    Row(Modifier.fillMaxWidth().padding(22.dp),verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(s.profile?.name ?: "Your connection",fontSize = 17.sp,fontWeight = FontWeight.Medium)
                            Text(s.status,style = MaterialTheme.typography.bodyMedium,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(top = 5.dp))
                        }
                        Button(onClick = { detail = "connections" },shape = CircleShape,colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface,contentColor = MaterialTheme.colorScheme.surface),contentPadding = PaddingValues(horizontal = 17.dp,vertical = 12.dp)) { Text("Manage") }
                    }
                }
                SettingsLabel("Customize Lattice")
                SettingsGroup {
                    SettingsRow(Icons.Outlined.Palette,"Appearance",s.theme) { detail = "appearance" }
                    SettingsDivider()
                    SettingsRow(Icons.Outlined.Tune,"Models & agents") { onModels() }
                    SettingsDivider()
                    SettingsRow(Icons.Outlined.ChatBubbleOutline,"Chat & Work") { onModeInfo() }
                }
                SettingsLabel("Connection")
                SettingsGroup {
                    SettingsRow(Icons.Outlined.FolderOpen,"Workspace",s.profile?.directory?.substringAfterLast('/')?.ifBlank { "Default" } ?: "Default") { onWorkspace() }
                    SettingsDivider()
                    SettingsRow(Icons.Outlined.Dns,"Saved connections",s.profiles.size.toString()) { detail = "connections" }
                    SettingsDivider()
                    SettingsRow(Icons.Outlined.Refresh,"Reconnect",if(s.connecting) "Connecting…" else "",enabled = !s.connecting) { onReconnect() }
                }
                SettingsLabel("App")
                SettingsGroup {
                    SettingsRow(Icons.Outlined.NotificationsNone,"Notifications",if(s.taskNotifications) "On" else "Off") { detail = "notifications" }
                    SettingsDivider()
                    SettingsRow(Icons.Outlined.PrivacyTip,"Privacy & storage") { detail = "privacy" }
                    SettingsDivider()
                    SettingsRow(Icons.Outlined.Info,"About Lattice") { detail = "about" }
                }
            }
            FloatingIcon(Icons.Outlined.Close,"Close settings",onDismiss,Modifier.align(Alignment.TopEnd).padding(top = 12.dp,end = 16.dp))
        }
        if(detail.isNotBlank()) AlertDialog(onDismissRequest = { detail = "" },title = { Text(when(detail) { "name" -> "Local profile"; "appearance" -> "Appearance"; "connections" -> "Saved connections"; "notifications" -> "Task updates"; "privacy" -> "Privacy & storage"; else -> "About Lattice" }) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when(detail) {
                    "name" -> {
                        Text("This optional name stays on this device. It is not an OpenWork or OpenCode account.")
                        OutlinedTextField(name,{ name = it.take(40) },singleLine = true,label = { Text("Display name") },placeholder = { Text("Local profile") })
                    }
                    "appearance" -> {
                        Text("Theme",fontWeight = FontWeight.Medium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("System","Light","Dark").forEach { FilterChip(s.theme == it,{ onTheme(it) },label = { Text(it) }) } }
                        Text("Message size",fontWeight = FontWeight.Medium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Default","Large").forEach { FilterChip(s.textSize == it,{ onSize(it) },label = { Text(it) }) } }
                    }
                    "connections" -> {
                        s.profiles.forEach { p ->
                            Column {
                                TextButton(onClick = { onProfile(p) }) { Text(p.name); if(p.id == s.profile?.id) Icon(Icons.Outlined.Check,null,Modifier.padding(start = 8.dp).size(18.dp)) }
                                // Never display bearer credentials or a one-use pairing link.
                                Text(p.url,style = MaterialTheme.typography.bodySmall,maxLines = 2,overflow = TextOverflow.Ellipsis)
                                Row {
                                    if(p.id == s.profile?.id) TextButton(onClick = onEdit) { Text("Edit connection") }
                                    TextButton(onClick = { confirmForget = p.id }) { Text("Forget connection") }
                                }
                            }
                        }
                        TextButton(onClick = onAdd) { Icon(Icons.Outlined.Add,null,Modifier.size(18.dp)); Text("Add connection",Modifier.padding(start = 8.dp)) }
                    }
                    "notifications" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Task notifications",modifier = Modifier.weight(1f))
                            Switch(s.taskNotifications,onNotifications,modifier = Modifier.semantics { contentDescription = "Task notifications" })
                        }
                        Text(if(s.watchingTasks) "Monitoring running tasks on this connection." else "Opt in to generic completion, error and approval alerts.")
                        Text("While supported by Android, a visible status monitor watches tasks on this connection for up to 1 hour. It fetches status, not message history. No prompts, file names or server addresses appear in notifications. Stop monitoring from the notification; server work continues. Switching connections stops the monitor. Reopen Lattice to resync after Android stops it.",style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onNotificationSettings) { Text("Android notification settings") }
                    }
                    "privacy" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Cache conversation history",modifier = Modifier.weight(1f))
                            Switch(s.cacheEnabled,onCache,modifier = Modifier.semantics { contentDescription = "Cache conversation history" })
                        }
                        Text("App-private storage for offline reading. Not end-to-end encrypted.")
                        TextButton(onClick = { confirmClear = true }) { Text("Clear local history & drafts") }
                         Text("No analytics or Lattice proxy service. Credentials use Android Keystore; TLS certificates are always verified.",style = MaterialTheme.typography.bodySmall)
                         HorizontalDivider()
                         Row(verticalAlignment = Alignment.CenterVertically) {
                             Text("Interaction timing diagnostics",modifier = Modifier.weight(1f))
                             Switch(s.diagnostics,onDiagnostics,modifier = Modifier.semantics { contentDescription = "Interaction timing diagnostics" })
                         }
                         Text("Off by default. Keeps at most 32 timing samples in memory and writes timing-only summaries to Android's local diagnostic log while enabled. No prompts, audio, credentials, server addresses or conversation/model identifiers are logged. Draw times mean Compose draw submission, not physical display. Turning this off clears the in-memory samples; existing Android log entries expire under Android's log retention.",style = MaterialTheme.typography.bodySmall)
                    }
                    else -> {
                        Text("Lattice ${BuildConfig.VERSION_NAME} · Native client for OpenCode")
                        Text("${s.connection?.engine?.name ?: "Not detected"} · ${s.connection?.version ?: "Offline"}\n${s.status}\n${s.discovery.models.size} models · ${s.discovery.agents.size} agents · ${s.discovery.workspaces.size} projects")
                        Text("Lattice is independent and is not affiliated with OpenAI or OpenCode. Features depend on your server contract.",style = MaterialTheme.typography.bodySmall)
                    }
                }
            } },confirmButton = { TextButton(onClick = { if(detail == "name") onName(name); detail = "" }) { Text(if(detail == "name") "Save" else "Done") } },
            dismissButton = if(detail == "name") { { TextButton(onClick = { detail = "" }) { Text("Cancel") } } } else null)
        if(confirmClear) AlertDialog(onDismissRequest = { confirmClear = false },title = { Text("Clear local data?") },text = { Text("Cached messages and saved drafts will be removed from this phone. Server conversations and saved connections will remain.") },confirmButton = { TextButton(onClick = { onClear(); confirmClear = false }) { Text("Clear local data") } },dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
        confirmForget?.let { id -> AlertDialog(onDismissRequest = { confirmForget = null },title = { Text("Forget this connection?") },text = { Text("Its saved credentials will be removed. Server data will not be deleted. Use Clear local history to remove cached conversations too.") },confirmButton = { TextButton(onClick = { onForget(id); confirmForget = null }) { Text("Forget") } },dismissButton = { TextButton(onClick = { confirmForget = null }) { Text("Cancel") } }) }
    }
}

@Composable private fun SettingsLabel(text: String) { Text(text,fontSize = 16.sp,fontWeight = FontWeight.Medium,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.fillMaxWidth().padding(start = 20.dp,top = 30.dp,bottom = 12.dp)) }
@Composable private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) { Surface(shape = RoundedCornerShape(LatticeDesign.surfaceRadius),color = MaterialTheme.colorScheme.surface,modifier = Modifier.fillMaxWidth()) { Column(content = content) } }
@Composable private fun SettingsDivider() { HorizontalDivider(Modifier.padding(start = 64.dp,end = 20.dp),color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f),thickness = .6.dp) }
@Composable private fun SettingsRow(icon: ImageVector,label: String,value: String = "",enabled: Boolean = true,onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled,onClick = onClick).heightIn(min = 58.dp).padding(horizontal = 22.dp,vertical = 15.dp),verticalAlignment = Alignment.CenterVertically) {
        Icon(icon,null,Modifier.size(23.dp))
        Text(label,fontSize = 17.sp,modifier = Modifier.weight(1f).padding(start = 18.dp,end = 8.dp))
        if(value.isNotBlank()) Text(value,fontSize = 14.sp,color = MaterialTheme.colorScheme.onSurfaceVariant,maxLines = 1,overflow = TextOverflow.Ellipsis,modifier = Modifier.widthIn(max = 100.dp))
        Icon(Icons.Outlined.ChevronRight,null,Modifier.padding(start = 7.dp).size(18.dp),tint = MaterialTheme.colorScheme.outline)
    }
}
