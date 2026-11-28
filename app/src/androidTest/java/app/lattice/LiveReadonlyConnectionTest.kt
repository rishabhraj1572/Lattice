package app.lattice

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Opt-in only. Staged credential is deleted before use; never reads messages or submits prompts. */
@RunWith(AndroidJUnit4::class)
class LiveReadonlyConnectionTest {
    @Test fun androidTransportConnectsAndListsProjectAndConversationInventory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val staged = File(context.filesDir,"live-readonly-profile.json")
        Assume.assumeTrue("No private credential staged; live read-only acceptance not run",staged.isFile)
        val raw = try { staged.readText() } finally { staged.delete() }
        val x = wireJson.parseToJsonElement(raw).o()
        val profile = ServerProfile(id = "live-readonly-${java.util.UUID.randomUUID()}",name = "Read-only acceptance",
            url = x["url"].s(),auth = x["auth"].s(),username = x["username"].s(),secret = x["secret"].s())
        assertTrue("A redeemed HTTPS credential is required",profile.url.startsWith("https://") && !profile.url.contains("/auth/connect/"))
        val api = OpenCodeApi(profile)
        val connection = api.connect()
        val projects = api.call("${connection.prefix}/project",scoped = false).unwrap().a().size
        val sessions = api.sessions().size
        val report = obj("kind" to "genuine-android-readonly".j(),"engine" to connection.engine.name.j(),"version" to connection.version.j(),
            "projectCount" to JsonPrimitive(projects),"sessionInventoryCount" to JsonPrimitive(sessions),"messageBodiesRead" to JsonPrimitive(0),
            "promptsSubmitted" to JsonPrimitive(0),"mutations" to JsonPrimitive(0))
        File(context.filesDir,"live-readonly-result.json").writeText(report.toString())
        assertTrue("The real connection must expose its supported session contract",connection.paths.contains("${connection.prefix}/session"))
    }
}
