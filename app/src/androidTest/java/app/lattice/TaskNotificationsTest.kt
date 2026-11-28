package app.lattice

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Synthetic fixture only. Permission-denied and OS-timeout methods run separately. */
@RunWith(AndroidJUnit4::class)
class TaskNotificationsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: ChatViewModel
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val profile = ServerProfile(id = "notification-fixture-${java.util.UUID.randomUUID()}",name = "Notifications · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private fun api() = OpenCodeApi(profile)
    private fun call(path: String,vararg fields: Pair<String,JsonElement>) = runBlocking { api().call(path,"POST",obj(*fields),scoped = false) }
    private fun metrics() = runBlocking { api().call("/test/metrics",scoped = false).o() }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(25_000,check)
    private fun notification(id: Int) = manager.activeNotifications.firstOrNull { it.id == id }?.notification
    private fun alertTitle() = notification(TaskNotifications.ALERT_ID)?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    @Before fun setup() {
        TaskNotifications.stop(context); manager.cancelAll()
        call("/test/reset")
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.ready }
        ui.runOnIdle { vm.taskNotifications(false); vm.selectProfile(profile,true) }
        waitFor { vm.state.value.connected && !vm.state.value.loading && !vm.state.value.taskNotifications && !TaskNotifications.running.value }
        ui.runOnIdle { vm.newChat() }
        call("/test/config","holdPhases" to JsonArray(listOf("start".j())))
    }
    @After fun cleanup() {
        TaskNotifications.stop(context)
        runBlocking { (context.applicationContext as LatticeApplication).settings.put("taskNotifications","false") }
        call("/test/release")
        context.startActivity(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        manager.cancelAll()
    }
    private fun enableAndStart(mode: ConversationMode = ConversationMode.Work): String {
        assertTrue("Run with POST_NOTIFICATIONS granted",TaskNotifications.allowed(context))
        ui.runOnIdle { vm.taskNotifications(true) }
        waitFor { vm.state.value.taskNotifications }
        ui.runOnIdle { vm.selectMode(mode); vm.draft("Synthetic confidential prompt · never put this in a notification"); vm.send() }
        waitFor { vm.state.value.current != null && !vm.state.value.sending && vm.state.value.busy && TaskNotifications.running.value }
        waitFor { notification(TaskNotifications.ONGOING_ID) != null }
        return vm.state.value.current!!.id
    }
    private fun background(): JsonObject {
        device.pressHome()
        waitFor { !ui.activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) }
        // Let the last cancelled Activity refresh and coalesced initial status read settle.
        Thread.sleep(500)
        return metrics()
    }
    private fun assertPrivate(notification: Notification) {
        val visible = listOf(Notification.EXTRA_TITLE,Notification.EXTRA_TEXT,Notification.EXTRA_SUB_TEXT,Notification.EXTRA_BIG_TEXT)
            .mapNotNull { notification.extras.getCharSequence(it)?.toString() }.joinToString(" ")
        listOf("confidential","10.0.2.2","4103","/synthetic","README","notification-fixture","Notifications · synthetic").forEach {
            assertFalse("Notification leaked synthetic private data",visible.contains(it,ignoreCase = true))
        }
        assertEquals(Notification.VISIBILITY_PRIVATE,notification.visibility)
        assertTrue(notification.flags and Notification.FLAG_LOCAL_ONLY != 0)
    }
    @Test fun permissionDenialKeepsOptInOffAndPreventsService() {
        assertFalse("Run this method with POST_NOTIFICATIONS revoked",TaskNotifications.allowed(context))
        ui.runOnIdle { vm.taskNotifications(true) }
        waitFor { vm.state.value.error?.contains("Allow Lattice notifications") == true }
        assertFalse(vm.state.value.taskNotifications)
        assertFalse(TaskNotifications.start(context,profile,setOf("synthetic")))
        assertFalse(TaskNotifications.running.value)
        assertNull(notification(TaskNotifications.ONGOING_ID))
    }
    @Test fun optOutNeverStartsMonitoringForRunningTask() {
        ui.runOnIdle { vm.draft("Synthetic opted-out task"); vm.send() }
        waitFor { vm.state.value.busy && !vm.state.value.sending }
        background()
        assertFalse(TaskNotifications.running.value)
        assertNull(notification(TaskNotifications.ONGOING_ID))
        call("/test/release")
        waitFor { metrics()["active"].n() == 0L }
        assertNull(notification(TaskNotifications.ALERT_ID))
        assertEquals(0L,metrics()["interrupts"].n())
    }
    @Test fun backgroundCompletionIsGenericHistoryFreeAndOpensItsConversation() {
        val id = enableAndStart()
        assertPrivate(notification(TaskNotifications.ONGOING_ID)!!)
        ui.runOnIdle { vm.newChat(); vm.draft("Keep the unrelated draft") }
        val before = background()
        Thread.sleep(1500)
        val idle = metrics()
        assertEquals("No healthy status polling",before["activeReads"],idle["activeReads"])
        call("/test/release")
        waitFor { alertTitle() == "A server task finished" && !TaskNotifications.running.value }
        val finished = notification(TaskNotifications.ALERT_ID)!!
        assertPrivate(finished)
        val after = metrics()
        assertEquals("Service must not read message history",before["messageReads"],after["messageReads"])
        assertEquals(0L,after["interrupts"].n())
        assertEquals("Keep the unrelated draft",vm.state.value.draft)
        device.executeShellCommand("cmd statusbar expand-notifications")
        assertTrue("Completion must be visible in the real notification shade",
            device.wait(Until.hasObject(By.text("A server task finished")),5_000))
        device.waitForIdle()
        val folder = File(context.getExternalFilesDir(null),"screenshots").apply { mkdirs() }
        assertTrue(device.takeScreenshot(File(folder,"17-task-completion-generic.png")))
        device.findObject(By.text("A server task finished")).click()
        waitFor { vm.state.value.current?.id == id && vm.state.value.messages.any { it.role == "assistant" && it.text.contains("ready for testing.") } }
        assertFalse(vm.state.value.busy)
        ui.activityRule.scenario.onActivity {
            assertEquals(Intent.ACTION_MAIN,it.intent.action)
            assertNull(it.intent.data)
            assertNull(it.intent.extras)
            assertTrue(it.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
        }
    }
    @Test fun approvalAndFailureAlertsAreGenericAndNeverApproveOrInterrupt() {
        // Work correctly auto-allows this request; approval alerts belong to Chat.
        val id = enableAndStart(ConversationMode.Chat); background()
        call("/api/session/$id/permission","action" to "write".j(),"resources" to JsonArray(listOf("/synthetic/private/README.md".j())))
        waitFor { alertTitle() == "A task needs your approval" }
        assertPrivate(notification(TaskNotifications.ALERT_ID)!!)
        assertTrue(runBlocking { api().apply { connect() }.approvals().any { it.sessionId == id } })
        call("/test/finish","sessionID" to id.j(),"outcome" to "failed".j())
        waitFor { alertTitle() == "A server task reported an error" && !TaskNotifications.running.value }
        assertPrivate(notification(TaskNotifications.ALERT_ID)!!)
        assertEquals(0L,metrics()["interrupts"].n())
    }
    @Test fun stopMonitoringActionLeavesServerWorkUntouched() {
        val id = enableAndStart(); background()
        val ongoing = notification(TaskNotifications.ONGOING_ID)!!
        ongoing.actions.single { it.title.toString() == "Stop monitoring" }.actionIntent.send()
        waitFor { !TaskNotifications.running.value && notification(TaskNotifications.ONGOING_ID) == null }
        assertTrue(runBlocking { api().apply { connect() }.active().contains(id) })
        assertEquals(0L,metrics()["interrupts"].n())
        call("/test/release")
        waitFor { metrics()["active"].n() == 0L }
        assertNull(notification(TaskNotifications.ALERT_ID))
    }
    @Test fun recreationKeepsOptInAndSecondRunCanBeWatched() {
        val id = enableAndStart()
        ui.activityRule.scenario.recreate()
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        waitFor { vm.state.value.current?.id == id && vm.state.value.taskNotifications && TaskNotifications.running.value }
        call("/test/release")
        waitFor { !vm.state.value.busy && !TaskNotifications.running.value }
        ui.runOnIdle { vm.draft("Second synthetic task in the same conversation"); vm.send() }
        waitFor { vm.state.value.busy && !vm.state.value.sending && TaskNotifications.running.value }
        background(); call("/test/release")
        waitFor { alertTitle() == "A server task finished" && !TaskNotifications.running.value }
        assertEquals(0L,metrics()["interrupts"].n())
    }
    @Test fun profileSwitchStopsOldMonitorWithoutCancellingTask() {
        val id = enableAndStart()
        val unreachable = profile.copy(id = "synthetic-unreachable",url = "http://10.0.2.2:4104")
        ui.runOnIdle { vm.selectProfile(unreachable,true) }
        waitFor { !TaskNotifications.running.value && !vm.state.value.connecting }
        assertTrue(runBlocking { api().apply { connect() }.active().contains(id) })
        call("/test/release")
        waitFor { metrics()["active"].n() == 0L }
        assertNull(notification(TaskNotifications.ALERT_ID))
        assertEquals(0L,metrics()["interrupts"].n())
        ui.runOnIdle { vm.selectProfile(profile) }
        waitFor { vm.state.value.connected && !vm.state.value.loading }
    }
    @Test fun reconnectUsesUnknownOutcomeInsteadOfInventingSuccess() {
        val id = enableAndStart(); val before = background()
        call("/test/drop","seconds" to JsonPrimitive(3))
        call("/test/finish","sessionID" to id.j(),"silent" to JsonPrimitive(true))
        waitFor { alertTitle() == "A server task is no longer running" && !TaskNotifications.running.value }
        assertPrivate(notification(TaskNotifications.ALERT_ID)!!)
        assertEquals(before["messageReads"],metrics()["messageReads"])
        assertEquals(0L,metrics()["interrupts"].n())
    }
    @Test fun androidTimeoutStopsOnlyTheLocalMonitor() {
        // Harness sets data_sync_fgs_timeout_duration=2000 for this method only, then restores it.
        val id = enableAndStart(); background()
        waitFor { !TaskNotifications.running.value && notification(TaskNotifications.ONGOING_ID) == null }
        assertTrue(runBlocking { api().apply { connect() }.active().contains(id) })
        assertEquals(0L,metrics()["interrupts"].n())
        assertNull(notification(TaskNotifications.ALERT_ID))
        call("/test/release")
        waitFor { metrics()["active"].n() == 0L }
    }
}
