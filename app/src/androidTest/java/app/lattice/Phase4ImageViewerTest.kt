package app.lattice

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.data.Attachment
import app.lattice.ui.AttachmentStrip
import app.lattice.ui.LatticeTheme
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Phase4ImageViewerTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val files = mutableListOf<File>()
    @After fun cleanup() { files.forEach(File::delete) }
    @Test fun realPointerZoomPanPagingAndCloseKeepTheSelection() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val images = (1..2).map { i ->
            val file = File(context.cacheDir,"p4-viewer-$i.png"); files += file
            val bitmap = Bitmap.createBitmap(600,400,Bitmap.Config.ARGB_8888).apply { eraseColor(if(i == 1) Color.BLUE else Color.GREEN) }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle()
            Attachment("P4 image $i","image/png",android.net.Uri.fromFile(file).toString(),file.length().toInt())
        }
        ui.setContent { LatticeTheme("Dark","Default") { AttachmentStrip(images) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithContentDescription("Loaded image P4 image 1",useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Loaded image P4 image 1",useUnmergedTree = true).performTouchInput { click() }
        val page = ui.onNodeWithTag("Image page 0")
        page.performTouchInput { doubleClick(center) }
        page.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"250% zoom; pan 0, 0"))
        page.performTouchInput { swipe(center,center + Offset(90f,70f),350) }
        assertFalse(page.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription].endsWith("pan 0, 0"))
        page.performTouchInput { doubleClick(center) }
        page.performTouchInput { swipeLeft() }
        ui.onNodeWithText("2 / 2 · Pinch to zoom · Swipe to page").assertIsDisplayed()
        val second = ui.onNodeWithTag("Image page 1")
        second.performTouchInput { pinch(start0 = center - Offset(35f,0f),end0 = center - Offset(180f,0f),
            start1 = center + Offset(35f,0f),end1 = center + Offset(180f,0f),durationMillis = 600) }
        assertFalse(second.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription].startsWith("100%"))
        val output = File(context.getExternalFilesDir(null),"phase4-viewer").apply { mkdirs() }
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(File(output,"zoomed-second-image.png"))
        ui.onNodeWithContentDescription("Close image viewer").performClick()
        ui.onNodeWithContentDescription("Close image viewer").assertDoesNotExist()
        ui.onAllNodesWithContentDescription("Loaded image P4 image 1",useUnmergedTree = true).assertCountEquals(1)
        assertTrue(files.all(File::exists))
    }
}
