package app.lattice.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import app.lattice.data.*

/** Raw connection links and credentials deliberately never enter rememberSaveable. */
@Suppress("DEPRECATION")
@Composable fun ConnectionScreen(profile: ServerProfile?, error: String?, onSave: (ServerProfile) -> Unit, compact: Boolean = false) {
    var entry by rememberSaveable(profile?.id) { mutableStateOf(if(profile == null) "link" else "manual") }
    var name by rememberSaveable(profile?.id) { mutableStateOf(profile?.name ?: "My OpenWork") }
    var url by remember(profile?.id) { mutableStateOf(profile?.openworkUrl?.ifBlank { profile.url } ?: "") }
    var directory by rememberSaveable(profile?.id) { mutableStateOf(profile?.directory.orEmpty()) }
    var service by rememberSaveable(profile?.id) { mutableStateOf(profile?.service ?: "OpenCode") }
    var auth by rememberSaveable(profile?.id) { mutableStateOf(profile?.auth ?: "None") }
    var username by remember(profile?.id) { mutableStateOf(profile?.username ?: "opencode") }
    var secret by remember(profile?.id) { mutableStateOf(profile?.secret.orEmpty()) }
    var allowHttp by rememberSaveable(profile?.id) { mutableStateOf(profile?.allowLocalHttp ?: false) }
    var scanning by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current
    ProtectConnectionScreen(url.isNotBlank() || secret.isNotEmpty())
    fun submit(raw: String = url) {
        val candidate = (profile ?: ServerProfile()).copy(name = name.trim().ifBlank { "My OpenWork" },url = raw.trim(),
            directory = directory.trim(),auth = auth,username = username,secret = secret,allowLocalHttp = allowHttp,
            service = service,openworkUrl = if(service == "OpenWork") raw.trim().trimEnd('/') else "")
        try {
            ConnectionInput.validate(candidate)
            url = ""; secret = ""; localError = null
            onSave(candidate)
        } catch(e: IllegalArgumentException) { localError = e.message ?: "Enter a complete connection link or server address." }
    }
    fun accept(raw: String) {
        try {
            if (ConnectionInput.pairing(raw,allowHttp) != null) submit(raw)
            else {
                EndpointPolicy.validate(ServerProfile(url = raw,allowLocalHttp = allowHttp))
                entry = "manual"; url = raw.trim(); localError = null
            }
        } catch(e: IllegalArgumentException) { localError = e.message ?: "This is not a supported connection code." }
    }
    Column(Modifier.fillMaxSize().then(if(!compact) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
        .verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 26.dp,vertical = if(compact) 8.dp else 28.dp)) {
        if(!compact) {
            LatticeMark(size = 48.dp)
            Spacer(Modifier.height(28.dp))
            Text("Your work.\nA little closer.",style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(12.dp))
            Text("Connect Lattice to OpenWork or OpenCode. Your projects and conversations are already there.",style = MaterialTheme.typography.bodyLarge,color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else Text(if(profile == null) "Add a connection" else "Edit connection",style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(24.dp))
        if(entry == "link") {
            Button(onClick = {
                val text = clipboard.getText()?.text
                if(text.isNullOrBlank()) localError = "Copy a complete connection link first." else accept(text)
            },shape = CircleShape,modifier = Modifier.fillMaxWidth().height(54.dp)) {
                Icon(Icons.Outlined.ContentPaste,null); Spacer(Modifier.width(10.dp)); Text("Paste link")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { scanning = true },shape = CircleShape,modifier = Modifier.fillMaxWidth().height(54.dp)) {
                Icon(Icons.Outlined.QrCodeScanner,null); Spacer(Modifier.width(10.dp)); Text("Scan QR")
            }
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(url,{ text ->
                val pasted = text.length - url.length > 1
                url = text; localError = null
                if(pasted && runCatching { ConnectionInput.pairing(text,allowHttp) != null }.getOrDefault(false)) accept(text)
            },label = { Text("Connection link") },placeholder = { Text("Paste a complete link") },singleLine = true,
                visualTransformation = PasswordVisualTransformation(),keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password,autoCorrectEnabled = false,imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),shape = RoundedCornerShape(16.dp),modifier = Modifier.fillMaxWidth())
            Text("A complete link authenticates automatically. Links are single-use and expire quickly; generate a new one if needed.",style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(top = 9.dp))
            if(url.isNotBlank()) TextButton(onClick = { accept(url) },modifier = Modifier.align(Alignment.End)) { Text("Connect") }
            TextButton(onClick = { entry = "manual"; url = ""; localError = null },modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp)) { Text("Connect manually") }
        } else {
            Text("Server type",style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("OpenCode","OpenWork").forEach { option -> FilterChip(service == option,{ service = option; if(option == "OpenWork") auth = "Bearer" },label = { Text(if(option == "OpenWork") "OpenWork host" else "OpenCode / proxy") }) }
            }
            OutlinedTextField(url,{ url = it; localError = null },label = { Text("Server URL") },placeholder = { Text("https://code.example.com") },singleLine = true,
                visualTransformation = PasswordVisualTransformation(),keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password,autoCorrectEnabled = false),shape = RoundedCornerShape(16.dp),modifier = Modifier.fillMaxWidth())
            Text(if(service == "OpenWork") "Use the host address and its client bearer token. Workspaces are discovered after authentication." else "Use an OpenCode address or a compatible workspace proxy. A complete connection link also works here.",style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(top = 8.dp,bottom = 12.dp))
            OutlinedTextField(name,{ name = it },label = { Text("Connection name") },singleLine = true,shape = RoundedCornerShape(16.dp),modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            if(service != "OpenWork") {
                OutlinedTextField(directory,{ directory = it },label = { Text("Server directory (optional)") },placeholder = { Text("/home/you/project") },singleLine = true,shape = RoundedCornerShape(16.dp),modifier = Modifier.fillMaxWidth())
                Text("A directory on the server, not this phone. Leave blank for all known projects.",style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(top = 7.dp,bottom = 14.dp))
            }
            Text("Authentication",style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("None","Basic","Bearer").forEach { option -> FilterChip(auth == option,{ auth = option },label = { Text(option) }) } }
            if(auth == "Basic") { OutlinedTextField(username,{ username = it },label = { Text("Username") },singleLine = true,shape = RoundedCornerShape(16.dp),modifier = Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)) }
            if(auth != "None") OutlinedTextField(secret,{ secret = it },label = { Text(if(auth == "Basic") "Password" else "Access token") },singleLine = true,visualTransformation = PasswordVisualTransformation(),keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password,autoCorrectEnabled = false),shape = RoundedCornerShape(16.dp),modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(top = 12.dp),verticalAlignment = Alignment.CenterVertically) {
                Checkbox(allowHttp,{ allowHttp = it }); Text("Allow HTTP on a private IP\nLocal development only",style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { submit() },enabled = url.isNotBlank() && (auth == "None" || secret.isNotBlank() || runCatching { ConnectionInput.pairing(url,allowHttp) != null }.getOrDefault(false)),
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(54.dp),shape = CircleShape) { Text(if(profile == null) "Connect" else "Save and reconnect") }
            TextButton(onClick = { entry = "link"; url = ""; localError = null },modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Use a connection link instead") }
        }
        (localError ?: error)?.let { Text(it,color = MaterialTheme.colorScheme.error,style = MaterialTheme.typography.bodySmall,modifier = Modifier.padding(vertical = 12.dp).semantics { contentDescription = "Connection error" }) }
        Row(Modifier.padding(top = 16.dp,bottom = 20.dp),verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.Lock,null,Modifier.size(15.dp),tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Credentials stay encrypted with Android Keystore. QR images are processed on this device. No analytics.",style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,modifier = Modifier.padding(start = 8.dp))
        }
    }
    if(scanning) QrScanner(onDismiss = { scanning = false },onResult = { raw -> scanning = false; accept(raw) })
}

@Composable private fun ProtectConnectionScreen(enabled: Boolean) {
    val context = LocalContext.current
    DisposableEffect(enabled,context) {
        var current: Context? = context
        while(current is ContextWrapper && current !is Activity) current = current.baseContext
        val window = (current as? Activity)?.window
        val alreadySecure = (window?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_SECURE != 0
        if(enabled) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if(enabled && !alreadySecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}
