package app.lattice

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.lattice.ui.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Camera test starts with CAMERA revoked; gallery test uses the actual system picker, not a stub. */
@RunWith(AndroidJUnit4::class)
class ScannerPlatformTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private var accepted: String? = null
    private var image: Uri? = null
    private fun scanner() {
        ui.setContent {
            var visible by remember { mutableStateOf(true) }
            LatticeTheme("Light","Default") {
                if(visible) QrScanner(onDismiss = { visible = false },onResult = { accepted = it; visible = false })
                else Text("Scanner closed")
            }
        }
        ui.onNodeWithText("Scan connection QR").assertIsDisplayed()
    }
    @After fun cleanup() { image?.let { context.contentResolver.delete(it,null,null) } }
    private fun clickText(text: String) {
        assertTrue("System control missing: $text",device.wait(Until.hasObject(By.text(text)),5_000))
        device.findObject(By.text(text)).click()
    }
    @Test fun cameraDenialSettingsRecoveryAndTorchUseActualPlatformControls() {
        assertNotEquals("Harness must revoke CAMERA before this method",PackageManager.PERMISSION_GRANTED,ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA))
        scanner()
        ui.onNodeWithText("Allow camera").performClick()
        val deny = By.res("com.android.permissioncontroller","permission_deny_button")
        assertTrue("Actual runtime permission prompt must appear",device.wait(Until.hasObject(deny),5_000))
        device.findObject(deny).click()
        ui.onNodeWithText("Open camera settings").assertIsDisplayed().performClick()
        clickText("Permissions"); clickText("Camera"); clickText("Allow only while using the app")
        repeat(5) {
            if(device.hasObject(By.text("Scan connection QR"))) return@repeat
            device.pressBack(); device.waitForIdle()
        }
        ui.waitUntil(10_000) { ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED }
        ui.onNodeWithText("Allow camera").assertDoesNotExist()
        ui.onNodeWithText("Open camera settings").assertDoesNotExist()
        if(context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) {
            ui.onNodeWithContentDescription("Turn flashlight on").performClick()
            ui.onNodeWithContentDescription("Turn flashlight off").assertIsDisplayed().performClick()
            ui.onNodeWithContentDescription("Turn flashlight on").assertIsDisplayed()
        }
        // Pausing the host must release the preview and permit it to resume.
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        ui.onNodeWithText("Scan connection QR").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close scanner").performClick()
        ui.onNodeWithText("Scanner closed").assertIsDisplayed()
        assertNull(accepted)
    }
    @Test fun secureScannerBlocksScreenshotsWithoutSavingDecodedContent() {
        scanner()
        ui.runOnIdle {
            assertTrue("Scanner dialog must set FLAG_SECURE",WindowInspector.getGlobalWindowViews().any {
                ((it.layoutParams as? WindowManager.LayoutParams)?.flags ?: 0) and WindowManager.LayoutParams.FLAG_SECURE != 0
            })
        }
        val file = File(context.cacheDir,"synthetic-secure-scanner.png")
        try {
            assertTrue(device.takeScreenshot(file))
            val bitmap = BitmapFactory.decodeFile(file.path)
            try {
                var black = 0; var samples = 0
                for(y in bitmap.height / 4 until bitmap.height * 3 / 4 step 12) for(x in bitmap.width / 4 until bitmap.width * 3 / 4 step 12) {
                    val color = bitmap.getPixel(x,y); samples++
                    if(Color.red(color) < 5 && Color.green(color) < 5 && Color.blue(color) < 5) black++
                }
                assertTrue("Secure scanner contents must be blanked in OS screenshots",black.toFloat() / samples > .98f)
            } finally { bitmap.recycle() }
        } finally { file.delete() }
        assertNull(accepted)
    }
    @Test fun gallerySelectionDecodesSyntheticQrThroughRealSystemPicker() {
        val payload = "https://synthetic.invalid/auth/connect/synthetic-gallery-code-only"
        val name = "Lattice synthetic acceptance QR.png"
        val matrix = QRCodeWriter().encode(payload,BarcodeFormat.QR_CODE,480,480)
        val bitmap = Bitmap.createBitmap(480,480,Bitmap.Config.ARGB_8888)
        for(y in 0 until 480) for(x in 0 until 480) bitmap.setPixel(x,y,if(matrix[x,y]) Color.BLACK else Color.WHITE)
        try {
            image = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME,name); put(MediaStore.Images.Media.MIME_TYPE,"image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/LatticeAcceptance"); put(MediaStore.Images.Media.IS_PENDING,1)
            }) ?: throw AssertionError("Synthetic image could not be staged")
            context.contentResolver.openOutputStream(image!!)!!.use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
            context.contentResolver.update(image!!,ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING,0) },null,null)
        } finally { bitmap.recycle() }
        scanner(); ui.onNodeWithText("Choose image").performClick()
        val filename = By.text(name)
        val described = By.descContains(name)
        val photo = By.res("com.google.android.providers.media.module","icon_thumbnail")
        val modernPhoto = By.pkg("com.google.android.photopicker").descContains("Photo taken")
        val picker = By.pkg(java.util.regex.Pattern.compile("com\\.(?:google\\.)?android\\.(?:photopicker|providers\\.media\\.module|documentsui)"))
        assertTrue("Actual Android image picker must open",device.wait(Until.hasObject(picker),5_000))
        when {
            device.wait(Until.hasObject(filename),2_000) -> device.findObject(filename).click()
            device.hasObject(described) -> device.findObject(described).click()
            device.hasObject(photo) -> device.findObject(photo).click()
            device.findObjects(modernPhoto).size == 1 -> device.findObject(modernPhoto).click()
            else -> throw AssertionError("Synthetic QR thumbnail not found in the real image picker")
        }
        ui.waitUntil(10_000) { accepted != null }
        assertEquals(payload,accepted)
        ui.onNodeWithText("Scanner closed").assertIsDisplayed()
    }
}
