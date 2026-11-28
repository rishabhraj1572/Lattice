package app.lattice.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.lattice.data.Attachment
import app.lattice.data.AttachmentImage
import app.lattice.data.ServerProfile
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.CachePolicy
import coil.request.ImageRequest

internal val LocalAttachmentProfile = compositionLocalOf<ServerProfile?> { null }
internal val LocalPrivateImages = compositionLocalOf { false }

@Composable internal fun AttachmentPreview(file: Attachment,modifier: Modifier = Modifier,pixels: Int = 384,scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current; val profile = LocalAttachmentProfile.current; val private = LocalPrivateImages.current
    var retry by remember(file.uri) { mutableIntStateOf(0) }
    val request = remember(file.uri,profile,retry,pixels,private) {
        ImageRequest.Builder(context).data(AttachmentImage(file.uri,profile)).size(pixels)
            .diskCachePolicy(CachePolicy.DISABLED).memoryCachePolicy(if(private) CachePolicy.DISABLED else CachePolicy.ENABLED).build()
    }
    key(retry) {
        SubcomposeAsyncImage(request,file.name,modifier,contentScale = scale,
            loading = { Box(Modifier.fillMaxSize().semantics { contentDescription = "Loading image ${file.name}" },contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp),strokeWidth = 2.dp) } },
            error = { Column(Modifier.fillMaxSize().clickable { retry++ }.background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp)
                .semantics { contentDescription = "Image unavailable ${file.name}. Retry" },horizontalAlignment = Alignment.CenterHorizontally,verticalArrangement = Arrangement.Center) {
                Icon(Icons.Outlined.BrokenImage,null,Modifier.size(22.dp)); Text("Retry",style = MaterialTheme.typography.labelSmall)
            } },success = { SubcomposeAsyncImageContent(Modifier.semantics { contentDescription = "Loaded image ${file.name}" }) })
    }
}

/** Rows are emitted as individual items by the conversation's LazyColumn. No eager
 * 100-image column or nested unbounded grid; only visible rows decode thumbnails. */
@Composable internal fun SentGalleryRow(files: List<Attachment>,row: Int,columns: Int,user: Boolean = false,onView: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = if(row == 0) 0.dp else 8.dp),contentAlignment = if(user) Alignment.CenterEnd else Alignment.CenterStart) {
    val width = maxWidth.coerceAtMost(if(files.size == 1) 260.dp else 340.dp)
    val tileWidth = (width - 8.dp*(columns-1))/columns
    Row(Modifier.width(width),horizontalArrangement = Arrangement.spacedBy(8.dp,if(user) Alignment.End else Alignment.Start)) {
        val start = row * columns
        for(index in start until minOf(start+columns,files.size)) {
            val file = files[index]
            val tile = Modifier.width(tileWidth).aspectRatio(if(files.size == 1) 1.35f else 1f)
            Box(tile.testTag("Attachment tile ${file.name}").clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { onView(index) }) {
                if(file.mime.startsWith("image/")) AttachmentPreview(file,Modifier.fillMaxSize())
                else Column(Modifier.fillMaxSize().padding(12.dp),verticalArrangement = Arrangement.Center) { Icon(Icons.Outlined.AttachFile,null); Text(file.name,maxLines = 3,style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    }
}

@Composable internal fun AttachmentStrip(files: List<Attachment>,onRemove: ((Int) -> Unit)? = null) {
    var viewing by rememberSaveable { mutableIntStateOf(-1) }
    LazyRow(Modifier.fillMaxWidth().heightIn(max = 102.dp).padding(top = 6.dp),contentPadding = PaddingValues(horizontal = 8.dp),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(files,key = { i,f -> "$i:${f.uri.hashCode()}" }) { index,file ->
            if(file.mime.startsWith("image/")) Box(Modifier.size(86.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                AttachmentPreview(file,Modifier.fillMaxSize().clickable { viewing = index },pixels = 256)
                if(onRemove != null) IconButton(onClick = { onRemove(index) },modifier = Modifier.align(Alignment.TopEnd).size(32.dp).background(Color.Black.copy(alpha = .6f),RoundedCornerShape(16.dp))) {
                    Icon(Icons.Outlined.Close,"Remove ${file.name}",Modifier.size(18.dp),tint = Color.White)
                }
            } else InputChip(false,{ if(onRemove != null) onRemove(index) },label = { Text(file.name,maxLines = 1,modifier = Modifier.widthIn(max = 150.dp)) },trailingIcon = { if(onRemove != null) Icon(Icons.Outlined.Close,"Remove ${file.name}",Modifier.size(16.dp)) })
        }
    }
    if(viewing in files.indices) ImageViewer(files,viewing,{ viewing = -1 })
}

@Composable internal fun ImageViewer(files: List<Attachment>,initial: Int,onClose: () -> Unit) {
    val images = files.filter { it.mime.startsWith("image/") }
    val first = images.indexOf(files.getOrNull(initial)).coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = first,pageCount = { images.size })
    var zoomed by remember { mutableStateOf(false) }
    var download by remember { mutableStateOf(false) }
    Dialog(onClose,DialogProperties(usePlatformDefaultWidth = false,decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            HorizontalPager(pager,Modifier.fillMaxSize(),userScrollEnabled = !zoomed,key = { it }) { index ->
                var scale by rememberSaveable { mutableFloatStateOf(1f) }
                var x by rememberSaveable { mutableFloatStateOf(0f) }; var y by rememberSaveable { mutableFloatStateOf(0f) }
                var viewport by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
                SideEffect { if(index == pager.currentPage) zoomed = scale > 1.01f }
                val transform = rememberTransformableState { zoom,pan,_ ->
                    scale = (scale*zoom).coerceIn(1f,5f)
                    val maxX = viewport.width * (scale-1f) / 2f; val maxY = viewport.height * (scale-1f) / 2f
                    x = (x+pan.x).coerceIn(-maxX,maxX)
                    y = (y+pan.y).coerceIn(-maxY,maxY)
                }
                AttachmentPreview(images[index],pixels = 2560,scale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().testTag("Image page $index").onSizeChanged { viewport = it }
                        .semantics { stateDescription = "${(scale*100).toInt()}% zoom; pan ${x.toInt()}, ${y.toInt()}" }
                        .clip(RoundedCornerShape(0.dp)).transformable(transform,canPan = { scale > 1.01f })
                        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { scale = if(scale > 1f) 1f else 2.5f; x = 0f; y = 0f }) }
                        .graphicsLayer { scaleX = scale; scaleY = scale; translationX = x; translationY = y })
            }
            Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .65f)),verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close,"Close image viewer",tint = Color.White) }
                Text("${pager.currentPage+1} / ${images.size} · Pinch to zoom · Swipe to page",color = Color.White,style = MaterialTheme.typography.labelSmall,modifier = Modifier.weight(1f))
                IconButton(onClick = { download = true }) { Icon(Icons.Outlined.Download,"Save image",tint = Color.White) }
            }
            if(download && images.isNotEmpty()) AlertDialog(onDismissRequest = { download = false },title = { Text("Save image") },
                text = { AttachmentFileRow(images[pager.currentPage]) },confirmButton = { TextButton(onClick = { download = false }) { Text("Close") } })
        }
    }
}
