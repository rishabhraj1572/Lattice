package app.lattice

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import app.lattice.ui.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectionUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var accepted: ServerProfile? = null
    private fun screen(profile: ServerProfile? = null) {
        ui.setContent { LatticeTheme("Light","Default") { ConnectionScreen(profile,null,{ accepted = it }) } }
    }
    private fun paste(text: String) {
        ui.runOnIdle { (ui.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Synthetic test connection",text)) }
        ui.onNodeWithText("Paste link").performClick()
    }
    @Test fun welcomeOffersAllThreeConnectionRoutes() {
        screen(); ui.onNodeWithText("Paste link").assertIsDisplayed(); ui.onNodeWithText("Scan QR").assertIsDisplayed()
        ui.onNodeWithText("Connect manually").performScrollTo().assertIsDisplayed()
    }
    @Test fun pasteCompletePairingLinkAutomaticallySubmitsMaskedEntry() {
        screen(); paste("https://synthetic.example/auth/connect/synthetic-pairing-code-only")
        ui.runOnIdle { assertTrue(accepted?.url?.endsWith("synthetic-pairing-code-only") == true) }
    }
    @Test fun pasteServerAddressOpensManualEntryWithoutAuthenticating() {
        screen(); paste("https://synthetic.example/proxy")
        ui.onNodeWithText("Server type").assertExists(); assertNull(accepted)
        ui.runOnIdle { assertTrue(ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) }
    }
    @Test fun malformedPasteShowsSafeErrorWithoutSubmitting() {
        screen(); paste("https://synthetic.example/auth/connect/short")
        ui.onNodeWithContentDescription("Connection error").assertExists(); assertNull(accepted)
    }
    @Test fun rawLinkDoesNotEnterSavedInstanceState() {
        val restoration = StateRestorationTester(ui)
        restoration.setContent { LatticeTheme("Light","Default") { ConnectionScreen(null,null,{ accepted = it }) } }
        ui.onNodeWithText("Connection link").performTextInput("https://synthetic.example/auth/connect/")
        ui.runOnIdle { assertTrue(ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) }
        restoration.emulateSavedInstanceStateRestore()
        ui.onNode(hasSetTextAction()).assertTextEquals("Connection link","")
        assertNull(accepted)
    }
    @Test fun scannerCanOpenAndCloseWithoutRequestingCameraUpFront() {
        screen(); ui.onNodeWithText("Scan QR").performClick()
        ui.onNodeWithText("Scan connection QR").assertIsDisplayed()
        ui.onNodeWithText("Choose image").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close scanner").performClick()
        ui.onNodeWithText("Paste link").assertIsDisplayed()
    }
    @Test fun galleryDecoderReadsNormalAndInvertedQrOffline() {
        val text = "https://synthetic.example/auth/connect/synthetic-pairing-code-only"
        val matrix = QRCodeWriter().encode(text,BarcodeFormat.QR_CODE,480,480)
        for(inverted in listOf(false,true)) {
            val bitmap = Bitmap.createBitmap(480,480,Bitmap.Config.ARGB_8888)
            for(y in 0 until 480) for(x in 0 until 480) bitmap.setPixel(x,y,if(matrix[x,y] xor inverted) Color.BLACK else Color.WHITE)
            val file = File(context.cacheDir,"synthetic-qr.png")
            try {
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                assertEquals(text,QrImageDecoder.decode(context.contentResolver,Uri.fromFile(file)))
            } finally { bitmap.recycle(); file.delete() }
        }
    }
    @Test fun galleryDecoderRejectsNonImageAndOversizedData() {
        val file = File(context.cacheDir,"synthetic-invalid-qr.bin")
        try {
            for(size in listOf(32,12 * 1024 * 1024 + 1)) {
                file.outputStream().use { output -> repeat(size / 1024) { output.write(ByteArray(1024)) }; output.write(ByteArray(size % 1024)) }
                var failed = false
                try { QrImageDecoder.decode(context.contentResolver,Uri.fromFile(file)) } catch(_: Exception) { failed = true }
                assertTrue("Invalid image must not decode",failed)
            }
        } finally { file.delete() }
    }
    @Test fun officialIsolatedEnginePairingFromPastePersistsEncryptedCredential() = runBlocking {
        val base = ServerProfile(id = "android-pair-${java.util.UUID.randomUUID()}",url = "http://10.0.2.2:4102",allowLocalHttp = true,
            auth = "Basic",username = "opencode",secret = "lattice-test-only")
        val engine = OpenCodeApi(base)
        assertEquals(Engine.V2,engine.connect().engine)
        val code = engine.call("/api/pair","POST",scoped = false).o()["code"].s()
        assertTrue("Isolated engine must return a fresh pairing code",code.isNotBlank())
        screen(base.copy(url = "",auth = "None",secret = ""))
        ui.onNodeWithText("Use a connection link instead").performScrollTo().performClick()
        paste("${base.url}/auth/connect/$code")
        val candidate = accepted ?: throw AssertionError("Complete pasted link was not submitted")
        val settings = Settings(context)
        try {
            val resolved = ConnectionResolver().resolve(candidate,{ settings.upsertProfile(it) })
            val saved = settings.profiles().find { it.id == base.id }
            assertTrue("Redeemed credential must be saved",saved != null && saved.secret == resolved.secret)
            assertFalse("Saved API URL must not contain a pairing code",resolved.url.contains("/auth/connect/"))
            assertEquals(Engine.V2,OpenCodeApi(resolved).connect().engine)
            val xml = File(context.filesDir,"datastore/lattice.preferences_pb").readBytes().toString(Charsets.ISO_8859_1)
            assertFalse("Plaintext credential must not appear in DataStore",xml.contains(resolved.secret))
            assertFalse("One-use link must not appear in DataStore",xml.contains(code))
        } finally { settings.removeProfile(base.id) }
    }
}
