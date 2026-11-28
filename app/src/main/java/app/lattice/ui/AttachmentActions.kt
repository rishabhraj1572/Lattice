package app.lattice.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.lattice.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalAttachmentAccess = compositionLocalOf { AttachmentAccess() }

@Composable internal fun AttachmentFileRow(file: Attachment) {
    val context = LocalContext.current
    val access = LocalAttachmentAccess.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pair<Attachment,AttachmentAccess>?>(null) }
    var saving by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val target = pending; pending = null
        val destination = result.data?.data
        if(result.resultCode == Activity.RESULT_OK && destination != null && target != null) {
            saving = true
            scope.launch {
                try { AttachmentFiles.save(context,target.first,target.second,destination); status = "Saved ${target.first.name}" }
                catch(c: CancellationException) { throw c }
                catch(_: Exception) { status = "Download failed. Check the connection, server file access and available device storage. The selected destination may contain a partial file if saving failed; you can retry." }
                finally { saving = false }
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.InsertDriveFile,null,Modifier.size(24.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(file.name,style = MaterialTheme.typography.bodyMedium,maxLines = 2)
                Text(if(saving) "Saving…" else file.mime.ifBlank { "File" },style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(file.mime in setOf("application/pdf","application/vnd.ms-powerpoint","application/vnd.openxmlformats-officedocument.presentationml.presentation","text/markdown") || file.name.substringAfterLast('.').lowercase() in setOf("pdf","ppt","pptx","md"))
                IconButton(enabled = !saving && pending == null,onClick = { preview = true }) { Icon(Icons.Outlined.Visibility,"Preview ${file.name}") }
            IconButton(enabled = !saving && pending == null,onClick = {
                pending = file to access
                try { save.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(file.mime.ifBlank { "application/octet-stream" }).putExtra(Intent.EXTRA_TITLE,AttachmentFilePolicy.safeName(file.name))) }
                catch(_: Exception) { pending = null; status = "No file-saving app is available on this device." }
            }) { Icon(Icons.Outlined.Download,"Download ${file.name}") }
        }
        status?.let { message -> AlertDialog(onDismissRequest = { status = null },title = { Text("File download") },text = { Text(message) },confirmButton = { TextButton(onClick = { status = null }) { Text("OK") } }) }
        if(preview) DocumentPreview(file,access) { preview = false }
    }
}
