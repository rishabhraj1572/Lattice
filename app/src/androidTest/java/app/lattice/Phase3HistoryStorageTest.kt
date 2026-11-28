package app.lattice

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lattice.data.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Real Room/DataStore with a network-held synthetic snapshot, not a timed race. */
@RunWith(AndroidJUnit4::class)
class Phase3HistoryStorageTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val store = ViewModelStore()
    private lateinit var vm: ChatViewModel
    private lateinit var app: LatticeApplication
    private val profile = ServerProfile(id = "phase3-history-storage-${UUID.randomUUID()}",name = "Phase3 history storage · synthetic",url = "http://10.0.2.2:4103",allowLocalHttp = true)
    private val scope get() = LocalCache.scope(profile)
    private val sessionId = "ses_fixture_000"
    private fun fixture() = OpenCodeApi(profile)
    private fun control(path: String,value: JsonObject = obj()) = runBlocking { fixture().call("/test/$path","POST",value,scoped = false) }
    private fun metrics() = runBlocking { fixture().call("/test/metrics",scoped = false).o() }
    private fun waitFor(check: () -> Boolean) = ui.waitUntil(20_000,check)
    private fun refresh(): Job {
        var job: Job? = null
        ui.runOnIdle { job = vm.refreshNow() }
        return job!!
    }
    @Before fun setup() {
        control("reset")
        ui.setContent { }
        app = ui.activity.application as LatticeApplication
        runBlocking { app.settings.put("cache","true"); app.cache.clear() }
        ui.runOnIdle {
            vm = ViewModelProvider(store,object: ViewModelProvider.Factory {
                override fun <T: ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST")
                    return ChatViewModel(ui.activity.application) as T
                }
            })[ChatViewModel::class.java]
        }
        waitFor { vm.state.value.ready }
        // No live subscription is needed; every tested refresh is explicitly joined.
        ui.runOnIdle { vm.selectProfile(profile,true) }
        waitFor { vm.state.value.connected && !vm.state.value.loading }
        val initial = refresh(); waitFor { initial.isCompleted }
        ui.runOnIdle { vm.openSession(vm.state.value.sessions.single { it.id == sessionId }) }
        waitFor { !vm.state.value.loading && vm.state.value.messages.size == 2 }
        val loaded = refresh(); waitFor { loaded.isCompleted }
        assertEquals(2,runBlocking { app.cache.messages(scope,sessionId) }.size)
        assertTrue(runBlocking { app.cache.sessions(scope) }.isNotEmpty())
        assertNull(vm.state.value.error)
    }
    @After fun cleanup() {
        control("release-snapshot")
        if(::vm.isInitialized) ui.runOnIdle { vm.foreground(false); store.clear() }
        if(::app.isInitialized) runBlocking { app.cache.clear(); app.settings.put("cache","true") }
    }
    @Test fun disabledStorageCannotBeRepopulatedByAnAlreadyInFlightHistorySnapshot() {
        control("config",obj("holdSnapshot" to JsonPrimitive(true)))
        val pending = refresh()
        try {
            waitFor { metrics()["pendingSnapshots"].n() == 1L }
            assertFalse(pending.isCompleted)
            ui.runOnIdle { vm.cacheEnabled(false) }
            waitFor { runBlocking { app.settings.string("cache") } == "false" }
            var cleared: Job? = null
            ui.runOnIdle { cleared = vm.clearCache() }
            waitFor { cleared!!.isCompleted }
            assertTrue(runBlocking { app.cache.messages(scope,sessionId) }.isEmpty())
            assertTrue(runBlocking { app.cache.sessions(scope) }.isEmpty())
            control("release-snapshot")
            waitFor { pending.isCompleted }
            assertNull(vm.state.value.error)
            assertEquals("Disabling disk storage must not erase the currently displayed server history",2,vm.state.value.messages.size)
            assertTrue("A pre-disable history response must not restore durable message text",runBlocking { app.cache.messages(scope,sessionId) }.isEmpty())
            assertTrue(runBlocking { app.cache.sessions(scope) }.isEmpty())
            assertEquals(0L,metrics()["promptRequests"].n())
        } finally { control("release-snapshot") }
    }

    @Test fun disabledStorageRejectsLateSessionAndMessageWritesAcrossProfileScopes() {
        val rows = vm.state.value.sessions
        val messages = vm.state.value.messages
        ui.runOnIdle { vm.cacheEnabled(false) }
        waitFor { runBlocking { app.settings.string("cache") } == "false" }
        var cleared: Job? = null
        ui.runOnIdle { cleared = vm.clearCache() }
        waitFor { cleared!!.isCompleted }
        val otherScope = LocalCache.scope(profile.copy(id = "phase3-other-${UUID.randomUUID()}"))
        runBlocking {
            for(key in listOf(scope,otherScope)) {
                app.cache.sessions(key,rows)
                app.cache.messages(key,sessionId,messages)
                assertTrue(app.cache.sessions(key).isEmpty())
                assertTrue(app.cache.messages(key,sessionId).isEmpty())
            }
        }
        assertEquals(messages,vm.state.value.messages)
        assertEquals(0L,metrics()["promptRequests"].n())
    }

    @Test fun reenablingStorageCachesFreshAuthoritativeHistoryAgain() {
        ui.runOnIdle { vm.cacheEnabled(false) }
        waitFor { runBlocking { app.settings.string("cache") } == "false" }
        var cleared: Job? = null
        ui.runOnIdle { cleared = vm.clearCache() }
        waitFor { cleared!!.isCompleted }
        val disabled = refresh(); waitFor { disabled.isCompleted }
        assertTrue(runBlocking { app.cache.messages(scope,sessionId) }.isEmpty())
        ui.runOnIdle { vm.cacheEnabled(true) }
        waitFor { runBlocking { app.settings.string("cache") } == "true" }
        val enabled = refresh(); waitFor { enabled.isCompleted }
        assertNull(vm.state.value.error)
        assertEquals(vm.state.value.sessions.map { it.id },runBlocking { app.cache.sessions(scope) }.map { it.id })
        assertEquals(vm.state.value.messages.map { it.id },runBlocking { app.cache.messages(scope,sessionId) }.map { it.id })
        assertEquals(2,runBlocking { app.cache.messages(scope,sessionId) }.size)
        assertEquals(0L,metrics()["promptRequests"].n())
    }

    @Test fun clearSerializesAfterAWritingCoroutineThatAlreadyPassedItsStorageCheck() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(app,LatticeDatabase::class.java).build()
        val admitted = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val cache = LocalCache(db) { admitted.complete(Unit); release.await(); true }
        val rows = vm.state.value.messages
        try {
            val writing = async { cache.messages(scope,sessionId,rows) }
            withTimeout(10_000) { admitted.await() }
            val clearing = async(start = CoroutineStart.UNDISPATCHED) { cache.clear() }
            assertFalse("Clear must wait for the already-admitted write, not finish before it",clearing.isCompleted)
            release.complete(Unit)
            withTimeout(10_000) { writing.await(); clearing.await() }
            assertTrue(cache.messages(scope,sessionId).isEmpty())
        } finally { release.complete(Unit); db.close() }
    }
}
