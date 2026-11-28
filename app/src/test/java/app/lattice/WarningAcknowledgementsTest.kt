package app.lattice

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.lattice.data.*
import java.io.File
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder

class WarningAcknowledgementsTest {
    @get:Rule val folder = TemporaryFolder()
    @Test fun acknowledgementSurvivesStoreReopenAndContentClearingWithoutUsingAppPreferences() = runBlocking {
        val file = File(folder.root,"synthetic.preferences_pb")
        suspend fun withStore(block: suspend (Settings) -> Unit) {
            val job = SupervisorJob()
            val settings = Settings(PreferenceDataStoreFactory.create(scope = CoroutineScope(job+Dispatchers.IO),produceFile = { file }))
            try { block(settings) } finally { job.cancelAndJoin() }
        }
        withStore { settings ->
            assertEquals("",settings.string(WarningAcknowledgements.attachments))
            settings.put(WarningAcknowledgements.attachments,"true")
            settings.put(WarningAcknowledgements.dictation,"true")
            settings.put("draft.synthetic","Private synthetic draft")
            settings.clearDrafts(); settings.clearDeliveryText()
        }
        withStore { settings ->
            assertEquals("true",settings.string(WarningAcknowledgements.attachments))
            assertEquals("true",settings.string(WarningAcknowledgements.dictation))
            assertEquals("",settings.string("draft.synthetic"))
            assertTrue(settings.profiles().isEmpty())
        }
    }
    @Test fun forgettingConnectionClearsConversationButKeepsAcknowledgementsAndLocalPreferences() {
        val state = ChatState(profile = ServerProfile(id = "synthetic"),messages = listOf(ChatMessage("m","user",emptyList())),
            draft = "Synthetic draft",attachmentWarningAcknowledged = true,dictationWarningAcknowledged = true,
            theme = "Dark",textSize = "Large",draftRevision = 5)
        val reset = state.withoutConnection(emptyList())
        assertTrue(reset.attachmentWarningAcknowledged); assertTrue(reset.dictationWarningAcknowledged)
        assertEquals("Dark",reset.theme); assertEquals("Large",reset.textSize); assertEquals(6L,reset.draftRevision)
        assertNull(reset.profile); assertTrue(reset.messages.isEmpty()); assertEquals("",reset.draft)
    }
}
