package app.lattice

import android.provider.Settings
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Harness disables Android animations before launch and restores every prior setting afterwards. */
@RunWith(AndroidJUnit4::class)
class ReducedMotionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val profile = ServerProfile(id = "reduced-motion-${java.util.UUID.randomUUID()}",name = "Reduced motion · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private fun call(path: String,vararg fields: Pair<String,JsonElement>) = runBlocking { OpenCodeApi(profile).call(path,"POST",obj(*fields),scoped = false) }
    @After fun cleanup() { call("/test/release") }
    @Test fun thinkingRemainsStaticAndExpandableWithAndroidAnimationsDisabled() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Assume.assumeTrue("Requires explicit reduced-motion harness; this test never changes Android settings",
            Settings.Global.getFloat(context.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f) == 0f)
        call("/test/reset")
        val vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        ui.waitUntil(10_000) { vm.state.value.ready }
        ui.runOnIdle { vm.selectProfile(profile,true); vm.theme("Light") }
        ui.waitUntil(20_000) { vm.state.value.connected && !vm.state.value.loading }
        ui.runOnIdle { vm.newChat() }
        call("/test/config","scenario" to "activity".j(),"holdPhases" to JsonArray(listOf("reasoning".j())))
        ui.runOnIdle { vm.selectMode(ConversationMode.Work); vm.draft("Synthetic reduced-motion test"); vm.send() }
        ui.waitUntil(10_000) { vm.state.value.messages.any { m -> m.blocks.any { it.type == "reasoning" && it.text.contains("not hidden reasoning.") } } }
        val card = ui.onNodeWithContentDescription("Response activity details")
        card.assertIsDisplayed().assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Collapsed"))
        val first = card.captureToImage().asAndroidBitmap()
        Thread.sleep(1200)
        val second = card.captureToImage().asAndroidBitmap()
        try { assertTrue("Thinking icon must not pulse when Android animations are disabled",first.sameAs(second)) }
        finally { first.recycle(); second.recycle() }
        card.performClick()
        ui.onNodeWithText("Provider-exposed summary").assertIsDisplayed()
        card.performClick()
        ui.onNodeWithText("Provider-exposed summary").assertDoesNotExist()
        assertTrue(vm.state.value.busy)
        assertFalse(vm.state.value.messages.any { m -> m.blocks.any { it.durationMs != null } })
    }
}
