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

/** Read-only reconciliation of the recorded uncertain cycle-14 fork, never another POST. */
@RunWith(AndroidJUnit4::class)
class Phase4ForkReadTest {
    @Test fun reconcileRecordedOwnedForkWithoutReplaying() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Assume.assumeTrue(context.packageName == "app.lattice" && InstrumentationRegistry.getArguments().getString("phase4Real") == "true")
        val api = OpenCodeApi(Settings(context).profiles().single { it.name.equals("My Openwork",true) }); api.connect()
        val source = "ses_de1431cbbffexG1hswUEQZllHY"
        val original = api.messages(source)
        val candidates = mutableListOf<JsonElement>(); var cursor = ""
        do {
            val page = api.call("/api/session",scoped = false,query = mapOf("search" to "Lattice Phase 4 mutation-contract","limit" to "100") +
                if(cursor.isBlank()) emptyMap() else mapOf("cursor" to cursor))
            candidates += page.unwrap().a().filter { it.o()["fork"].o()["sessionID"].s() == source || it.o()["parentID"].s() == source }
            cursor = page.o()["cursor"].o()["next"].s()
        } while(cursor.isNotBlank())
        val result = candidates.map { raw ->
            val x = raw.o(); val id = x["id"].s(); val rows = api.messages(id)
            obj("id" to id.j(),"parentIDPresent" to JsonPrimitive(x.containsKey("parentID")),"fork" to x["fork"],
                "userNodes" to JsonPrimitive(rows.count { it.role == "user" }),"assistantNodes" to JsonPrimitive(rows.count { it.role == "assistant" }),
                "tailPresent" to JsonPrimitive(rows.any { it.text.contains("P4-TAIL") }))
        }
        val dir = File(context.getExternalFilesDir(null),"phase4-fork-read").apply { mkdirs() }
        File(dir,"result.json").writeText(obj("readOnly" to JsonPrimitive(true),"source" to source.j(),"sourceMessageIDs" to JsonArray(original.map { it.id.j() }),
            "branches" to JsonArray(result)).toString())
        assertEquals("Do not recreate an uncertain fork",1,candidates.size)
        assertEquals(1,result.single()["userNodes"].n()); assertEquals(0,result.single()["assistantNodes"].n())
        assertFalse(result.single()["tailPresent"].b())
        val normalized = api.session(candidates.single().o()["id"].s())
        assertEquals(source,normalized.forkSourceId); assertEquals("",normalized.parentId)
    }
}
