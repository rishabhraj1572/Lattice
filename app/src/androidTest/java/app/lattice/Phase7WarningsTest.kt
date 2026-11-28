package app.lattice

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import app.lattice.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** No saved profile, send, microphone service, permission grant or app preferences. */
@RunWith(AndroidJUnit4::class)
class Phase7WarningsTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var state by mutableStateOf(ChatState(connection = Connection(Engine.V2,"synthetic",emptySet(),sessionPolicies = true)))
    private var visible by mutableStateOf(true)
    private var sends = 0
    private var starts = 0
    private var acknowledgements = 0
    @Before fun debugOnly() { assertEquals("app.lattice.debug",InstrumentationRegistry.getInstrumentation().targetContext.packageName) }
    private fun show() {
        val noMicrophone = object: ContextWrapper(ui.activity) {
            override fun checkPermission(permission: String,pid: Int,uid: Int) = if(permission == Manifest.permission.RECORD_AUDIO) PackageManager.PERMISSION_GRANTED else super.checkPermission(permission,pid,uid)
        }
        val factory: (Context,(String) -> Unit,(String) -> Unit) -> InlineDictation = { context,result,error ->
            InlineDictation(context,result,error,recognizerFactory = { starts++; throw IllegalStateException("Synthetic start, never a microphone") })
        }
        ui.setContent { LatticeTheme("Light","Default") { CompositionLocalProvider(LocalContext provides noMicrophone) {
            if(visible) Box(Modifier.fillMaxSize(),contentAlignment = Alignment.BottomCenter) {
                AttachmentSendGate(state,{ acknowledgements++; state = state.copy(attachmentWarningAcknowledged = true) },{ sends++ }) { send ->
                    Composer(state,240.dp,onDraft = { state = state.copy(draft = it) },onModels = {},onAttach = {},onSend = send,
                        onStop = {},onRemove = {},onVariant = {},onError = {},onDictationDraft = { _,_ -> false },dictationFactory = factory,
                        onAcknowledgeDictation = { acknowledgements++; state = state.copy(dictationWarningAcknowledged = true) })
                }
            }
        } } }
    }
    private fun recreateComposer() {
        ui.runOnIdle { visible = false }; ui.waitForIdle()
        ui.runOnIdle { state = state.copy(conversationKey = "next-owner"); visible = true }; ui.waitForIdle()
    }
    @Test fun attachmentWarningIsAcknowledgedOnlyAfterConfirmAndDoesNotRepeatAcrossOwners() {
        state = state.copy(attachments = listOf(Attachment("Synthetic.pdf","application/pdf","data:application/pdf;base64,YQ==")))
        show()
        ui.onNodeWithContentDescription("Send message").performClick()
        ui.onNodeWithText("Review files").performClick()
        assertEquals(0,sends); assertEquals(0,acknowledgements)
        ui.onNodeWithContentDescription("Send message").performClick()
        ui.onNodeWithText("Send all together").performClick()
        assertEquals(1,sends); assertEquals(1,acknowledgements)
        recreateComposer()
        ui.onNodeWithContentDescription("Send message").performClick()
        assertEquals(2,sends); assertEquals(1,acknowledgements)
        ui.onNodeWithText("Send all together").assertDoesNotExist()
        ui.onNodeWithContentDescription("Add attachments or choose model").performClick()
        ui.onNodeWithText("Attachment limits").performClick()
        ui.onNodeWithText(AttachmentPolicy.disclosure).assertIsDisplayed()
        assertEquals(2,sends)
    }
    @Test fun dictationWarningCancellationAndAcknowledgementKeepDisclosureAccessibleWithoutRealAudio() {
        show()
        ui.onNodeWithContentDescription("Voice input").performClick()
        ui.onNodeWithText("Cancel").performClick()
        assertEquals(0,starts); assertEquals(0,acknowledgements)
        ui.onNodeWithContentDescription("Voice input").performClick()
        ui.onNodeWithText("Continue").performClick()
        assertEquals(1,starts); assertEquals(1,acknowledgements)
        recreateComposer()
        ui.onNodeWithContentDescription("Voice input").performClick()
        ui.onNodeWithText("Dictate with Android").assertDoesNotExist()
        assertEquals(2,starts); assertEquals(1,acknowledgements); assertEquals(0,sends)
        ui.onNodeWithContentDescription("Add attachments or choose model").performClick()
        ui.onNodeWithText("Dictation privacy").performClick()
        ui.onNodeWithText("Android's speech service processes microphone audio",substring = true).assertIsDisplayed()
        assertEquals(2,starts)
    }
}
