package app.lattice

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** These tests require tools/fixture_server.py at host port 4103. */
@RunWith(AndroidJUnit4::class)
class LatticeUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: ChatViewModel
    // Each test gets a separate cache scope, even though the server fixture resets IDs.
    private val profile = ServerProfile(id = "ui-fixture-${java.util.UUID.randomUUID()}",name = "UI fixture · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private fun fixture() = OpenCodeApi(profile)
    private fun config(vararg fields: Pair<String,JsonElement>) = runBlocking { fixture().call("/test/config","POST",obj(*fields),scoped = false) }
    private fun release(phase: String = "") = runBlocking { fixture().call("/test/release","POST",obj("phase" to phase.j()),scoped = false) }
    private fun holds(vararg phases: String) = JsonArray(phases.map { it.j() })
    @Before fun setup() {
        runBlocking { fixture().call("/test/reset","POST",scoped = false) }
        vm = ViewModelProvider(ui.activity)[ChatViewModel::class.java]
        ui.waitUntil(10_000) { vm.state.value.ready }
        ui.runOnIdle { vm.selectProfile(profile,true); vm.theme("Light") }
        ui.waitUntil(20_000) { vm.state.value.connected && !vm.state.value.loading && !vm.state.value.historyLoading && vm.state.value.sessions.size == 50 }
        assertTrue("History remains paginated",vm.state.value.historyCursor.isNotBlank())
        ui.runOnIdle { vm.newChat() }
    }
    @After fun teardown() { release(); runBlocking { fixture().call("/test/offline","POST",obj("offline" to JsonPrimitive(false)),scoped = false) } }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    private fun waitForPhase(phase: String) = waitFor { runBlocking { fixture().call("/test/metrics",scoped = false).o()["phases"].a().any { it.s() == phase } } }
    private fun open(id: String) { ui.runOnIdle { vm.openSession(vm.state.value.sessions.first { it.id == id }) }; waitFor { vm.state.value.messages.isNotEmpty() && !vm.state.value.loading } }
    private fun models() {
        ui.onNodeWithContentDescription("Add attachments or choose model").performClick()
        ui.onNodeWithText(vm.state.value.model?.name ?: "Server default").performClick()
    }
    private fun controls(check: () -> Unit) {
        ui.onNodeWithContentDescription("Conversation controls").performClick()
        check()
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        ui.waitForIdle()
    }
    private fun shot(name: String,beforeCapture: () -> Unit = {}) {
        // Hide the emulator's floating hardware-keyboard toolbar without pressing Back
        // (Back would also dismiss sheets/drawers when the keyboard is already hidden).
        ui.runOnIdle {
            ui.activity.currentFocus?.clearFocus()
            val input = ui.activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            input.hideSoftInputFromWindow(ui.activity.window.decorView.windowToken,0)
        }
        ui.waitForIdle()
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).waitForIdle()
        // Compose idleness does not wait for system-bar/IME animations in System UI.
        Thread.sleep(500)
        beforeCapture()
        ui.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val dir = (if(output.isNullOrBlank()) File(context.getExternalFilesDir(null),"screenshots") else File(output,"screenshots")).apply { mkdirs() }
        assertTrue(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(File(dir,"$name.png")))
    }
    @Test fun welcomeAndHistorySearch() {
        ui.onNodeWithText("Ask anything").assertIsDisplayed(); shot("01-home-light")
        ui.onNodeWithContentDescription("Open history").performClick(); shot("02-history")
        ui.onNodeWithContentDescription("Search conversations").performClick()
        ui.onNodeWithContentDescription("Search history").performTextInput("Code, tables")
        waitFor { vm.state.value.historyQuery == "Code, tables" && !vm.state.value.historyLoading && vm.state.value.sessions.any { it.title == "Code, tables & streaming" } }
        ui.onNodeWithText("Code, tables & streaming").performClick()
        waitFor { vm.state.value.messages.size == 2 }; shot("03-rich-content")
        ui.onNodeWithContentDescription("Conversation messages").assertIsDisplayed()
    }
    @Test fun dynamicModelAgentAndVariant() {
        models()
        ui.onNodeWithText("Fixture model").performClick()
        models(); ui.onNodeWithText("Variant").performClick()
        ui.onNodeWithText("thoughtful").performClick()
        assertEquals("thoughtful",vm.state.value.variant)
        models(); ui.onNodeWithText("Agent").performClick(); shot("04-agent-picker")
        ui.onNodeWithText("Plan",useUnmergedTree = true).performClick()
        assertEquals("plan",vm.state.value.agent)
    }
    @Test fun streamingSendAndNativeActions() {
        ui.onNodeWithContentDescription("Message input").performTextInput("Synthetic UI test prompt")
        ui.onNodeWithContentDescription("Send message").performClick()
        waitFor { vm.state.value.messages.any { it.role == "assistant" && it.text.contains("ready for testing.") } && !vm.state.value.busy }
        assertEquals(1,vm.state.value.messages.count { it.role == "user" })
        ui.onAllNodesWithContentDescription("Copy message").assertCountEquals(2)
        shot("05-stream-complete")
    }
    @Test fun renameArchiveRestoreAndDelete() {
        open("ses_fixture_000")
        ui.onNodeWithContentDescription("Conversation options").performClick(); ui.onNodeWithText("Rename",useUnmergedTree = true).performClick()
        ui.onNode(hasText("Designing a calmer workspace") and hasSetTextAction()).performTextReplacement("Renamed by native UI test")
        ui.onNodeWithText("Save").performClick(); waitFor { vm.state.value.current?.title == "Renamed by native UI test" }
        ui.onNodeWithContentDescription("Conversation options").performClick(); ui.onNodeWithText("Archive",useUnmergedTree = true).performClick()
        waitFor { vm.state.value.current == null && vm.state.value.sessions.none { it.id == "ses_fixture_000" } }
        ui.onNodeWithContentDescription("Open history").performClick(); ui.onNodeWithText("Archived").performClick()
        waitFor { vm.state.value.sessions.size == 1 }; ui.onNodeWithText("Renamed by native UI test").performClick()
        ui.onNodeWithContentDescription("Conversation options").performClick(); ui.onNodeWithText("Restore conversation",useUnmergedTree = true).performClick()
        waitFor { vm.state.value.current == null }
        ui.runOnIdle { vm.archived(false) }; waitFor { !vm.state.value.historyLoading && vm.state.value.sessions.size == 50 }
        open("ses_fixture_000")
        ui.onNodeWithContentDescription("Conversation options").performClick(); ui.onNodeWithText("Delete",useUnmergedTree = true).performClick()
        ui.onNodeWithText("Delete this conversation?").assertIsDisplayed()
        ui.onNodeWithText("Delete permanently").performClick()
        waitFor { vm.state.value.current == null && vm.state.value.sessions.none { it.id == "ses_fixture_000" } }
    }
    @Test fun permissionAndConditionalForm() {
        // This fixture seeds a pending request independently of server policy.
        // Label it as Chat before opening it; Work allow-policy behavior is tested separately.
        runBlocking { fixture().apply { connect() }.call("/api/session/ses_fixture_003","PATCH",obj(
            "metadata" to ConversationPolicy.metadata(obj(),ConversationMode.Chat),
            "permissions" to ConversationPolicy.rules(ConversationMode.Chat,Engine.V2))) }
        ui.runOnIdle { vm.refreshHistory() }
        waitFor { !vm.state.value.historyLoading && vm.state.value.sessions.any { it.id == "ses_fixture_003" && it.mode == "Chat" && it.policyVerified } }
        open("ses_fixture_003"); waitFor { vm.state.value.forms.isNotEmpty() }
        controls { ui.onNodeWithContentDescription("Chat mode").assertIsSelected() }
        shot("06-approval") {
            assertEquals(ConversationMode.Chat,vm.state.value.mode)
            ui.onNodeWithText("Always allow").assertIsDisplayed()
            ui.onNodeWithText("Deny").assertIsDisplayed()
            ui.onNodeWithText("Once").assertDoesNotExist()
        }
        ui.onNodeWithText("Always allow").performClick(); waitFor { vm.state.value.approvals.isEmpty() }
        ui.onNodeWithText("Allow future matching requests?").assertDoesNotExist()
        ui.onNodeWithText("Plan your next step").performClick()
        ui.onNodeWithContentDescription("Form field goal").performTextInput("Finish the test plan")
        ui.onNodeWithContentDescription("Form field steps").assertDoesNotExist(); shot("07-form")
        ui.onNodeWithText("Submit").performClick(); waitFor { vm.state.value.forms.isEmpty() }
    }
    @Test fun largeConversationAndDarkAppearance() {
        open("ses_fixture_002"); waitFor { vm.state.value.messages.size == 300 }
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(0)
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(299)
        ui.runOnIdle { vm.theme("Dark") }; shot("08-dark-large-history")
        assertEquals(300,vm.state.value.messages.size)
        ui.runOnIdle {
            assertFalse(androidx.core.view.WindowCompat.getInsetsController(ui.activity.window,ui.activity.window.decorView).isAppearanceLightStatusBars)
        }
    }
    @Test fun cachedOfflineRestoreAndReconnect() {
        open("ses_fixture_000"); waitFor { vm.state.value.messages.size == 2 }
        ui.onNodeWithContentDescription("Message input").performTextInput("A locally restored draft")
        val app = ui.activity.application as LatticeApplication
        val scope = LocalCache.scope(profile)
        waitFor { runBlocking { app.settings.string("draft.$scope.ses_fixture_000") == "A locally restored draft" } }
        runBlocking { fixture().call("/test/offline","POST",obj("offline" to JsonPrimitive(true)),scoped = false) }
        ui.runOnIdle { vm.reconnect() }
        waitFor { !vm.state.value.loading && !vm.state.value.connected }
        assertEquals("ses_fixture_000",vm.state.value.current?.id)
        assertEquals(2,vm.state.value.messages.size); assertEquals("A locally restored draft",vm.state.value.draft)
        shot("09-offline-cache")
        runBlocking { fixture().call("/test/offline","POST",obj("offline" to JsonPrimitive(false)),scoped = false) }
        ui.runOnIdle { vm.reconnect() }; waitFor { vm.state.value.connected && !vm.state.value.loading }
        assertEquals(2,vm.state.value.messages.size)
    }
    @Test fun draftSurvivesReconnectAndNavigationBeforeDebounce() {
        open("ses_fixture_000")
        ui.runOnIdle {
            vm.draft("Draft entered immediately before reconnect")
            vm.reconnect()
        }
        waitFor { vm.state.value.connected && !vm.state.value.loading && !vm.state.value.connecting }
        assertEquals("ses_fixture_000",vm.state.value.current?.id)
        assertEquals("Draft entered immediately before reconnect",vm.state.value.draft)
        ui.runOnIdle {
            vm.draft("First conversation's latest draft")
            vm.openSession(vm.state.value.sessions.first { it.id == "ses_fixture_001" })
        }
        waitFor { vm.state.value.current?.id == "ses_fixture_001" && !vm.state.value.loading }
        ui.runOnIdle {
            vm.draft("Second conversation's draft")
            vm.openSession(vm.state.value.sessions.first { it.id == "ses_fixture_000" })
        }
        // Cached messages become readable before asynchronous draft restoration.
        waitFor { !vm.state.value.loading && vm.state.value.draft == "First conversation's latest draft" }
        assertEquals("First conversation's latest draft",vm.state.value.draft)
        open("ses_fixture_001")
        waitFor { vm.state.value.draft == "Second conversation's draft" }
        assertEquals("Second conversation's draft",vm.state.value.draft)
    }
    @Test fun editStagesDraftInSameConversationWithoutChangingHistoryBeforeSend() {
        open("ses_fixture_000")
        ui.onNodeWithContentDescription("Edit message").performClick()
        ui.onNodeWithText("Edit draft").performClick()
        waitFor { vm.state.value.replacement != null && vm.state.value.draft.isNotBlank() }
        assertEquals("ses_fixture_000",vm.state.value.current?.id)
        assertEquals("Help me sketch a focused Android workspace.",vm.state.value.draft)
        assertEquals(2,vm.state.value.messages.size)
        val original = runBlocking { fixture().apply { connect() }.messages("ses_fixture_000") }
        assertEquals(2,original.size)
    }
    @Test fun deletionFromAnotherClientReconcilesWithoutGoingOffline() {
        open("ses_fixture_000")
        runBlocking { fixture().apply { connect() }.delete("ses_fixture_000") }
        waitFor { vm.state.value.current == null && vm.state.value.sessions.none { it.id == "ses_fixture_000" } }
        assertTrue(vm.state.value.connected)
        ui.onNodeWithText("Got it").performClick()
        ui.onNodeWithText("Ask anything").assertIsDisplayed()
    }
    @Test fun tcpInterruptionAutomaticallyRecoversMissedEventsWithoutDuplicates() {
        open("ses_fixture_000")
        // Real socket shutdown, followed by refused HTTP/SSE connections, not HTTP 503.
        runBlocking { fixture().call("/test/drop","POST",obj("seconds" to JsonPrimitive(4)),scoped = false) }
        waitFor { !vm.state.value.connected }
        runBlocking { fixture().call("/test/mutate","POST",obj("sessionID" to "ses_fixture_000".j()),scoped = false) }
        waitFor { vm.state.value.connected && vm.state.value.current?.title == "Changed while disconnected" && vm.state.value.messages.size == 4 }
        val messages = vm.state.value.messages
        assertEquals(4,messages.map { it.id }.toSet().size)
        assertEquals(1,messages.count { it.text == "Recovered authoritative answer; no replay required." })
        assertNull(vm.state.value.error)
        shot("10-tcp-recovered")
    }
    @Test fun chatAndWorkPoliciesAreVerifiedAndCommandsCannotBypassChat() {
        config("holdPhases" to holds("start"))
        assertTrue(vm.state.value.connection?.sessionPolicies == true)
        ui.onNodeWithContentDescription("Chat mode").assertIsSelected()
        ui.runOnIdle { vm.command("synthetic-command","") }
        waitFor { vm.state.value.error?.contains("Commands require Work") == true }
        assertNull(vm.state.value.current)
        ui.runOnIdle { vm.dismissError(); vm.draft("Synthetic Chat policy test"); vm.send() }
        waitFor { vm.state.value.current?.policyVerified == true && vm.state.value.busy }
        waitForPhase("start")
        val chatId = vm.state.value.current!!.id
        controls { ui.onNodeWithContentDescription("Work mode").assertIsNotEnabled() }
        ui.runOnIdle { vm.selectMode(ConversationMode.Work) }
        assertEquals(ConversationMode.Chat,vm.state.value.mode)
        ui.runOnIdle { vm.dismissError() }
        release("start")
        waitFor { !vm.state.value.busy && vm.state.value.messages.any { it.role == "assistant" && it.text.contains("ready for testing.") } }
        config("holdPhases" to holds())
        controls { ui.onNodeWithContentDescription("Work mode").performClick() }
        ui.runOnIdle { vm.draft("Synthetic Work policy test"); vm.send() }
        waitFor { vm.state.value.current?.mode == "Work" && vm.state.value.current?.policyVerified == true && !vm.state.value.sending }
        val raw = runBlocking { fixture().call("/api/session/$chatId").unwrap().o() }
        assertEquals(ConversationPolicy.rules(ConversationMode.Work,Engine.V2),raw["permissions"])
        shot("11-work-mode-verified")
    }
    @Test fun navigationDoesNotCancelServerTaskOrOverwriteNewDraft() {
        ui.runOnIdle { vm.draft("Synthetic navigation task"); vm.send() }
        waitFor { vm.state.value.current != null && vm.state.value.busy }
        val running = vm.state.value.current!!
        ui.runOnIdle { vm.newChat(); vm.draft("Keep this separate draft") }
        waitFor { running.id !in vm.state.value.activeSessions }
        assertNull(vm.state.value.current); assertEquals("Keep this separate draft",vm.state.value.draft)
        ui.runOnIdle { vm.openSession(running) }
        waitFor { vm.state.value.messages.any { it.role == "assistant" && it.text.contains("ready for testing.") } }
        assertFalse(vm.state.value.busy)
        assertEquals(1,vm.state.value.messages.count { it.role == "user" })
    }
    @Test fun conversationPreferencesRestoreAndFollowBranches() {
        open("ses_fixture_000")
        val model = vm.state.value.discovery.models.single()
        ui.runOnIdle { vm.selectModel(model); vm.selectVariant("thoughtful"); vm.selectMode(ConversationMode.Chat) }
        open("ses_fixture_001")
        ui.runOnIdle { vm.selectVariant("fast"); vm.selectMode(ConversationMode.Work) }
        open("ses_fixture_000")
        waitFor { vm.state.value.mode == ConversationMode.Chat && vm.state.value.variant == "thoughtful" }
        assertEquals(model.key,vm.state.value.model?.key)
        ui.runOnIdle { vm.fork(vm.state.value.current!!) }
        waitFor { vm.state.value.current?.forkSourceId == "ses_fixture_000" && !vm.state.value.loading && vm.state.value.variant == "thoughtful" }
        assertEquals(ConversationMode.Chat,vm.state.value.mode)
    }
    @Test fun chatApprovalCanBeRememberedFromAnotherScreen() {
        val api = fixture().apply { runBlocking { connect() } }
        runBlocking { api.call("/api/session/ses_fixture_003","PATCH",obj("metadata" to ConversationPolicy.metadata(obj(),ConversationMode.Chat),"permissions" to ConversationPolicy.rules(ConversationMode.Chat,Engine.V2))) }
        val approval = vm.state.value.approvals.single { it.sessionId == "ses_fixture_003" }
        ui.runOnIdle { vm.approve(approval,"once") }
        waitFor { vm.state.value.approvals.none { it.id == approval.id } }
        assertFalse(runBlocking { api.approvals().any { it.id == approval.id } })
        assertNull(vm.state.value.error)
    }
    @Test fun toolCatalogsStayHiddenInLiveOutputAndReloadedHistoryInBothModes() {
        open("ses_fixture_000")
        val sid = vm.state.value.current!!.id
        for(mode in ConversationMode.entries) {
            ui.runOnIdle { vm.selectMode(mode) }
            val mid = "msg_catalog_${mode.name}"
            var raw = ""
            for(delta in listOf("Visible answer in ${mode.name}.\n\n# Co","de Mo","de\n\nCode Mode tools (call only inside execute)\n","- tools.automation.create({ name: string })")) {
                raw += delta
                val event = obj("id" to java.util.UUID.randomUUID().toString().j(),"type" to "session.text.delta".j(),"data" to obj(
                    "sessionID" to sid.j(),"assistantMessageID" to mid.j(),"ordinal" to JsonPrimitive(0),"delta" to delta.j()))
                runBlocking { fixture().call("/test/update","POST",obj("sessionID" to sid.j(),"events" to JsonArray(listOf(event))),scoped = false) }
                waitFor { vm.state.value.messages.any { it.id == mid && it.blocks.singleOrNull()?.text == raw } }
                ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(vm.state.value.messages.size)
                ui.onNodeWithText("Visible answer in ${mode.name}.").assertIsDisplayed()
                ui.onAllNodesWithText("Code Mode",substring = true).assertCountEquals(0)
                ui.onAllNodesWithText("tools.automation",substring = true).assertCountEquals(0)
                assertEquals("Visible answer in ${mode.name}.",vm.state.value.messages.single { it.id == mid }.text)
            }
            // Keep the fixture server's timeline instead of mixing host and emulator clocks.
            val startedAt = vm.state.value.messages.single { it.id == mid }.time
            val message = obj("id" to mid.j(),"type" to "assistant".j(),"time" to obj("created" to JsonPrimitive(startedAt),"completed" to JsonPrimitive(startedAt + 1)),
                "content" to JsonArray(listOf(obj("type" to "text".j(),"text" to raw.j()))))
            runBlocking { fixture().call("/test/update","POST",obj("sessionID" to sid.j(),"message" to message),scoped = false) }
            ui.runOnIdle { vm.reconnect() }
            waitFor { vm.state.value.connected && !vm.state.value.loading && vm.state.value.messages.any { it.id == mid && it.completedAt > 0 } }
            assertEquals(raw,vm.state.value.messages.single { it.id == mid }.blocks.single().text)
            assertEquals("Visible answer in ${mode.name}.",vm.state.value.messages.single { it.id == mid }.text)
            ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(vm.state.value.messages.indexOfFirst { it.id == mid })
            ui.onNodeWithText("Visible answer in ${mode.name}.").assertIsDisplayed()
            ui.onAllNodesWithText("Code Mode",substring = true).assertCountEquals(0)
            ui.onAllNodesWithText("tools.automation",substring = true).assertCountEquals(0)
            shot("18-catalog-hidden-${mode.name.lowercase()}") {
                ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(vm.state.value.messages.indexOfFirst { it.id == mid })
                ui.onNodeWithText("Visible answer in ${mode.name}.").assertIsDisplayed()
                ui.onAllNodesWithText("Code Mode",substring = true).assertCountEquals(0)
                ui.onAllNodesWithText("tools.automation",substring = true).assertCountEquals(0)
            }
        }
    }
    @Test fun highRateStreamingIgnoresRacingSnapshotAndUsesExactFinalServerText() {
        config("scenario" to "high-rate".j(),"correction" to JsonPrimitive(true),"holdPhases" to holds("final"),"delaySnapshotMs" to JsonPrimitive(900))
        ui.runOnIdle { vm.draft("Synthetic high-rate snapshot race"); vm.send() }
        waitFor { vm.state.value.messages.any { it.text.endsWith("FINAL SERVER LINE · complete.\n") } }
        val metrics = runBlocking { fixture().call("/test/metrics",scoped = false).o() }
        assertTrue("No per-delta conversation polling: $metrics",metrics["activeMessageReads"].n() <= 5)
        assertTrue(metrics["events"].n() > 1000)
        release("final")
        waitFor { !vm.state.value.busy && vm.state.value.messages.any { it.text.endsWith("Authoritative correction: final server text wins.\n") } }
        val id = vm.state.value.current!!.id
        val server = runBlocking { fixture().apply { connect() }.messages(id) }
        assertEquals(server.map { it.id to it.text },vm.state.value.messages.map { it.id to it.text })
        assertFalse(vm.state.value.messages.any { it.text.contains("SHOULD NOT APPEAR") })
        assertEquals(1,vm.state.value.messages.count { it.role == "user" })
        // The response is taller than the viewport; make the asserted correction visible
        // before capturing visual evidence rather than photographing its middle.
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(vm.state.value.messages.size)
        ui.onNodeWithText("Authoritative correction: final server text wins.").assertIsDisplayed()
        shot("12-exact-final-long-stream")
    }
    @Test fun exposedThinkingAndToolProgressAreCollapsedTruthfulAndRestored() {
        config("scenario" to "activity".j(),"holdPhases" to holds("reasoning","tool"))
        ui.runOnIdle { vm.selectMode(ConversationMode.Work); vm.draft("Synthetic activity lifecycle"); vm.send() }
        waitFor { vm.state.value.messages.any { m -> m.blocks.any { it.type == "reasoning" && it.text.contains("not hidden reasoning.") } } }
        ui.onNodeWithText("Processing…").assertIsDisplayed()
        ui.onAllNodesWithContentDescription("Response activity details").assertCountEquals(1)
        assertEquals(ConversationMode.Work,vm.state.value.mode)
        controls { ui.onNodeWithContentDescription("Work mode").assertIsSelected() }
        ui.onAllNodesWithText("elapsed",substring = true).assertCountEquals(0)
        ui.onNodeWithText("Provider-exposed summary").assertDoesNotExist()
        ui.onNodeWithContentDescription("Response activity details").performClick()
        ui.onNodeWithText("Provider-exposed summary").assertIsDisplayed()
        shot("13-thinking-expanded")
        ui.onNodeWithContentDescription("Response activity details").performClick()
        release("reasoning")
        waitFor { vm.state.value.messages.any { m -> m.blocks.any { it.type == "tool" && it.status == "running" } } }
        ui.onNodeWithContentDescription("Show tool details").performClick()
        ui.onNodeWithText("Reading synthetic fixture",substring = true).assertIsDisplayed()
        controls { ui.onNodeWithContentDescription("Work mode").assertIsSelected() }
        shot("14-tool-running")
        release("tool")
        waitFor { !vm.state.value.busy && vm.state.value.messages.any { it.text.contains("ready for testing.") } }
        val id = vm.state.value.current!!.id
        val server = runBlocking { fixture().apply { connect() }.messages(id) }.last()
        val blocks = vm.state.value.messages.last().blocks
        assertEquals(listOf("reasoning","tool","text"),blocks.map { it.type })
        // Text start/end event times may be absent from history. Only reasoning/tools
        // display duration labels; compare their exact server-persisted timestamps.
        val timedTypes = setOf("reasoning","tool")
        assertEquals(server.blocks.filter { it.type in timedTypes }.map { it.startedAt to it.completedAt },
            blocks.filter { it.type in timedTypes }.map { it.startedAt to it.completedAt })
        assertTrue(blocks.first().durationMs!! > 0)
        assertEquals("error",blocks[1].status)
        assertEquals("Synthetic tool failure; no real file was read.",blocks[1].output)
        shot("15-activity-complete")
        ui.runOnIdle { vm.reconnect() }
        waitFor { vm.state.value.connected && !vm.state.value.loading && vm.state.value.messages.lastOrNull()?.blocks?.any { it.type == "tool" && it.status == "error" } == true }
        assertEquals(server.blocks.map { it.durationMs },vm.state.value.messages.last().blocks.map { it.durationMs })
    }
    @Test fun scrollingUpStopsFollowingAndJumpToLatestFindsTallResponseEnd() {
        config("scenario" to "long".j(),"holdPhases" to holds("text"))
        val prompt = "Synthetic scroll anchoring prompt"
        ui.runOnIdle { vm.draft(prompt); vm.send() }
        waitForPhase("text")
        ui.onNodeWithContentDescription("Conversation messages").performTouchInput { swipeDown() }
        ui.onNodeWithContentDescription("Conversation messages").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Reading earlier messages"))
        ui.onNodeWithContentDescription("Conversation messages").performScrollToIndex(0)
        ui.onNodeWithText(prompt).assertIsDisplayed()
        ui.onNodeWithContentDescription("Jump to latest").assertIsDisplayed()
        release("text")
        waitFor { !vm.state.value.busy && vm.state.value.messages.any { it.text.endsWith("FINAL SERVER LINE · complete.\n") } }
        ui.onNodeWithText(prompt).assertIsDisplayed()
        ui.onNodeWithContentDescription("Jump to latest").performClick()
        ui.onNodeWithText("FINAL SERVER LINE · complete.").assertIsDisplayed()
        shot("16-jump-to-latest")
    }
    @Test fun cancellingHeldStreamStopsPromptlyWithoutCancellingOtherConversations() {
        config("scenario" to "long".j(),"holdPhases" to holds("text"))
        ui.runOnIdle { vm.draft("Synthetic cancellation prompt"); vm.send() }
        waitForPhase("text")
        val before = android.os.SystemClock.elapsedRealtime()
        ui.runOnIdle { vm.stop() }
        waitFor { !vm.state.value.busy && vm.state.value.activeSessions.isEmpty() }
        assertTrue("Cancellation should finish within 2 s",android.os.SystemClock.elapsedRealtime() - before < 2000)
        assertTrue(vm.state.value.connected)
        assertEquals(241,runBlocking { fixture().apply { connect() }.sessions().size })
    }
}
