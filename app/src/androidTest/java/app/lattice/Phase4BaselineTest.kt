package app.lattice

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Real transport baseline, not a claim about UI presentation or model inference isolation. */
@RunWith(AndroidJUnit4::class)
class Phase4BaselineTest {
    @Test fun boundedDedicatedConversationBaseline() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        org.junit.Assume.assumeTrue("Real baseline requires production UID and explicit opt-in",context.packageName == "app.lattice" &&
            InstrumentationRegistry.getArguments().getString("phase4Real") == "true")
        val label = InstrumentationRegistry.getArguments().getString("phase4Label")?.takeIf { it.matches(Regex("[a-z0-9-]{1,40}")) } ?: "baseline"
        val settings = Settings(context)
        val profile = settings.profiles().single { it.name.equals("My Openwork",true) }
        val api = OpenCodeApi(profile); api.connect()
        val models = Wire.models(api.call("/api/model"),Engine.V2)
        val key = settings.string("model.${LocalCache.scope(profile)}")
        val model = models.find { it.key == key }
        val session = api.create(model,"","",mode = ConversationMode.Chat)
        val dir = File(context.getExternalFilesDir(null),"phase4-$label").apply { mkdirs() }
        val samples = mutableListOf<JsonElement>(); val events = mutableListOf<JsonObject>()
        fun report() = File(dir,"result.json").writeText(obj("kind" to "real-server-emulator-transport-$label".j(),
            "sessionID" to session.id.j(),"model" to (model?.key ?: "${session.providerId}/${session.modelId}").j(),"variant" to session.variant.ifBlank { "server default" }.j(),
            "uiPresentationMeasured" to JsonPrimitive(false),"samples" to JsonArray(samples)).toString())
        report()
        api.rename(session.id,"Lattice Phase 4 $label ${System.currentTimeMillis()}")
        val subscription = launch { api.events().collect { e -> if((e["data"] ?: e["properties"]).o()["sessionID"].s() == session.id) events += e } }
        try {
            repeat(3) { i ->
                val start = System.nanoTime(); val prepared = api.prepareMode(session.id,ConversationMode.Chat); val ready = System.nanoTime()
                val id = api.send(prepared.id,"Reply with exactly P4-${i+1}. Do not use tools.",emptyList(),model,"","")
                val ack = System.nanoTime()
                samples += obj("index" to JsonPrimitive(i+1),"acknowledgedID" to id.j(),"preparationMs" to JsonPrimitive((ready-start)/1e6),
                    "sendToAckMs" to JsonPrimitive((ack-ready)/1e6),"completion" to "not-yet-observed; never replay automatically".j())
                report()
                assertTrue("No acknowledgement ID; delivery may be uncertain",id.isNotBlank())
                val finished = withTimeoutOrNull(90_000) {
                    while(true) {
                        delay(500)
                        val history = api.messages(session.id)
                        val userIndex = history.indexOfFirst { it.id == id }
                        val reply = if(userIndex >= 0) history.drop(userIndex+1).filter { it.role == "assistant" } else emptyList()
                        if(reply.any { it.completedAt > 0 || it.error.isNotBlank() } && session.id !in api.active()) break
                    }
                    true
                } == true
                val history = api.messages(session.id)
                samples[i] = obj("index" to JsonPrimitive(i+1),"acknowledgedID" to id.j(),"preparationMs" to JsonPrimitive((ready-start)/1e6),
                    "sendToAckMs" to JsonPrimitive((ack-ready)/1e6),"totalThroughObservedIdleMs" to JsonPrimitive((System.nanoTime()-start)/1e6),
                    "idleObserved" to JsonPrimitive(finished),"matchingUserNodes" to JsonPrimitive(history.count { it.id == id }),
                    "assistantErrorCount" to JsonPrimitive(history.count { it.error.isNotBlank() }),"eventCount" to JsonPrimitive(events.size))
                report(); assertTrue("Dedicated baseline generation did not reach observed idle; do not retry",finished)
            }
        } finally { subscription.cancelAndJoin(); report() }
    }
}
