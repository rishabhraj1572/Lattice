package app.lattice

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import app.lattice.ui.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.mockwebserver.*
import okio.Buffer
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Real production file/preview composables; synthetic server and intercepted
 * picker/viewer results only. No saved profile, real backend or external viewer. */
@RunWith(AndroidJUnit4::class)
class Phase7FilesTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var server: MockWebServer
    private lateinit var root: File
    private var visible by mutableStateOf(true)
    private val monitors = mutableListOf<Instrumentation.ActivityMonitor>()
    private lateinit var existingPreviews: Set<String>
    private val previews get() = File(context.cacheDir,"file-previews").listFiles().orEmpty().filter { it.path !in existingPreviews }
    private lateinit var access: AttachmentAccess
    private fun pdf() = ByteArrayOutputStream().use { bytes ->
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(300,400,1).create())
            page.canvas.drawColor(Color.WHITE)
            page.canvas.drawText("Synthetic Phase 7 PDF",20f,50f,Paint().apply { color = Color.BLACK; textSize = 18f })
            document.finishPage(page); document.writeTo(bytes)
        } finally { document.close() }; bytes.toByteArray()
    }
    private fun file(name: String = "Report.pdf") = Attachment(name,when(name.substringAfterLast('.').lowercase()) { "pdf" -> "application/pdf"; "ppt" -> "application/vnd.ms-powerpoint"; "md" -> "text/markdown"; else -> "application/vnd.openxmlformats-officedocument.presentationml.presentation" },"reports/$name",serverFile = true)
    private fun pptx(extraSlide: String = "",external: Boolean = false): ByteArray {
        val office = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg = "http://schemas.openxmlformats.org/package/2006/relationships"
        val p = "http://schemas.openxmlformats.org/presentationml/2006/main"
        val a = "http://schemas.openxmlformats.org/drawingml/2006/main"
        val png = ByteArrayOutputStream().use { output ->
            val image = Bitmap.createBitmap(16,10,Bitmap.Config.ARGB_8888)
            image.eraseColor(Color.BLUE); image.compress(Bitmap.CompressFormat.PNG,100,output); image.recycle(); output.toByteArray()
        }
        val entries = linkedMapOf(
            "ppt/presentation.xml" to """<p:presentation xmlns:p="$p" xmlns:r="$office"><p:sldIdLst><p:sldId id="2" r:id="second"/><p:sldId id="1" r:id="first"/></p:sldIdLst></p:presentation>""".toByteArray(),
            "ppt/_rels/presentation.xml.rels" to """<Relationships xmlns="$pkg"><Relationship Id="first" Type="$office/slide" Target="slides/slide1.xml"/><Relationship Id="second" Type="$office/slide" Target="slides/slide2.xml"/></Relationships>""".toByteArray(),
            "ppt/slides/slide1.xml" to """<p:sld xmlns:p="$p" xmlns:a="$a"><a:p><a:r><a:t>Second displayed slide</a:t></a:r></a:p></p:sld>""".toByteArray(),
            "ppt/slides/slide2.xml" to """<p:sld xmlns:p="$p" xmlns:a="$a" xmlns:r="$office"><a:p><a:r><a:t>In-app slide title</a:t></a:r></a:p><a:p><a:r><a:t>Text &amp; embedded images</a:t></a:r><a:br/><a:r><a:t>Without an office viewer</a:t></a:r></a:p><a:blip r:embed="image"/>$extraSlide</p:sld>""".toByteArray(),
            "ppt/slides/_rels/slide2.xml.rels" to """<Relationships xmlns="$pkg"><Relationship Id="image" Type="$office/image" Target="${if(external) server.url("/must-not-fetch") else "../media/image.png"}" ${if(external) "TargetMode=\"External\"" else ""}/></Relationships>""".toByteArray(),
            "ppt/media/image.png" to png)
        return ByteArrayOutputStream().use { bytes ->
            ZipOutputStream(bytes).use { zip -> entries.forEach { (path,data) -> zip.putNextEntry(ZipEntry(path)); zip.write(data); zip.closeEntry() } }
            bytes.toByteArray()
        }
    }
    private fun serve(bytes: ByteArray) = server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
    private fun row(file: Attachment) = ui.setContent { LatticeTheme("Light","Default") { CompositionLocalProvider(LocalAttachmentAccess provides access) { AttachmentFileRow(file) } } }
    private fun preview(file: Attachment) = ui.setContent { LatticeTheme("Light","Default") { if(visible) DocumentPreview(file,access) { visible = false } } }
    private fun waitUntil(check: () -> Boolean) {
        try { ui.waitUntil(8_000,check) }
        catch(e: Throwable) {
            println("Synthetic file test timeout: requests=${server.requestCount}, privateCopies=${previews.size}")
            previews.forEach { dir -> dir.listFiles().orEmpty().forEach { println("Synthetic preview copy: ${it.name}, bytes=${it.length()}") } }
            Thread.getAllStackTraces().forEach { (thread,stack) ->
                if(thread.name.contains("OkHttp") || thread.name.contains("MockWebServer") || thread.name.contains("DefaultDispatcher"))
                    println("Synthetic preview worker ${thread.name} (${thread.state}):\n${stack.joinToString("\n")}")
            }
            ui.onAllNodes(isRoot()).fetchSemanticsNodes().forEachIndexed { index,_ -> ui.onAllNodes(isRoot())[index].printToLog("Phase8FilesTimeout") }
            throw e
        }
    }
    private fun intercept(action: String,result: Instrumentation.ActivityResult,onIntent: (Intent) -> Unit = {}) {
        val monitor = object: Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? = if(intent.action == action) { onIntent(intent); result } else null
        }
        monitors += monitor; instrumentation.addMonitor(monitor)
    }
    @Before fun setup() {
        assertEquals("app.lattice.debug",context.packageName)
        existingPreviews = File(context.cacheDir,"file-previews").listFiles().orEmpty().map { it.path }.toSet()
        root = File(context.cacheDir,"phase7-fixture-${UUID.randomUUID()}").apply { mkdirs() }
        server = MockWebServer().apply { start() }
        access = AttachmentAccess(ServerProfile(url = server.url("/").toString(),directory = "/synthetic",allowLocalHttp = true),Connection(Engine.V2,"synthetic",setOf("/api/fs/read/*")))
    }
    @After fun cleanup() {
        ui.runOnIdle { visible = false }
        monitors.forEach(instrumentation::removeMonitor)
        server.shutdown()
        // Only test-created roots and preview copies absent from our baseline.
        previews.forEach { it.listFiles().orEmpty().forEach(File::delete); it.delete() }
        root.walkBottomUp().forEach { it.delete() }
    }
    @Test fun pdfPreviewRendersAndClosingRemovesItsPrivateCopy() {
        serve(pdf()); preview(file())
        waitUntil { ui.onAllNodesWithContentDescription("PDF page 1 of 1").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("PDF page 1 of 1").assertIsDisplayed()
        assertEquals(1,previews.size)
        ui.onNodeWithContentDescription("Close document preview").performClick()
        waitUntil { previews.isEmpty() }
        val request = server.takeRequest(2,TimeUnit.SECONDS)!!
        assertEquals("/api/fs/read/reports/Report.pdf",request.requestUrl!!.encodedPath)
        assertEquals("/synthetic",request.requestUrl!!.queryParameter("location[directory]"))
    }
    @Test fun invalidPdfFailsCleanlyAndExplicitRetryCanRecover() {
        serve("not a PDF".toByteArray()); serve(pdf()); preview(file())
        waitUntil { ui.onAllNodesWithText("Retry preview").fetchSemanticsNodes().isNotEmpty() }
        waitUntil { previews.isEmpty() }
        ui.onNodeWithText("Retry preview").performClick()
        waitUntil { ui.onAllNodesWithContentDescription("PDF page 1 of 1").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2,server.requestCount)
        ui.onNodeWithContentDescription("Close document preview").performClick()
        waitUntil { previews.isEmpty() }
    }
    @Test fun closingSlowPreviewCancelsReadAndCleansPartialCache() {
        server.enqueue(MockResponse().setBody(Buffer().write(pdf())).throttleBody(1,200,TimeUnit.MILLISECONDS))
        preview(file()); waitUntil { server.requestCount == 1 }
        ui.onNodeWithContentDescription("Close document preview").performClick()
        waitUntil { previews.isEmpty() }
        assertEquals(1,server.requestCount)
    }
    @Test fun downloadPickerResultWritesExactBytesAndReportsSuccess() {
        val bytes = pdf(); serve(bytes)
        val destination = File(root,"download.pdf")
        var picker: Intent? = null
        intercept(Intent.ACTION_CREATE_DOCUMENT,Instrumentation.ActivityResult(Activity.RESULT_OK,Intent().setData(Uri.fromFile(destination)))) { picker = it }
        row(file()); ui.onNodeWithContentDescription("Download Report.pdf").performClick()
        waitUntil { ui.onAllNodesWithText("Saved Report.pdf").fetchSemanticsNodes().isNotEmpty() }
        assertArrayEquals(bytes,destination.readBytes())
        assertEquals("application/pdf",picker!!.type)
        assertEquals("Report.pdf",picker!!.getStringExtra(Intent.EXTRA_TITLE))
        assertTrue(picker!!.hasCategory(Intent.CATEGORY_OPENABLE))
    }
    @Test fun cancelledPickerDoesNotFetchOrCreateDestinationAndCanBeReopened() {
        intercept(Intent.ACTION_CREATE_DOCUMENT,Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null))
        row(file())
        repeat(2) { ui.onNodeWithContentDescription("Download Report.pdf").performClick(); ui.waitForIdle() }
        assertEquals(0,server.requestCount); assertTrue(root.listFiles().isNullOrEmpty())
        ui.onNodeWithContentDescription("Download Report.pdf").assertIsEnabled()
    }
    @Test fun imageViewerOffersExactByteDownloadForUploadedImage() {
        val bytes = ByteArrayOutputStream().use { output ->
            val bitmap = Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.BLUE); bitmap.compress(Bitmap.CompressFormat.PNG,100,output); bitmap.recycle()
            output.toByteArray()
        }
        val image = Attachment("Uploaded.png","image/png","data:image/png;base64,${Base64.encodeToString(bytes,Base64.NO_WRAP)}")
        val destination = File(root,"uploaded.png")
        intercept(Intent.ACTION_CREATE_DOCUMENT,Instrumentation.ActivityResult(Activity.RESULT_OK,Intent().setData(Uri.fromFile(destination))))
        ui.setContent { LatticeTheme("Light","Default") { ImageViewer(listOf(image),0) {} } }
        ui.onNodeWithContentDescription("Save image").performClick()
        ui.onNodeWithContentDescription("Download Uploaded.png").performClick()
        waitUntil { ui.onAllNodesWithText("Saved Uploaded.png").fetchSemanticsNodes().isNotEmpty() }
        assertArrayEquals(bytes,destination.readBytes()); assertEquals(0,server.requestCount)
    }
    @Test fun generatedAndUploadedCardsOpenProductionFileActions() {
        val messages = listOf(ChatMessage("uploaded","user",emptyList(),files = listOf(file())),
            ChatMessage("generated","assistant",listOf(ContentBlock("text","[Slides](reports/Slides.pptx)"))))
        ui.setContent { LatticeTheme("Light","Default") { Conversation(ChatState(messages = messages),16.dp,16.dp,"",{},{},{},{}) } }
        ui.onNodeWithTag("Attachment tile Slides.pptx").performClick()
        ui.onNodeWithContentDescription("Preview Slides.pptx").assertIsDisplayed()
        ui.onNodeWithContentDescription("Download Slides.pptx").assertIsDisplayed()
        ui.onNodeWithText("Close").performClick()
        ui.onNodeWithTag("Attachment tile Report.pdf").performClick()
        ui.onNodeWithContentDescription("Download Report.pdf").assertIsDisplayed()
        assertEquals(0,server.requestCount)
    }
    @Test fun generatedMarkdownFileOpensBoundedInAppPreviewAsPlainMarkdown() {
        serve("# Preview heading\n\n**formatted guide**\n\n<script>alert(1)</script>".toByteArray())
        val message = ChatMessage("generated-md","assistant",listOf(ContentBlock("text","[Guide](docs/Guide.md)")))
        ui.setContent { LatticeTheme("Light","Default") { CompositionLocalProvider(LocalAttachmentAccess provides access) {
            Conversation(ChatState(messages = listOf(message)),16.dp,16.dp,"",{},{},{},{})
        } } }
        ui.onNodeWithTag("Attachment tile Guide.md").performClick()
        ui.onNodeWithContentDescription("Preview Guide.md").assertIsDisplayed().performClick()
        waitUntil { ui.onAllNodesWithText("Preview heading").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("formatted guide").assertIsDisplayed()
        ui.onNodeWithText("<script>alert(1)</script>").assertIsDisplayed()
        ui.waitForIdle()
        // Platform Dialog window animations are outside the Compose test clock.
        // Let the screenshot settle; feature assertions do not depend on this delay.
        android.os.SystemClock.sleep(750)
        val screenshot = File(context.cacheDir,"phase9-evidence/markdown-preview.png").apply { parentFile!!.mkdirs() }
        screenshot.outputStream().use { instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it) }
        ui.onNodeWithContentDescription("Close document preview").performClick()
        waitUntil { previews.isEmpty() }
        val request = server.takeRequest(2,TimeUnit.SECONDS)!!
        assertEquals("/api/fs/read/docs/Guide.md",request.requestUrl!!.encodedPath)
        assertEquals("/synthetic",request.requestUrl!!.queryParameter("location[directory]"))
        assertEquals(1,server.requestCount)
    }
    @Test fun markdownPreviewRejectsInvalidUtf8AndOversizedDocuments() {
        val invalid = File(root,"invalid.md").apply { writeBytes(byteArrayOf(0xc3.toByte(),0x28)) }
        val oversized = File(root,"oversized.md").apply { writeBytes(ByteArray(256*1024+1)) }
        for(source in listOf(invalid,oversized)) {
            try { MarkdownPreviewContent.read(source); fail("Unsafe Markdown document accepted") }
            catch(_: IllegalArgumentException) { }
            catch(_: java.nio.charset.CharacterCodingException) { }
        }
    }
    @Test fun truncatedAndRedirectResponsesNeverOpenDestinationOrFollowRedirect() = runBlocking {
        val destination = File(root,"blocked.pdf")
        server.enqueue(MockResponse().setBody("x").setHeader("Content-Length",32).setSocketPolicy(SocketPolicy.DISCONNECT_AT_END))
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location",server.url("/should-not-be-read")))
        repeat(2) {
            try { AttachmentFiles.save(context,file(),access,Uri.fromFile(destination)); fail("Unsafe response accepted") }
            catch(_: java.io.IOException) { }
            assertFalse(destination.exists())
        }
        assertEquals(2,server.requestCount)
    }
    @Test fun downloadsAboveTwentyMiBAreExactForKnownAndChunkedLengths() = runBlocking {
        val bytes = ByteArray(21*1024*1024+7) { (it%251).toByte() }
        for(chunked in listOf(false,true)) {
            val response = MockResponse()
            if(chunked) response.setChunkedBody(Buffer().write(bytes),32*1024) else response.setBody(Buffer().write(bytes))
            server.enqueue(response)
            val destination = File(root,"large-$chunked.pdf")
            AttachmentFiles.save(context,file(),access,Uri.fromFile(destination))
            assertEquals(bytes.size.toLong(),destination.length())
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            assertArrayEquals(digest.digest(bytes),destination.inputStream().use { input ->
                val chunk = ByteArray(32*1024)
                while(true) { val n = input.read(chunk); if(n < 0) break; digest.update(chunk,0,n) }
                digest.digest()
            })
        }
    }
    @Test fun inlineAndPreparedDocumentsStreamWithoutTheDownloadCap(): Unit = runBlocking {
        val isolated = object: ContextWrapper(context) {
            override fun getFilesDir() = root
            override fun getCacheDir() = root
        }
        val original = File(root,"attachment-drafts/synthetic-large.pdf").apply { parentFile!!.mkdirs() }
        val chunk = ByteArray(32*1024) { (it%251).toByte() }
        original.outputStream().use { output -> repeat(21*32) { output.write(chunk) } }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        fun checksum(file: File): ByteArray = file.inputStream().use { input ->
            digest.reset()
            while(true) { val n = input.read(chunk); if(n < 0) break; digest.update(chunk,0,n) }
            digest.digest()
        }
        val expected = checksum(original)
        val prepared = file().copy(uri = original.toURI().toString(),serverFile = false)
        val destination = File(root,"prepared-large.pdf")
        AttachmentFiles.save(isolated,prepared,access,Uri.fromFile(destination))
        assertEquals(original.length(),destination.length()); assertArrayEquals(expected,checksum(destination))
        // The inline string is already supplied by the server/history. Decoding
        // it must not build another full-size byte buffer or impose the upload cap.
        val inline = prepared.copy(uri = "data:application/pdf;base64,${Base64.encodeToString(original.readBytes(),Base64.NO_WRAP)}")
        AttachmentFiles.save(isolated,inline,access,Uri.fromFile(destination))
        assertEquals(original.length(),destination.length()); assertArrayEquals(expected,checksum(destination))
        assertEquals(0,server.requestCount)
        assertTrue(root.listFiles().orEmpty().none { it.name.startsWith("document-download-") })
        assertTrue("Saving must preserve the prepared source",original.isFile)
    }
    @Test fun screenshotSandboxLinkOpensActionsAndDownloadsFromExactUploadLocation() {
        val bytes = pdf(); serve(bytes)
        val destination = File(root,"Profile.pdf")
        intercept(Intent.ACTION_CREATE_DOCUMENT,Instrumentation.ActivityResult(Activity.RESULT_OK,Intent().setData(Uri.fromFile(destination))))
        val upload = "/tmp/opencode/uploads/b28cfeb9-a5d7-4d51-9374-a96c840eb830"
        ui.setContent { LatticeTheme("Light","Default") { CompositionLocalProvider(LocalAttachmentAccess provides access) {
            RichText("[Download Profile.pdf](sandbox:$upload/Profile.pdf)")
        } } }
        ui.onNodeWithText("Download Profile.pdf").performTouchInput { click(center) }
        ui.onNodeWithContentDescription("Download Download Profile.pdf").performClick()
        waitUntil { ui.onAllNodesWithText("Saved Download Profile.pdf").fetchSemanticsNodes().isNotEmpty() }
        assertArrayEquals(bytes,destination.readBytes())
        val request = server.takeRequest(2,TimeUnit.SECONDS)!!
        assertEquals("/api/fs/read/Profile.pdf",request.requestUrl!!.encodedPath)
        assertEquals(upload,request.requestUrl!!.queryParameter("location[directory]"))
    }
    @Test fun pdfLargerThanTwentyMiBStillPreviews() {
        val body = Buffer().write(pdf()).write(ByteArray(21*1024*1024) { ' '.code.toByte() })
        server.enqueue(MockResponse().setBody(body)); preview(file())
        waitUntil { ui.onAllNodesWithContentDescription("PDF page 1 of 1").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("PDF page 1 of 1").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close document preview").performClick()
        waitUntil { previews.isEmpty() }
    }
    @Test fun failedDownloadLeavesExistingDestinationUnchangedAndReportsFailure() {
        server.enqueue(MockResponse().setResponseCode(404))
        val destination = File(root,"existing.pdf").apply { writeText("synthetic-existing") }
        intercept(Intent.ACTION_CREATE_DOCUMENT,Instrumentation.ActivityResult(Activity.RESULT_OK,Intent().setData(Uri.fromFile(destination))))
        row(file()); ui.onNodeWithContentDescription("Download Report.pdf").performClick()
        waitUntil { ui.onAllNodesWithText("Download failed.",substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("synthetic-existing",destination.readText())
        assertEquals(1,server.requestCount)
    }
    @Test fun cancellingDownloadReadNeverOpensTheDestination() = runBlocking {
        server.enqueue(MockResponse().setBody(Buffer().write(pdf())).throttleBody(1,200,TimeUnit.MILLISECONDS))
        val destination = File(root,"cancelled.pdf")
        val isolated = object: ContextWrapper(context) { override fun getCacheDir() = root }
        val job = launch(Dispatchers.IO) { AttachmentFiles.save(isolated,file(),access,Uri.fromFile(destination)) }
        val until = SystemClock.uptimeMillis()+5_000
        while(server.requestCount == 0 && SystemClock.uptimeMillis() < until) delay(20)
        assertEquals(1,server.requestCount)
        withTimeout(3_000) { job.cancelAndJoin() }
        assertFalse(destination.exists())
        assertTrue("Cancelled staging copy must be removed",root.listFiles().isNullOrEmpty())
    }
    @Test fun legacyPresentationChooserReceivesOnlyReadOnlyContentUriWithoutCredentials() {
        serve("synthetic presentation bytes".toByteArray())
        var chooser: Intent? = null
        intercept(Intent.ACTION_CHOOSER,Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null)) { chooser = it }
        preview(file("Slides.ppt").copy(mime = ""))
        waitUntil { ui.onAllNodesWithText("Open in viewer").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Open in viewer").performClick(); ui.waitForIdle()
        @Suppress("DEPRECATION") val view = chooser!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_VIEW,view.action); assertEquals("content",view.data!!.scheme)
        assertEquals("application/vnd.ms-powerpoint",view.type)
        assertEquals("${context.packageName}.files",view.data!!.authority)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION,view.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION))
        assertTrue(view.extras == null || view.extras!!.isEmpty)
        assertEquals("synthetic presentation bytes",context.contentResolver.openInputStream(view.data!!)!!.bufferedReader().use { it.readText() })
        try { context.contentResolver.openOutputStream(view.data!!)?.close(); fail("Preview provider allowed a write") }
        catch(_: java.io.FileNotFoundException) { }
        try { context.contentResolver.delete(view.data!!,null,null); fail("Preview provider allowed deletion") }
        catch(_: SecurityException) { }
        assertEquals("synthetic presentation bytes",context.contentResolver.openInputStream(view.data!!)!!.bufferedReader().use { it.readText() })
        ui.onNodeWithContentDescription("Close document preview").performClick()
        assertEquals("Keep the selected viewer's copy until next startup cleanup",1,previews.size)
    }
    @Test fun pptxPreviewShowsOrderedSlidesAndEmbeddedImageWithoutExternalViewer() {
        serve(pptx()); preview(file("Slides.pptx"))
        waitUntil { ui.onAllNodesWithContentDescription("Slide 1 image 1").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("In-app slide title").assertIsDisplayed()
        ui.onNodeWithText("Text & embedded images\nWithout an office viewer").assertIsDisplayed()
        ui.onNodeWithContentDescription("Slide 1 image 1").assertIsDisplayed()
        ui.onNodeWithText("Open in viewer").assertDoesNotExist()
        val screenshot = File(context.cacheDir,"phase8-evidence/pptx.png").apply { parentFile!!.mkdirs() }
        screenshot.outputStream().use { ui.onNode(isDialog()).captureToImage().let { image -> image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it) } }
        assertEquals(1,server.requestCount)
        ui.onNodeWithContentDescription("Close document preview").performClick()
        waitUntil { previews.isEmpty() }
    }
    @Test fun invalidPptxRetryRecoversAndClosesWithoutLeavingPrivateCopies() {
        serve("not OOXML".toByteArray()); serve(pptx()); preview(file("Retry.pptx"))
        waitUntil { ui.onAllNodesWithText("Retry preview").fetchSemanticsNodes().isNotEmpty() }
        waitUntil { previews.isEmpty() }
        ui.onNodeWithText("Retry preview").performClick()
        waitUntil { ui.onAllNodesWithText("In-app slide title").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2,server.requestCount)
        ui.onNodeWithContentDescription("Close document preview").performClick(); waitUntil { previews.isEmpty() }
    }
    @Test fun pptxParserUsesDeclaredOrderIgnoresExternalMediaAndBoundsHostileXml() {
        val source = File(root,"sample.pptx").apply { writeBytes(pptx(external = true)) }
        val deck = PptxPreview.read(source)
        assertEquals(2,deck.slides.size)
        assertEquals("In-app slide title",deck.slides.first().paragraphs.first())
        assertEquals("Second displayed slide",deck.slides.last().paragraphs.single())
        assertTrue(deck.slides.first().images.isEmpty()); assertEquals(0,server.requestCount)
        assertNull(PptxPreview.resolve("ppt/slides/slide.xml","../../../outside"))
        assertNull(PptxPreview.resolve("ppt/slides/slide.xml","https://example.test/image.png"))
        assertNull(PptxPreview.resolve("ppt/slides/slide.xml","%2e%2e/%2e%2e/%2e%2e/outside"))
        assertEquals("ppt/media/image.png",PptxPreview.resolve("ppt/slides/slide.xml","../media/image.png"))
        for(extra in listOf("<a:p><a:t>${"x".repeat(16_001)}</a:t></a:p>","<a:p><a:t>x</a:t></a:p>".repeat(513))) {
            val excessive = File(root,"slide-budget.pptx").apply { writeBytes(pptx(extra)) }
            try { PptxPreview.read(excessive); fail("Excessive per-slide text accepted") } catch(_: IllegalArgumentException) { }
        }
        val budget = File(root,"budget.pptx").apply { writeBytes(pptx("<a:p><a:t>${"x".repeat(2*1024*1024)}</a:t></a:p>")) }
        try { PptxPreview.read(budget); fail("Oversized XML accepted") } catch(_: IllegalArgumentException) { }
        try { PptxPreview.read(source) { throw CancellationException("Synthetic cancellation") }; fail("Cancellation ignored") } catch(_: CancellationException) { }
        val dtd = File(root,"dtd.pptx")
        ZipOutputStream(dtd.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("ppt/presentation.xml"))
            zip.write("""<!DOCTYPE p [<!ENTITY x SYSTEM "${server.url("/never-resolve")}">]><p>&x;</p>""".toByteArray()); zip.closeEntry()
        }
        try { PptxPreview.read(dtd); fail("DTD accepted") } catch(_: Exception) { }
        assertEquals(0,server.requestCount)
    }
}
