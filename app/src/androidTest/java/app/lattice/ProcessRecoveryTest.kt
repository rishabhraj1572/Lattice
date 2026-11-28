package app.lattice

import android.os.Process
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
import java.io.File

/** Run prepareHeldTask and verifyAfterForceStop in SEPARATE invocations with am force-stop between. */
@RunWith(AndroidJUnit4::class)
class ProcessRecoveryTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val app get() = context.applicationContext as LatticeApplication
    private val marker get() = context.getSharedPreferences("synthetic-recovery-acceptance",0)
    private val profile = ServerProfile(id = "process-recovery-fixture",name = "Process recovery · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private val draft = "Unsent synthetic draft survives a real process restart"
    private val localName = "Synthetic Recovery Profile"
    private lateinit var vm: ChatViewModel
    private fun api() = OpenCodeApi(profile)
    private fun call(path: String,vararg fields: Pair<String,JsonElement>) = runBlocking { api().call(path,"POST",obj(*fields),scoped = false) }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    private fun evidence(stage: String,id: String) {
        val output = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?: File(context.getExternalFilesDir(null),"phase4-process-recovery").absolutePath).apply { mkdirs() }
        File(output,"$stage.json").writeText(obj("sessionID" to id.j(),"pid" to JsonPrimitive(Process.myPid()),
            "preparedPid" to JsonPrimitive(marker.getInt("pid",0)),"busy" to JsonPrimitive(vm.state.value.busy),
            "draftPreserved" to JsonPrimitive(vm.state.value.draft == draft),
            "userCount" to JsonPrimitive(vm.state.value.messages.count { it.role == "user" })).toString())
        assertTrue(androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            .takeScreenshot(File(output,"$stage.png")))
    }
    @Before fun setup() {
        Assume.assumeTrue("Process-recovery fixture may only alter the isolated debug target",context.packageName == "app.lattice.debug")
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
    }
    @Test fun prepareHeldTask() {
        call("/test/reset")
        ui.runOnIdle { vm.taskNotifications(false); vm.cacheEnabled(true); vm.selectProfile(profile,true); vm.theme("Light"); vm.textSize("Large"); vm.displayName(localName) }
        waitFor { vm.state.value.connected && !vm.state.value.loading && vm.state.value.profile?.id == profile.id }
        ui.runOnIdle { vm.newChat() }
        call("/test/config","scenario" to "activity".j(),"holdPhases" to JsonArray(listOf("reasoning".j())))
        ui.runOnIdle {
            vm.selectModel(vm.state.value.discovery.models.single()); vm.selectVariant("thoughtful"); vm.selectMode(ConversationMode.Work)
            vm.draft("Synthetic process-restart task"); vm.send()
        }
        waitFor { vm.state.value.busy && !vm.state.value.sending && vm.state.value.messages.any { m -> m.blocks.any { it.type == "reasoning" && it.text.isNotBlank() } } }
        val id = vm.state.value.current!!.id
        ui.runOnIdle { vm.draft(draft) }
        val scope = LocalCache.scope(profile)
        waitFor { runBlocking { app.settings.string("draft.$scope.$id") == draft && app.settings.string("session.$scope") == id && app.cache.sessions(scope).any { it.id == id } && app.settings.string("displayName") == localName && app.settings.string("textSize") == "Large" } }
        assertTrue(marker.edit().putString("session",id).putInt("pid",Process.myPid()).commit())
        assertEquals(1,vm.state.value.messages.count { it.role == "user" })
        ui.onNodeWithContentDescription("Response activity details").assertIsDisplayed()
        ui.onNodeWithText("Processing…").assertIsDisplayed()
        evidence("prepared",id)
    }
    @Test fun verifyAfterForceStop() {
        val id = marker.getString("session",null) ?: throw AssertionError("Run prepareHeldTask first")
        assertNotEquals("A real process boundary is required",marker.getInt("pid",0),Process.myPid())
        // v1.1 cold-launch policy: background work/history survive, but the
        // launcher must show a new chat until the person explicitly opens history.
        waitFor { vm.state.value.connected && !vm.state.value.loading && !vm.state.value.historyLoading && id in vm.state.value.activeSessions }
        assertNull(vm.state.value.current); assertTrue(vm.state.value.messages.isEmpty()); assertFalse(vm.state.value.busy)
        assertNotEquals(draft,vm.state.value.draft)
        assertEquals("Cold launch must retain the historical draft on disk",draft,
            runBlocking { app.settings.string("draft.${LocalCache.scope(profile)}.$id") })
        evidence("cold-new-chat",id)
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.single { it.id == id }) }
        // Cached messages publish before the asynchronous draft/file restore.
        // Await both; loading=false alone is deliberately not that boundary.
        waitFor { !vm.state.value.loading && vm.state.value.current?.id == id && vm.state.value.messages.any { it.role == "assistant" } && vm.state.value.busy && vm.state.value.draft == draft }
        assertEquals(profile.id,vm.state.value.profile?.id)
        assertTrue("Server task must survive force-stop",vm.state.value.busy && id in vm.state.value.activeSessions)
        assertEquals(ConversationMode.Work,vm.state.value.mode)
        assertEquals(vm.state.value.discovery.models.single().key,vm.state.value.model?.key)
        assertEquals("thoughtful",vm.state.value.variant)
        assertEquals(draft,vm.state.value.draft)
        assertEquals(localName,vm.state.value.displayName)
        assertEquals("Large",vm.state.value.textSize)
        assertEquals(1,vm.state.value.messages.count { it.role == "user" })
        ui.onNodeWithContentDescription("Conversation controls").performClick()
        ui.onNodeWithContentDescription("Work mode").assertIsSelected()
        androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        ui.onNodeWithContentDescription("Response activity details").assertIsDisplayed()
        ui.onNodeWithText("Processing…").assertIsDisplayed()
        evidence("restored-active",id)
        ui.onNodeWithText("Provider-exposed summary").assertDoesNotExist()
        call("/test/release")
        waitFor { !vm.state.value.busy && vm.state.value.messages.any { it.text.contains("ready for testing.") } }
        val server = runBlocking { api().apply { connect() }.messages(id) }
        assertEquals(server.map { it.id to it.text },vm.state.value.messages.map { it.id to it.text })
        assertEquals(1,server.count { it.role == "user" })
        assertEquals(draft,vm.state.value.draft)
        assertEquals(0L,runBlocking { api().call("/test/metrics",scoped = false).o()["interrupts"].n() })
        evidence("completed",id)
        // forgetProfile selects the next saved connection. Fail before the action
        // if that fallback is not an isolated test service; never open account data.
        val fallback = vm.state.value.profiles.firstOrNull { it.id != profile.id }
        assertTrue("Forget coverage requires an isolated fallback",fallback == null || fallback.url in listOf("http://10.0.2.2:4101","http://10.0.2.2:4102","http://10.0.2.2:4103"))
        ui.runOnIdle { vm.forgetProfile(profile.id) }
        waitFor { vm.state.value.profiles.none { it.id == profile.id } && vm.state.value.profile?.id != profile.id }
        assertEquals("Forgetting a connection must not erase the device-local profile",localName,vm.state.value.displayName)
        assertEquals("Large",vm.state.value.textSize)
        assertEquals(localName,runBlocking { app.settings.string("displayName") })
        assertEquals("Large",runBlocking { app.settings.string("textSize") })
        ui.runOnIdle { vm.displayName(""); vm.textSize("Default") }
        waitFor { runBlocking { app.settings.string("displayName").isEmpty() && app.settings.string("textSize") == "Default" } }
        assertTrue(marker.edit().clear().commit())
    }
}
