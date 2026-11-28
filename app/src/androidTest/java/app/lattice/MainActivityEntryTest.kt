package app.lattice

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import app.lattice.data.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Actual exported activity entry; invalid synthetic inputs must never start a pairing request. */
@RunWith(AndroidJUnit4::class)
class MainActivityEntryTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings get() = (context.applicationContext as LatticeApplication).settings
    private val profile = ServerProfile(id = "entry-fixture-${java.util.UUID.randomUUID()}",name = "Entry · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private var activity: MainActivity? = null
    private lateinit var vm: ChatViewModel
    private var previousActive = ""
    @Before fun setup() = runBlocking {
        previousActive = settings.string("activeProfile")
        settings.upsertProfile(profile); settings.put("activeProfile",profile.id)
    }
    @After fun cleanup() {
        val closing = activity
        InstrumentationRegistry.getInstrumentation().runOnMainSync { closing?.finish() }
        ui.waitUntil(10_000) { closing == null || closing.isDestroyed }
        runBlocking { settings.removeProfile(profile.id); settings.put("activeProfile",previousActive) }
    }
    private fun launch(raw: String? = null) {
        val intent = Intent(context,MainActivity::class.java).setAction(if(raw == null) Intent.ACTION_MAIN else Intent.ACTION_VIEW)
            .addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if(raw != null) intent.data = Uri.parse(raw)
        val existing = mutableSetOf<MainActivity>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            existing += ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>()
        }
        context.startActivity(intent)
        awaitActivity(excluded = existing)
        ui.waitUntil(20_000) { vm.state.value.connected && !vm.state.value.loading }
        assertEquals("Entry must use the selected fixture connection",profile.id,vm.state.value.profile?.id)
    }
    private fun awaitActivity(previous: MainActivity? = null,excluded: Set<MainActivity> = emptySet()) {
        // ActivityScenario matches the original intent, which intentionally no longer
        // exists after cold URI consumption. Observe the real lifecycle instead.
        ui.waitUntil(10_000) {
            var found: MainActivity? = null
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                found = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<MainActivity>().firstOrNull { it !== previous && it !in excluded && !it.isFinishing && !it.isDestroyed }
                found?.let { activity = it; vm = ViewModelProvider(it)[ChatViewModel::class.java] }
            }
            found != null
        }
    }
    private fun neutralEntry() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val it = activity!!
            assertEquals(Intent.ACTION_MAIN,it.intent.action)
            assertTrue(it.intent.hasCategory(Intent.CATEGORY_LAUNCHER))
            assertNull(it.intent.data); assertNull(it.intent.extras)
        }
    }
    @Test fun manifestRoutesOnlySupportedHttpsTunnelPaths() {
        fun matches(raw: String): Boolean {
            val intent = Intent(Intent.ACTION_VIEW,Uri.parse(raw)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
            return context.packageManager.queryIntentActivities(intent,PackageManager.MATCH_DEFAULT_ONLY).any { it.activityInfo.name == MainActivity::class.java.name }
        }
        assertTrue(matches("https://synthetic.opentunnel.xyz/auth/connect/synthetic-entry-code"))
        assertFalse(matches("http://synthetic.opentunnel.xyz/auth/connect/synthetic-entry-code"))
        assertFalse(matches("https://synthetic.opentunnel.xyz/not-a-connect-link"))
        assertFalse(matches("https://synthetic.invalid/auth/connect/synthetic-entry-code"))
        assertFalse(matches("https://synthetic.opentunnel.xyz.invalid/auth/connect/synthetic-entry-code"))
    }
    @Test fun coldInvalidDeepLinkIsConsumedSafelyAndNotReplayedOnRecreation() {
        launch("https://synthetic.opentunnel.xyz/auth/connect/short")
        ui.waitUntil(5_000) { vm.state.value.error?.contains("link is invalid") == true }
        assertFalse(vm.state.value.error!!.contains("short"))
        assertEquals(profile.id,vm.state.value.profile?.id)
        neutralEntry()
        val previous = activity
        InstrumentationRegistry.getInstrumentation().runOnMainSync { vm.dismissError(); previous!!.recreate() }
        awaitActivity(previous)
        neutralEntry(); assertNull(vm.state.value.error)
        assertTrue(vm.state.value.connected)
    }
    @Test fun warmInvalidDeepLinkDoesNotReplaceConversationOrDraft() {
        launch()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { vm.newChat(); vm.draft("Synthetic draft survives invalid platform entry") }
        context.startActivity(Intent(context,MainActivity::class.java).setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("https://synthetic.opentunnel.xyz/auth/connect/short"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        ui.waitUntil(5_000) { vm.state.value.error?.contains("link is invalid") == true }
        neutralEntry()
        assertEquals("Synthetic draft survives invalid platform entry",vm.state.value.draft)
        assertEquals(profile.id,vm.state.value.profile?.id)
        assertNull(vm.state.value.current)
    }
    @Test fun finishingActivityDoesNotInitializeReplacementModel() {
        launch()
        val app = context.applicationContext as LatticeApplication
        assertNotNull(app.temporaryTaskRemoved)
        val closing = activity!!
        InstrumentationRegistry.getInstrumentation().runOnMainSync { closing.finish() }
        ui.waitUntil(10_000) { closing.isDestroyed }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        assertNull("Finishing must clear the model, not initialize a new one",app.temporaryTaskRemoved)
        assertEquals(profile.id,runBlocking { settings.string("activeProfile") })
        activity = null
    }
}
