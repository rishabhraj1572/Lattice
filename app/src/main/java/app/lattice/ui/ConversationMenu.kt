package app.lattice.ui

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.lattice.ChatState
import app.lattice.data.ChatSession

@Composable fun SessionMenu(session: ChatSession,s: ChatState,onDismiss: () -> Unit,onRename: () -> Unit,
    onArchive: () -> Unit,onDelete: () -> Unit,onPin: () -> Unit,onFork: () -> Unit,onDiff: () -> Unit,onFind: () -> Unit,onFiles: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val inset = WindowInsets.statusBars.getTop(density)
    Box(Modifier.fillMaxSize()) {
        Popup(alignment = Alignment.TopEnd,offset = IntOffset(with(density) { (-16).dp.roundToPx() },inset + with(density) { 10.dp.roundToPx() }),onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = true)) {
            GlassSurface(Modifier.widthIn(max = 320.dp).width((LocalConfiguration.current.screenWidthDp * .67f).dp.coerceAtLeast(260.dp))
                .heightIn(max = (LocalConfiguration.current.screenHeightDp - 56).dp),shape = RoundedCornerShape(30.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    Text(session.title,style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,maxLines = 2,overflow = TextOverflow.Ellipsis,modifier = Modifier.padding(start = 24.dp,end = 24.dp,top = 3.dp,bottom = 9.dp))
                    if(session.id == s.current?.id && s.messages.isNotEmpty() && !s.loading) MenuAction(Icons.Outlined.IosShare,"Share",onClick = {
                        onDismiss()
                        val text = s.messages.filter { it.text.isNotBlank() }.joinToString("\n\n") { "${if(it.role == "user") "You" else "Lattice"}: ${it.text}" }
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text),"Share conversation"))
                    })
                    MenuAction(Icons.Outlined.PushPin,if(session.id in s.pinned) "Unpin" else "Pin",onPin)
                    MenuAction(Icons.Outlined.Edit,"Rename",onRename)
                    MenuAction(Icons.Outlined.AttachFile,"Uploaded files",onFiles)
                    MenuAction(Icons.Outlined.Search,"Find in chat",onFind)
                    MenuAction(Icons.Outlined.CallSplit,"Branch conversation",onFork)
                    if(s.connection?.supports("${s.connection.prefix}/session/{sessionID}/diff") == true) MenuAction(Icons.Outlined.Difference,"View file changes",onDiff)
                    MenuAction(Icons.Outlined.Archive,if(session.archived) "Restore conversation" else "Archive",onArchive)
                    MenuAction(Icons.Outlined.DeleteOutline,"Delete",onDelete,danger = true)
                }
            }
        }
    }
}

@Composable private fun MenuAction(icon: ImageVector,label: String,onClick: () -> Unit,danger: Boolean = false) {
    val color = if(danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 24.dp,vertical = 11.dp),verticalAlignment = Alignment.CenterVertically) {
        Icon(icon,null,Modifier.size(23.dp),tint = color)
        Text(label,fontSize = 17.sp,color = color,modifier = Modifier.padding(start = 16.dp))
    }
}
