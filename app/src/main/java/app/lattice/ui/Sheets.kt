@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package app.lattice.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.lattice.*
import app.lattice.data.*
import kotlinx.serialization.json.*

@Composable fun SheetTitle(title: String,subtitle: String? = null) { Column(Modifier.padding(horizontal = 24.dp,vertical = 10.dp)) { Text(title,style = MaterialTheme.typography.headlineSmall,fontWeight = FontWeight.SemiBold); subtitle?.let { Text(it,style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(top = 5.dp)) } } }

@Composable fun ModelSheet(s: ChatState,onDismiss: () -> Unit,onModel: (ModelChoice?) -> Unit,onAgent: (String) -> Unit,onVariant: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }; var tab by rememberSaveable { mutableIntStateOf(0) }
    ModalBottomSheet(onDismissRequest = onDismiss,modifier = Modifier.fillMaxHeight(.88f)) {
        SheetTitle("Make it your own","Available choices come directly from this server.")
        PrimaryTabRow(selectedTabIndex = tab) { listOf("Model","Agent","Variant").forEachIndexed { i,t -> Tab(selected = tab == i,onClick = { tab = i },text = { Text(t) }) } }
        when(tab) {
            0 -> {
                OutlinedTextField(query,{ query = it },placeholder = { Text("Search models or providers") },leadingIcon = { Icon(Icons.Outlined.Search,null) },singleLine = true,shape = CircleShape,modifier = Modifier.fillMaxWidth().padding(20.dp))
                LazyColumn(Modifier.weight(1f),contentPadding = PaddingValues(bottom = 30.dp)) {
                    item { ChoiceRow("Server default","Let the server choose",s.model == null) { onModel(null); onDismiss() } }
                    val filtered = s.discovery.models.filter { it.name.contains(query,true) || it.key.contains(query,true) }
                    items(filtered,key = { it.key }) { m -> ChoiceRow(m.name,"${m.providerId}${if(m.context > 0) " · ${m.context/1000}k context" else ""}",m.key == s.model?.key) { onModel(m); onDismiss() } }
                    if(filtered.isEmpty()) item { Text("No matching models. Configure providers on your OpenCode server, then refresh the connection.",style = MaterialTheme.typography.bodyMedium,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(24.dp)) }
                }
            }
            1 -> LazyColumn(contentPadding = PaddingValues(bottom = 30.dp)) {
                item { ChoiceRow("Server default","Use the session's default agent",s.agent.isBlank()) { onAgent(""); onDismiss() } }
                items(s.discovery.agents,key = { it.id }) { a -> ChoiceRow(a.name,a.description,s.agent == a.id) { onAgent(a.id); onDismiss() } }
            }
            2 -> LazyColumn(contentPadding = PaddingValues(bottom = 30.dp)) {
                item { ChoiceRow("Default","Use the model's standard settings",s.variant.isBlank()) { onVariant(""); onDismiss() } }
                items(s.model?.variants ?: emptyList()) { variant -> ChoiceRow(variant,"Server-defined model variant",variant == s.variant) { onVariant(variant); onDismiss() } }
                if(s.model?.variants.isNullOrEmpty()) item { Text("Select a model with server-defined variants to see additional options.",style = MaterialTheme.typography.bodyMedium,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(24.dp)) }
            }
        }
    }
}
@Composable private fun ChoiceRow(title: String,subtitle: String,selected: Boolean,onClick: () -> Unit) {
    Surface(onClick = onClick,color = if(selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = .45f) else Color.Transparent,modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 24.dp,vertical = 15.dp),verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title,style = MaterialTheme.typography.titleSmall); if(subtitle.isNotBlank()) Text(subtitle,style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(top = 4.dp)) }
            if(selected) Icon(Icons.Outlined.Check,null,Modifier.size(21.dp),tint = MaterialTheme.colorScheme.primary)
        }
    }
}
@Composable fun WorkspaceSheet(s: ChatState,onDismiss: () -> Unit,onWorkspace: (String) -> Unit) {
    var directory by remember { mutableStateOf(s.profile?.directory.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        SheetTitle("Your workspaces","Known projects on ${s.profile?.name}. Switching does not move or copy sessions.")
        if(s.profile?.openworkUrl.isNullOrBlank()) ChoiceRow("All known projects","Use the server's default location",s.profile?.directory.isNullOrBlank()) { onWorkspace("") }
        LazyColumn(Modifier.heightIn(max = 240.dp)) { items(s.discovery.workspaces,key = { it.id }) { w -> ChoiceRow(w.name,w.directory,if(w.apiUrl.isBlank()) w.directory == s.profile?.directory else w.id == s.profile?.workspaceId) { onWorkspace(if(w.apiUrl.isBlank()) w.directory else w.id) } } }
        OutlinedTextField(directory,{ directory = it },label = { Text("Or enter a server directory") },singleLine = true,shape = RoundedCornerShape(16.dp),modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp,vertical = 12.dp))
        error?.let { Text(it,color = MaterialTheme.colorScheme.error,modifier = Modifier.padding(horizontal = 24.dp)) }
        Button(onClick = { if(directory.isBlank() || directory.startsWith('/')) onWorkspace(directory.trim()) else error = "Use an absolute server directory." },modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 30.dp).height(50.dp)) { Text("Open workspace") }
    }
}
@Composable private fun SectionLabel(text: String) { Text(text,style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant,letterSpacing = 1.sp,modifier = Modifier.padding(start = 24.dp,top = 23.dp,bottom = 15.dp)) }

@Composable private fun MenuRow(icon: ImageVector,label: String,onClick: () -> Unit,danger: Boolean = false) { Surface(onClick = onClick,color = Color.Transparent,modifier = Modifier.fillMaxWidth()) { Row(Modifier.padding(horizontal = 26.dp,vertical = 16.dp),verticalAlignment = Alignment.CenterVertically) { Icon(icon,null,Modifier.size(21.dp),tint = if(danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface); Text(label,modifier = Modifier.padding(start = 17.dp),color = if(danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) } } }
@Composable fun ExploreSheet(s: ChatState,onDismiss: () -> Unit,onPrompt: (String) -> Unit,onCommand: (String,String) -> Unit) {
    var command by remember { mutableStateOf<String?>(null) }; var args by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss,modifier = Modifier.fillMaxHeight(.85f)) {
        SheetTitle("Explore your workspace","Real capabilities, from your connected server.")
        LazyColumn(contentPadding = PaddingValues(bottom = 30.dp)) {
            item { SectionLabel("COMMANDS") }
            if(s.discovery.commands.isEmpty()) item { Text("No commands are advertised by this server.",modifier = Modifier.padding(horizontal = 24.dp),style = MaterialTheme.typography.bodyMedium) }
            items(s.discovery.commands) { name -> MenuRow(Icons.Outlined.Terminal,"/$name",{ command = name; args = "" }) }
            item { SectionLabel("SKILLS") }
            if(s.discovery.skills.isEmpty()) item { Text("No skills are advertised by this server.",modifier = Modifier.padding(horizontal = 24.dp),style = MaterialTheme.typography.bodyMedium) }
            items(s.discovery.skills) { name -> MenuRow(Icons.Outlined.AutoAwesome,name,{ onPrompt("Use the $name skill to ") }) }
            item { SectionLabel("AGENTS") }
            items(s.discovery.agents,key = { it.id }) { a -> Column(Modifier.padding(horizontal = 24.dp,vertical = 10.dp)) { Text(a.name,style = MaterialTheme.typography.titleSmall); Text(a.description,style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
    }
    command?.let { c -> AlertDialog(onDismissRequest = { command = null },title = { Text("Run /$c") },text = { Column { Text("This runs the server command in this conversation. Review its arguments before continuing.",style = MaterialTheme.typography.bodySmall); OutlinedTextField(args,{ args = it },label = { Text("Arguments (optional)") },modifier = Modifier.padding(top = 14.dp)) } },confirmButton = { TextButton(onClick = { command = null; onCommand(c,args) }) { Text("Run command") } },dismissButton = { TextButton(onClick = { command = null }) { Text("Cancel") } }) }
}
@Composable fun DiffSheet(vm: ChatViewModel,onDismiss: () -> Unit) {
    var value by remember { mutableStateOf<String?>(null) }; var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { try { value = vm.diff() } catch(_: Exception) { error = "File changes could not be loaded. Refresh the connection and try again." } }
    ModalBottomSheet(onDismissRequest = onDismiss,modifier = Modifier.fillMaxHeight(.9f)) {
        SheetTitle("File changes","Server-provided changes for this conversation")
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 30.dp)) {
            when { error != null -> Text(error!!,color = MaterialTheme.colorScheme.error); value == null -> CircularProgressIndicator(); value == "[]" || value == "{\"data\":[]}" -> Text("No file changes in this conversation.")
                else -> {
                    val parsed = runCatching { wireJson.parseToJsonElement(value!!).unwrap() }.getOrNull()
                    if(parsed is JsonArray) parsed.forEach { raw -> val x = raw.o(); Text(x["file"].s(x["path"].s("File")),style = MaterialTheme.typography.titleMedium,modifier = Modifier.padding(top = 12.dp)); CodeBlock(x["diff"].s(x["patch"].s(x.toString())),"diff") }
                    else CodeBlock(value.orEmpty(),"Server diff")
                }
            }
        }
    }
}
