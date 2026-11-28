package app.lattice

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Read-only follow-up to a partial real run. Never creates, modifies or resends a prompt. */
@RunWith(AndroidJUnit4::class)
class Phase4TransportProbeTest {
    @Test fun compareIdlePooledAndNonReusedConnectionsAndReconcileOwnedMessages() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Assume.assumeTrue(context.packageName == "app.lattice" && InstrumentationRegistry.getArguments().getString("phase4Real") == "true")
        val profile = Settings(context).profiles().single { it.name.equals("My Openwork",true) }
        val output = File(context.getExternalFilesDir(null),"phase4-transport-probe").apply { mkdirs() }
        val rows = mutableListOf<JsonElement>()
        fun report() = File(output,"result.json").writeText(obj("readOnly" to JsonPrimitive(true),"automaticRetries" to JsonPrimitive(false),
            "idleDelayMs" to JsonPrimitive(8_000),"requests" to JsonArray(rows)).toString())
        for(mode in listOf("original-five-minute-pool","short-idle-pool","no-idle-reuse")) {
            val events = mutableListOf<JsonElement>()
            val client = OpenCodeApi.defaultClient.newBuilder().eventListenerFactory {
                object: EventListener() {
                    private fun mark(name: String) { synchronized(events) { events += name.j() } }
                    override fun connectionAcquired(call: Call,connection: okhttp3.Connection) { mark("connectionAcquired") }
                    override fun connectStart(call: Call,address: java.net.InetSocketAddress,proxy: java.net.Proxy) { mark("connectStart") }
                    override fun secureConnectStart(call: Call) { mark("tlsStart") }
                    override fun responseHeadersStart(call: Call) { mark("responseHeadersStart") }
                    override fun responseHeadersEnd(call: Call,response: Response) { mark("responseHeadersEnd:${response.code}") }
                }
            }.apply {
                if(mode == "original-five-minute-pool") connectionPool(ConnectionPool())
                if(mode == "no-idle-reuse") connectionPool(ConnectionPool(0,1,TimeUnit.NANOSECONDS))
            }.build()
            val api = OpenCodeApi(profile,client)
            for(index in 0..2) {
                if(index > 0) delay(8_000)
                synchronized(events) { events.clear() }
                val start = System.nanoTime()
                try {
                    val info = api.call("/api/info",scoped = false)
                    rows += obj("mode" to mode.j(),"index" to JsonPrimitive(index),"route" to "/api/info".j(),
                        "ok" to JsonPrimitive(info.o()["version"].s().startsWith("2.")),"ms" to JsonPrimitive((System.nanoTime()-start)/1e6),
                        "events" to JsonArray(synchronized(events) { events.toList() }))
                } catch(x: IOException) {
                    rows += obj("mode" to mode.j(),"index" to JsonPrimitive(index),"route" to "/api/info".j(),"ok" to JsonPrimitive(false),
                        "errorClass" to x.javaClass.simpleName.j(),"ms" to JsonPrimitive((System.nanoTime()-start)/1e6),
                        "events" to JsonArray(synchronized(events) { events.toList() }))
                }
                report()
            }
            client.connectionPool.evictAll()
        }
        // Only exact IDs already confirmed in this test's dedicated Phase 4 receipts.
        val api = OpenCodeApi(profile,OpenCodeApi.defaultClient.newBuilder().connectionPool(ConnectionPool(0,1,TimeUnit.NANOSECONDS)).build())
        api.connect()
        for((session,message) in listOf("ses_de15ae4f8ffeJDghjn5dsqZ5iZ" to "msg_f4002b8e52644456b67ef1faee59bd53",
            "ses_de15ab7ecffepPEyEK3NEEYOdv" to "msg_21ea54e220015JSrqilWDV4sbA")) {
            val history = api.messages(session)
            rows += obj("operation" to "owned-exact-ID-read-only-reconciliation".j(),"sessionID" to session.j(),"messageID" to message.j(),
                "matchingUserNodes" to JsonPrimitive(history.count { it.id == message }),"userNodes" to JsonPrimitive(history.count { it.role == "user" }))
            report(); assertEquals(1,history.count { it.id == message })
        }
    }
}
