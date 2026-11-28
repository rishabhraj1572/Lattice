package app.lattice

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Reads credentials only inside the installed application's keystore/UID. Never exports them. */
@RunWith(AndroidJUnit4::class)
class Phase4ServerAuditTest {
    @Test fun inspectExistingConnectionContractWithoutChangingSettings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val profiles = Settings(context).profiles()
        val matching = profiles.filter { it.name.equals("My Openwork",ignoreCase = true) }
        assertEquals("Exactly one existing My Openwork profile is required; no configuration was changed",1,matching.size)
        val api = OpenCodeApi(matching.single())
        val connection = api.connect()
        val schema = api.call(if(connection.engine == Engine.V2) "/openapi.json" else "/doc",scoped = false)
        // Only the public contract and bounded inventory counts leave the device.
        val report = obj("kind" to "real-server-readonly-contract".j(),"engine" to connection.engine.name.j(),
            "version" to connection.version.j(),"sessionPolicies" to JsonPrimitive(connection.sessionPolicies),
            "profileMatched" to JsonPrimitive(true),"settingsChanged" to JsonPrimitive(false),
            "promptsSubmitted" to JsonPrimitive(0),"existingMessageBodiesRead" to JsonPrimitive(0))
        val output = File(context.getExternalFilesDir(null),"phase4-audit").apply { mkdirs() }
        File(output,"contract.json").writeText(schema.toString())
        File(output,"result.json").writeText(report.toString())
    }
}
