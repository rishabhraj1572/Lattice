package app.lattice.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import app.lattice.data.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.UUID
import kotlinx.coroutines.*

private data class PreparedDocument(val file: File,val pages: Int,val deck: PptxDeck?,val markdown: String?)

/** Bound both disk decoding and Compose parsing for untrusted model-generated text. */
internal object MarkdownPreviewContent {
    private const val MAX_BYTES = 256 * 1024
    private const val MAX_CHARACTERS = 100_000
    private const val MAX_LINES = 5_000

    fun read(file: File): String {
        require(file.length() <= MAX_BYTES) { "Markdown preview exceeds the size limit." }
        val bytes = file.readBytes()
        val decoded = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
        require(decoded.length <= MAX_CHARACTERS && decoded.count { it == '\n' } < MAX_LINES) {
            "Markdown preview exceeds the text limit."
        }
        require('\u0000' !in decoded) { "Markdown preview is not a text document." }
        return decoded
    }
}

/** PDF and simplified PPTX stay in-app. Legacy PPT uses a read-only external grant. */
@Composable internal fun DocumentPreview(file: Attachment,access: AttachmentAccess,onClose: () -> Unit) {
    val context = LocalContext.current
    var prepared by remember(file,access) { mutableStateOf<File?>(null) }
    var pages by remember(file,access) { mutableIntStateOf(0) }
    var deck by remember(file,access) { mutableStateOf<PptxDeck?>(null) }
    var markdown by remember(file,access) { mutableStateOf<String?>(null) }
    var error by remember(file,access) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var handedOff by remember(file,access) { mutableStateOf(false) }
    val pdf = file.mime == "application/pdf" || file.name.endsWith(".pdf",true)
    val pptx = !pdf && (file.name.endsWith(".pptx",true) || file.mime == "application/vnd.openxmlformats-officedocument.presentationml.presentation")
    val markdownFile = file.mime.equals("text/markdown",true) || file.name.endsWith(".md",true)
    val presentationMime = when(file.name.substringAfterLast('.').lowercase()) {
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        else -> file.mime
    }
    val root = remember(file,access) { File(context.cacheDir,"file-previews/${UUID.randomUUID()}") }
    fun cleanCopy() { root.listFiles()?.filter(File::isFile)?.forEach(File::delete); root.delete() }
    LaunchedEffect(file,access,retry) {
        error = null; prepared = null; pages = 0; deck = null; markdown = null
        var delivered = false
        try {
            val result = withContext(Dispatchers.IO) {
                root.mkdirs()
                val target = File(root,AttachmentFilePolicy.safeName(file.name))
                AttachmentFiles.copyTo(context,file,access,target)
                currentCoroutineContext().ensureActive()
                val count = if(pdf) ParcelFileDescriptor.open(target,ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor -> PdfRenderer(descriptor).use { it.pageCount } } else 0
                val job = currentCoroutineContext()
                PreparedDocument(target,count,if(pptx) PptxPreview.read(target) { job.ensureActive() } else null,
                    if(markdownFile) MarkdownPreviewContent.read(target) else null)
            }
            prepared = result.file; pages = result.pages; deck = result.deck; markdown = result.markdown; delivered = true
        } catch(c: CancellationException) { throw c }
        catch(_: Exception) { error = "Preview unavailable. The file may be missing, unsupported, blocked by the server, or there may be insufficient device storage. Close this preview to download it, or ask for a server download link." }
        finally { if(!delivered) withContext(NonCancellable + Dispatchers.IO) { cleanCopy() } }
    }
    DisposableEffect(root) { onDispose {
        // A selected external viewer may still be reading. Those one-file grants
        // expire with Android; its cached copy is pruned on the next app start.
        if(!handedOff) cleanCopy()
    } }
    Dialog(onClose,DialogProperties(usePlatformDefaultWidth = false,decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close,"Close document preview") }
                Text(file.name,style = MaterialTheme.typography.titleMedium,modifier = Modifier.weight(1f),maxLines = 2)
            }
            when {
                error != null -> Column(Modifier.padding(24.dp)) { Text(error!!); TextButton(onClick = { retry++ }) { Text("Retry preview") } }
                prepared == null -> LoadingSkeleton()
                pdf -> LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding = PaddingValues(12.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items((0 until pages).toList(),key = { it }) { index -> PdfPage(prepared!!,index,pages) }
                }
                markdownFile -> Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp,vertical = 12.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Markdown preview",style = MaterialTheme.typography.labelLarge,color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RichText(markdown.orEmpty(),Modifier.fillMaxWidth())
                }
                pptx -> LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding = PaddingValues(16.dp),verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item { Text("Simplified slide preview · text and embedded images. Layout, charts, animations and linked media may differ or be omitted.",style = MaterialTheme.typography.bodySmall) }
                    // Each paragraph/image is a lazy item; a single image-heavy
                    // slide must not decode every bitmap just to show its title.
                    deck!!.slides.forEachIndexed { index,slide ->
                        item(key = "slide-$index") {
                            Text("Slide ${index+1} of ${deck!!.slides.size}",style = MaterialTheme.typography.labelLarge,color = MaterialTheme.colorScheme.primary)
                        }
                        itemsIndexed(slide.paragraphs,key = { paragraph,_ -> "slide-$index-text-$paragraph" }) { paragraph,text ->
                            Text(text,style = if(paragraph == 0) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge)
                        }
                        itemsIndexed(slide.images,key = { image,_ -> "slide-$index-image-$image" }) { image,path -> PptxImage(prepared!!,path,index,image) }
                        if(slide.paragraphs.isEmpty() && slide.images.isEmpty()) item(key = "slide-$index-empty") {
                            Text("No supported text or embedded images on this slide.")
                        }
                        item(key = "slide-$index-end") { HorizontalDivider() }
                    }
                }
                else -> Column(Modifier.padding(24.dp),verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Presentation preview",style = MaterialTheme.typography.titleLarge)
                    Text("Legacy .ppt files need an installed presentation viewer. For an in-app preview, use .pptx. An external viewer receives a read-only copy, not your server credentials.")
                    Button(onClick = {
                        try {
                            val uri = FileProvider.getUriForFile(context,"${context.packageName}.files",prepared!!)
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(uri,presentationMime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),"Preview presentation"))
                            handedOff = true
                        } catch(_: Exception) { error = "No presentation viewer is available. Download the file and open it in a compatible app." }
                    }) { Text("Open in viewer") }
                }
            }
        }
    }
}

@Composable private fun PptxImage(file: File,path: String,slide: Int,index: Int) {
    var bitmap by remember(file,path) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(file,path) { mutableStateOf(false) }
    LaunchedEffect(file,path) {
        try {
            bitmap = withContext(Dispatchers.IO) { val job = currentCoroutineContext(); PptxPreview.image(file,path) { job.ensureActive() } }
        } catch(c: CancellationException) { throw c } catch(_: Exception) { failed = true }
    }
    val image = bitmap
    when {
        image != null -> Image(image.asImageBitmap(),"Slide ${slide+1} image ${index+1}",Modifier.fillMaxWidth().aspectRatio(image.width.toFloat()/image.height))
        failed -> Text("This embedded image format could not be previewed.",style = MaterialTheme.typography.bodySmall)
        else -> LoadingSkeleton()
    }
}

@Composable private fun PdfPage(file: File,index: Int,total: Int) {
    var bitmap by remember(file,index) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(file,index) { mutableStateOf(false) }
    LaunchedEffect(file,index) {
        try {
            val rendered = withContext(Dispatchers.IO) {
                ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor -> PdfRenderer(descriptor).use { renderer ->
                    renderer.openPage(index).use { page ->
                        val scale = minOf(1200f/page.width,2000f/page.height)
                        Bitmap.createBitmap((page.width*scale).toInt().coerceAtLeast(1),(page.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(Color.WHITE); page.render(it,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                } }
            }
            bitmap = rendered
        } catch(c: CancellationException) { throw c } catch(_: Exception) { failed = true }
    }
    Column(Modifier.fillMaxWidth()) {
        Text("Page ${index+1} of $total",style = MaterialTheme.typography.labelSmall,modifier = Modifier.padding(bottom = 6.dp))
        val image = bitmap
        when { image != null -> Image(image.asImageBitmap(),"PDF page ${index+1} of $total",Modifier.fillMaxWidth().aspectRatio(image.width.toFloat()/image.height))
            failed -> Text("This page could not be rendered.")
            else -> LoadingSkeleton() }
    }
}
