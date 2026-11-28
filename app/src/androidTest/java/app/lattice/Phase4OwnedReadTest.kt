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

/** Read only the dedicated Phase 4 session recorded by cycle 9; no resubmission. */
@RunWith(AndroidJUnit4::class)
class Phase4OwnedReadTest {
    @Test fun inspectAcknowledgedAttemptOrderingWithoutReplaying() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Assume.assumeTrue(context.packageName == "app.lattice" && InstrumentationRegistry.getArguments().getString("phase4Real") == "true")
        val profile = Settings(context).profiles().single { it.name.equals("My Openwork",true) }
        val api = OpenCodeApi(profile); api.connect()
        val id = "ses_de155b5ccffeJZjbMonta1i9lF"
        val rows = api.messages(id)
        val dir = File(context.getExternalFilesDir(null),"phase4-owned-read").apply { mkdirs() }
        File(dir,"result.json").writeText(obj("readOnly" to JsonPrimitive(true),"sessionID" to id.j(),"active" to JsonPrimitive(id in api.active()),
            "messages" to JsonArray(rows.map { obj("id" to it.id.j(),"role" to it.role.j(),"completedAt" to JsonPrimitive(it.completedAt),
                "errorPresent" to JsonPrimitive(it.error.isNotBlank()),"configuration" to JsonPrimitive(it.isConfiguration),"textChars" to JsonPrimitive(it.text.length)) })).toString())
        assertEquals(1,rows.count { it.id == "msg_771bab003745410185f700007bccafa8" })
    }
}
