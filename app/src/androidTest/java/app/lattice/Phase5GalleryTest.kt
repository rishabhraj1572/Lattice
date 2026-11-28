package app.lattice

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.data.*
import app.lattice.ui.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.mockwebserver.*
import okio.Buffer
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Actual Coil decoding and production lazy-row/viewer composables; synthetic pixels only. */
@RunWith(AndroidJUnit4::class)
class Phase5GalleryTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = MockWebServer()
    private lateinit var local: File
    private lateinit var bytes: ByteArray
    private lateinit var profile: ServerProfile
    private var state by mutableStateOf(ChatState())
    private fun shot(name: String) {
        ui.waitForIdle()
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).waitForIdle()
        android.os.SystemClock.sleep(300) // Evidence settling only; not a timing sample.
        val dir = File(context.getExternalFilesDir(null),"phase5-gallery").apply { mkdirs() }
        assertTrue(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(File(dir,"$name.png")))
    }
    @Before fun setup() {
        assertEquals("app.lattice.debug",context.packageName)
        val bitmap = Bitmap.createBitmap(160,120,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(30,145,105)) }
        bytes = ByteArrayOutputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG,100,out); out.toByteArray() }; bitmap.recycle()
        local = File(File(context.cacheDir,"captures").apply { mkdirs() },"p5-gallery-${UUID.randomUUID()}.png").apply { writeBytes(bytes) }
        server.dispatcher = object: Dispatcher() {
            override fun dispatch(request: RecordedRequest) = if(request.getHeader("Authorization") == "Bearer synthetic-image-token")
                MockResponse().setHeader("Content-Type","image/png").setBody(Buffer().write(bytes)) else MockResponse().setResponseCode(401)
        }
        server.start()
        profile = ServerProfile(id = "gallery-synthetic",url = server.url("/").toString(),auth = "Bearer",secret = "synthetic-image-token",allowLocalHttp = true)
    }
    @After fun cleanup() { local.delete(); server.shutdown() }
    private fun files(count: Int) = (1..count).map { index -> Attachment("P5-$count-$index.png","image/png",when(index%4) {
        0 -> "data:image/png;base64,"+Base64.encodeToString(bytes,Base64.NO_WRAP)
        1 -> Uri.fromFile(local).toString()
        2 -> FileProvider.getUriForFile(context,"${context.packageName}.camera",local).toString()
        else -> server.url("/api/experimental/media/p5-$count-$index").toString()
    },bytes.size) }
    @Test fun orderedRightAlignedUserGalleriesDecodeForEveryRequiredCountAndOpenTheLastImage() {
        ui.setContent { LatticeTheme("Light","Default") {
            CompositionLocalProvider(LocalAttachmentProfile provides profile) {
                Conversation(state,16.dp,16.dp,"",{},{},{},{})
            }
        } }
        for(count in listOf(1,2,3,4,7,10,100)) {
            val files = files(count)
            ui.runOnIdle { state = ChatState(profile = profile,current = ChatSession("p5-gallery-$count"),conversationKey = "p5-gallery-$count",
                messages = listOf(ChatMessage("p5-$count","user",listOf(ContentBlock("text","P5 text after $count images")),files = files))) }
            ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(0)
            // Small galleries fit without scrolling and should stay at latest.
            if(count == 100) ui.onNodeWithContentDescription("Conversation messages").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Reading earlier messages"))
            try {
                ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription("Loaded image ${files.first().name}",useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            } catch(e: Throwable) {
                println("Synthetic gallery timeout: count=$count, requests=${server.requestCount}")
                ui.onRoot().printToLog("Phase8GalleryTimeout")
                throw e
            }
            val first = ui.onNodeWithContentDescription("Loaded image ${files.first().name}",useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val root = ui.onRoot().fetchSemanticsNode().boundsInRoot
            val density = context.resources.displayMetrics.density
            val galleryWidth = minOf(root.width-32f*density,(if(count == 1) 260f else 340f)*density)
            assertEquals("User gallery ends at the right inset",root.right-16f*density-galleryWidth,first.left,3f)
            if(count > 1) {
                ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription("Loaded image ${files[1].name}",useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
                val second = ui.onNodeWithContentDescription("Loaded image ${files[1].name}",useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertTrue(second.left > first.right); assertEquals(first.top,second.top,2f)
                assertEquals(first.width,second.width,2f)
            }
            if(count == 100) assertTrue("100 images must not be eagerly composed",ui.onAllNodes(hasContentDescription("Loaded image P5-100-",substring = true),useUnmergedTree = true).fetchSemanticsNodes().size < 40)
            shot("gallery-$count-top")
            val columns = minOf(count,if(context.resources.configuration.screenWidthDp < 340) 2 else 3)
            val rows = (count+columns-1)/columns
            ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(rows-1)
            ui.waitUntil(15_000) { ui.onAllNodesWithContentDescription("Loaded image ${files.last().name}",useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            val last = ui.onNodeWithContentDescription("Loaded image ${files.last().name}",useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals("Partial final row is right aligned",root.right-16f*density,last.right,3f)
            val text = ui.onNodeWithText("P5 text after $count images").fetchSemanticsNode().boundsInRoot
            assertTrue("Gallery is above user text",text.top >= last.bottom)
            assertTrue("User text remains right aligned",text.center.x > root.center.x)
            ui.onNodeWithContentDescription("Loaded image ${files.last().name}",useUnmergedTree = true).performTouchInput { click() }
            ui.onNodeWithText("$count / $count · Pinch to zoom · Swipe to page").assertIsDisplayed()
            ui.waitUntil(15_000) { ui.onAllNodes(hasContentDescription("Loaded image ${files.last().name}") and hasAnyAncestor(isDialog()),useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            shot("gallery-$count-viewer-last")
            ui.onNodeWithContentDescription("Close image viewer").performClick()
            ui.onNodeWithText("P5 text after $count images").assertIsDisplayed()
        }
    }
    @Test fun remoteImageHasLoadingFailureRetryAndAuthenticatedSuccessStates() {
        val requests = AtomicInteger()
        server.dispatcher = object: Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                assertEquals("Bearer synthetic-image-token",request.getHeader("Authorization"))
                return if(requests.incrementAndGet() == 1) MockResponse().setResponseCode(503).setHeadersDelay(750,java.util.concurrent.TimeUnit.MILLISECONDS)
                else MockResponse().setHeader("Content-Type","image/png").setBody(Buffer().write(bytes))
            }
        }
        val file = Attachment("P5 retry.png","image/png",server.url("/api/experimental/media/retry").toString())
        ui.setContent { LatticeTheme("Light","Default") { CompositionLocalProvider(LocalAttachmentProfile provides profile) { AttachmentPreview(file,Modifier.size(180.dp)) } } }
        ui.waitUntil(5_000) { ui.onAllNodesWithContentDescription("Loading image ${file.name}",useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        shot("remote-loading")
        ui.waitUntil(10_000) { ui.onAllNodesWithContentDescription("Image unavailable ${file.name}. Retry",useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        shot("remote-error")
        ui.onNodeWithContentDescription("Image unavailable ${file.name}. Retry",useUnmergedTree = true).performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithContentDescription("Loaded image ${file.name}",useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2,requests.get()); shot("remote-retry-loaded")
    }
}
