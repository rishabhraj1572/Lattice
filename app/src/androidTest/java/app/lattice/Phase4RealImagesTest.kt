package app.lattice

import android.graphics.*
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Opt-in small-image transport/model probe. Not a claim about 100 full-resolution photographs. */
@RunWith(AndroidJUnit4::class)
class Phase4RealImagesTest {
    @Test fun progressiveSmallSyntheticImageRequestsStopOnFirstUnknownOrRejection() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Assume.assumeTrue("Requires production UID and explicit real-image opt-in",context.packageName == "app.lattice" &&
            InstrumentationRegistry.getArguments().getString("phase4Real") == "true" &&
            InstrumentationRegistry.getArguments().getString("phase4Images") == "true")
        val profile = Settings(context).profiles().single { it.name.equals("My Openwork",true) }
        val api = OpenCodeApi(profile); api.connect(); assertTrue(api.connection.clientMessageIds)
        val key = InstrumentationRegistry.getArguments().getString("phase4Model")
            ?: Settings(context).string("model.${LocalCache.scope(profile)}")
        val model = Wire.models(api.call("/api/model"),Engine.V2).find { it.key == key }
        assertNotNull("Explicit phase4Model or a saved advertised model is required; no server-default inference was submitted",model)
        val dir = File(context.getExternalFilesDir(null),"phase4-real-images").apply { mkdirs() }
        val source = File(File(context.cacheDir,"captures").apply { mkdirs() },"phase4-owned-vision-probe.png")
        val bitmap = Bitmap.createBitmap(640,480,Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 48f }
            drawText("LATTICE PHASE 4",45f,120f,paint); drawText("SYNTHETIC IMAGE",45f,220f,paint)
            paint.color = Color.BLUE; drawRect(60f,290f,580f,420f,paint)
        }
        source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }; bitmap.recycle()
        val store = AttachmentStore(context); var file: Attachment? = null
        val samples = mutableListOf<JsonElement>(); val owned = mutableListOf<String>()
        fun report() = File(dir,"result.json").writeText(obj("kind" to "real-server-small-synthetic-image-probe".j(),
            "model" to (model?.key ?: "server default").j(),"variant" to "server default".j(),
            "scope" to "Repeated 640x480 synthetic image; not 100 varied photographs or the 128 MiB limit".j(),
            "ownedSessionIDs" to JsonArray(owned.map(String::j)),"samples" to JsonArray(samples)).toString())
        try {
            file = store.prepare(FileProvider.getUriForFile(context,"${context.packageName}.camera",source))
            for(count in listOf(1,5,10,25,50,100)) {
                samples += obj("count" to JsonPrimitive(count),"state" to "creating; do not replay uncertain creation".j()); report()
                val session = api.create(model,"","",mode = ConversationMode.Chat); owned += session.id; report()
                api.rename(session.id,"Lattice Phase 4 $count-image probe ${System.currentTimeMillis()}")
                api.prepareMode(session.id,ConversationMode.Chat)
                val requested = MessageIds.next()
                val files = List(count) { file!! }; val wire = StreamingPrompt(obj("id" to requested.j(),"text" to "Reply with exactly P4-VISION. Do not use tools.".j()),files) { _,_ -> }
                samples[samples.lastIndex] = obj("count" to JsonPrimitive(count),"sessionID" to session.id.j(),"requestedID" to requested.j(),
                    "wireBytes" to JsonPrimitive(wire.contentLength()),"state" to "submitting; never replay automatically".j()); report()
                val start = System.nanoTime()
                try {
                    val acknowledged = api.send(session.id,"Reply with exactly P4-VISION. Do not use tools.",files,model,"","",messageId = requested)
                    val ack = System.nanoTime(); assertEquals(requested,acknowledged)
                    val history = withTimeout(120_000) {
                        while(true) {
                            delay(600)
                            val rows = api.messages(session.id)
                            if(rows.any { it.role == "assistant" && (it.completedAt > 0 || it.error.isNotBlank()) } && session.id !in api.active()) return@withTimeout rows
                        }
                        @Suppress("UNREACHABLE_CODE") emptyList<ChatMessage>()
                    }
                    val user = history.single { it.id == requested }; val assistant = history.filter { it.role == "assistant" }
                    val success = user.files.size == count && assistant.isNotEmpty() && assistant.none { it.error.isNotBlank() }
                    samples[samples.lastIndex] = obj("count" to JsonPrimitive(count),"sessionID" to session.id.j(),"requestedID" to requested.j(),
                        "wireBytes" to JsonPrimitive(wire.contentLength()),"ackMs" to JsonPrimitive((ack-start)/1e6),
                        "throughObservedIdleMs" to JsonPrimitive((System.nanoTime()-start)/1e6),"serverFileCount" to JsonPrimitive(user.files.size),
                        "assistantErrorCount" to JsonPrimitive(assistant.count { it.error.isNotBlank() }),
                        "expectedSyntheticReply" to JsonPrimitive(assistant.any { it.text.trim() == "P4-VISION" }),"state" to (if(success) "accepted-and-completed" else "backend-or-model-failure; stopped").j())
                    report(); assertTrue("Backend or model did not complete the $count-image probe; stopped without retries",success)
                } catch(x: Exception) {
                    samples += obj("count" to JsonPrimitive(count),"sessionID" to session.id.j(),"state" to "failed-or-unknown; stopped; no retry".j(),
                        "errorClass" to x.javaClass.simpleName.j(),"httpStatus" to (x as? ApiFailure)?.status?.let(::JsonPrimitive))
                    report(); throw x
                }
            }
        } finally { file?.let { store.discard(listOf(it)) }; source.delete(); report() }
    }
}
