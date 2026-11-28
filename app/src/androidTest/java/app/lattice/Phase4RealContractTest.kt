package app.lattice

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Explicitly opted-in production-UID transport tests; writes only dedicated owned sessions.
 * Credentials stay in the target app's keystore. No settings or existing sessions are mutated. */
@RunWith(AndroidJUnit4::class)
class Phase4RealContractTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val output get(): File {
        val label = InstrumentationRegistry.getArguments().getString("phase4Label")?.takeIf { it.matches(Regex("[a-z0-9-]{1,40}")) }
        return File(context.getExternalFilesDir(null),"phase4-real-contract" + (label?.let { "-$it" } ?: "")).apply { mkdirs() }
    }
    private val receipts = mutableListOf<JsonElement>()
    private val owned = mutableSetOf<String>()
    private lateinit var api: OpenCodeApi
    private var model: ModelChoice? = null
    private fun report() = File(output,"contract-result.json").writeText(obj(
        "kind" to "real-server-transport-contract".j(),"ownedSessionIDs" to JsonArray(owned.map(String::j)),
        "uiPresentationMeasured" to JsonPrimitive(false),"receipts" to JsonArray(receipts)).toString())
    private fun receipt(operation: String,session: String,state: String,extra: JsonObject = obj()) {
        receipts += JsonObject(extra + obj("operation" to operation.j(),"sessionID" to session.j(),"state" to state.j()))
        report()
    }
    @Before fun setup() = runBlocking {
        Assume.assumeTrue("Real server tests require -e phase4Real true and the production UID",
            context.packageName == "app.lattice" && InstrumentationRegistry.getArguments().getString("phase4Real") == "true")
        val settings = Settings(context)
        val profiles = settings.profiles().filter { it.name.equals("My Openwork",true) }
        assertEquals("Exactly one existing profile is required",1,profiles.size)
        api = OpenCodeApi(profiles.single()); api.connect()
        assertEquals(Engine.V2,api.connection.engine); assertTrue(api.connection.clientMessageIds)
        val key = InstrumentationRegistry.getArguments().getString("phase4Model")
            ?: settings.string("model.${LocalCache.scope(api.profile)}")
        model = Wire.models(api.call("/api/model"),Engine.V2).find { it.key == key }
        assertNotNull("Explicit phase4Model or a saved advertised model is required; no server-default inference was submitted",model)
    }
    private suspend fun create(label: String): ChatSession {
        receipt("create-$label","","started; uncertain creation must not be replayed")
        val session = api.create(model,"","",mode = ConversationMode.Chat)
        owned += session.id; receipt("create-$label",session.id,"confirmed")
        api.rename(session.id,"Lattice Phase 4 $label ${System.currentTimeMillis()}")
        return session
    }
    private suspend fun send(session: String,text: String,label: String): Pair<String,List<ChatMessage>> {
        require(session in owned)
        val requested = MessageIds.next()
        val start = System.nanoTime(); api.prepareMode(session,ConversationMode.Chat); val ready = System.nanoTime()
        receipt(label,session,"about-to-submit; no automatic replay",obj("requestedID" to requested.j()))
        val acknowledged = api.send(session,text,emptyList(),model,"","",messageId = requested)
        val ack = System.nanoTime()
        receipt(label,session,"acknowledged",obj("requestedID" to requested.j(),"acknowledgedID" to acknowledged.j()))
        assertEquals(requested,acknowledged)
        val history = withTimeout(90_000) {
            while(true) {
                delay(400)
                val rows = api.messages(session); val index = rows.indexOfFirst { it.id == requested }
                val reply = if(index >= 0) rows.drop(index+1).filter { it.role == "assistant" } else emptyList()
                if(reply.any { it.completedAt > 0 || it.error.isNotBlank() } && session !in api.active()) return@withTimeout rows
            }
            @Suppress("UNREACHABLE_CODE") emptyList<ChatMessage>()
        }
        receipt(label,session,"observed-idle",obj("preparationMs" to JsonPrimitive((ready-start)/1e6),
            "sendToAckMs" to JsonPrimitive((ack-ready)/1e6),"throughObservedIdleMs" to JsonPrimitive((System.nanoTime()-start)/1e6),
            "matchingUserNodes" to JsonPrimitive(history.count { it.id == requested }),
            "assistantErrorCount" to JsonPrimitive(history.count { it.error.isNotBlank() })))
        assertEquals(1,history.count { it.id == requested }); assertTrue("Provider returned an error; do not replay",history.none { it.error.isNotBlank() })
        return requested to history
    }
    @Test fun ownedSameSessionReplacementSelectedMessageForkConfigurationAndFreshClient() = runBlocking {
        val settings = Settings(context); val profilesBefore = settings.profiles()
        val scope = LocalCache.scope(api.profile)
        val keys = listOf("session.$scope","draft.$scope.new","model.$scope","variant.$scope","agent.$scope")
        val preferences = keys.associateWith { settings.string(it) }
        try {
            val session = create("mutation-contract")
            val (first,firstRows) = send(session.id,"Reply with exactly P4-ORIGINAL. Do not use tools.","first")
            val (second,secondRows) = send(session.id,"Reply with exactly P4-TAIL. Do not use tools.","second")
            receipt("fork-through-first",session.id,"started; do not replay")
            val branch = api.forkThrough(session.id,first); owned += branch.id; receipt("fork-through-first",branch.id,"confirmed")
            api.rename(branch.id,"Lattice Phase 4 selected-message branch ${System.currentTimeMillis()}")
            val branchRows = api.messages(branch.id)
            assertEquals(session.id,branch.forkSourceId); assertTrue(branchRows.none { it.text.contains("P4-TAIL") })
            assertEquals(1,branchRows.count { it.role == "user" }); assertTrue(branchRows.none { it.role == "assistant" })
            assertEquals(secondRows.map { it.id },api.messages(session.id).map { it.id })
            receipt("fork-through-first",branch.id,"verified-selected-boundary",obj("userNodes" to JsonPrimitive(1),"assistantNodes" to JsonPrimitive(0)))

            require(session.id in owned)
            receipt("edit-revert",session.id,"started; files=false; no automatic replay")
            api.replaceTail(session.id,second,secondRows.last().id)
            val truncated = api.messages(session.id)
            assertEquals(firstRows.map { it.id },truncated.map { it.id })
            receipt("edit-revert",session.id,"verified-same-session-and-prefix")
            val (edited,editedRows) = send(session.id,"Reply with exactly P4-EDITED. Do not use tools.","edited")
            receipt("regenerate-revert",session.id,"started; no automatic replay")
            api.replaceTail(session.id,edited,editedRows.last().id)
            assertEquals(firstRows.map { it.id },api.messages(session.id).map { it.id })
            receipt("regenerate-revert",session.id,"verified-same-session-and-prefix")
            val (regenerated,finalRows) = send(session.id,"Reply with exactly P4-EDITED. Do not use tools.","regenerated")
            assertNotEquals(edited,regenerated)
            assertEquals(listOf("Reply with exactly P4-ORIGINAL. Do not use tools.","Reply with exactly P4-EDITED. Do not use tools."),finalRows.filter { it.role == "user" }.map { it.text })
            assertTrue(finalRows.none { it.isConfiguration })
            val fresh = OpenCodeApi(api.profile); fresh.connect()
            assertEquals(finalRows.map { it.id },fresh.messages(session.id).map { it.id })
            assertEquals(session.id,fresh.session(session.id).id)
            receipt("fresh-client-and-config-silence",session.id,"verified",obj("userNodes" to JsonPrimitive(2),"configurationRowsVisible" to JsonPrimitive(0),
                "model" to (model?.key ?: "server default").j(),"variant" to "server default".j()))
        } finally {
            assertTrue("Saved profiles changed",profilesBefore == settings.profiles())
            assertTrue("Saved selected conversation, draft or model preferences changed",preferences.all { (key,value) -> settings.string(key) == value })
            report()
        }
    }
}
