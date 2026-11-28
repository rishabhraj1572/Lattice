package app.lattice.data

import org.junit.Assert.*
import org.junit.Test

class OutgoingMessagesTest {
    private fun user(id: String,text: String = "identical") = ChatMessage(id,"user",listOf(ContentBlock("text",text)),1)
    private fun local(token: String) = OutgoingMessages.local(token,"identical",emptyList(),1)
    @Test fun exactAcknowledgmentKeepsIdentityAndRemovesAnEarlySnapshotDuplicate() {
        val local = local("local-a")
        val assistant = ChatMessage("assistant","assistant",emptyList(),2)
        val visible = listOf(local,user("server-a"),assistant)
        val result = OutgoingMessages.acknowledge(visible,"local-a","server-a")
        assertEquals(listOf("server-a","assistant"),result.map { it.id })
        assertEquals("local-a",result.first().uiKey)
        assertEquals("",result.first().delivery)
    }
    @Test fun identicalTextNeverGuessesIdentity() {
        val result = OutgoingMessages.reconcile(listOf(user("server-a")),listOf(local("local-a")))
        assertEquals(2,result.size)
        assertEquals(setOf("local-a","server-a"),result.map { it.id }.toSet())
    }
    @Test fun inFlightSnapshotDefersUnknownUsersWithoutGuessingTheirIdentity() {
        val previous = user("previous","earlier turn")
        val assistant = ChatMessage("assistant","assistant",emptyList(),2)
        val server = listOf(previous,user("own-server-id"),user("external-id","different external text"),assistant)
        val visible = listOf(previous,local("local-a"),assistant)
        val pending = OutgoingMessages.reconcile(server,visible,setOf("local-a"))
        assertEquals(listOf("previous","local-a","assistant"),pending.map { it.id })
        assertEquals("local-a",pending[1].uiKey)
        val acknowledged = OutgoingMessages.acknowledge(pending,"local-a","own-server-id")
        val final = OutgoingMessages.reconcile(server,acknowledged)
        assertEquals(listOf("previous","own-server-id","external-id","assistant"),final.map { it.id })
        assertEquals("local-a",final[1].uiKey)
        assertEquals("",final[2].clientKey)
    }
    @Test fun uncertainLedgerNeverHidesServerHistoryForManualReview() {
        val uncertain = OutgoingMessages.restore(DeliveryRecord("local-a","s","identical",1))
        val result = OutgoingMessages.reconcile(listOf(user("server-a")),listOf(uncertain))
        assertEquals(2,result.size)
        assertEquals(OutgoingMessages.UNCERTAIN,result.first().delivery)
        assertEquals("server-a",result.last().id)
    }
    @Test fun anotherRequestsGuardDoesNotDeferUserRows() {
        assertEquals(2,OutgoingMessages.reconcile(listOf(user("server-a")),listOf(local("local-a")),setOf("different-token")).size)
    }
    @Test fun repeatedIdenticalSendsRemainDistinctAfterExactAcknowledgments() {
        val visible = listOf(local("local-a"),local("local-b"))
        val acknowledged = OutgoingMessages.acknowledge(OutgoingMessages.acknowledge(visible,"local-a","server-a"),"local-b","server-b")
        val result = OutgoingMessages.reconcile(listOf(user("server-a"),user("server-b")),acknowledged)
        assertEquals(listOf("local-a","local-b"),result.map { it.uiKey })
        assertEquals(2,result.size)
    }
    @Test fun staleSnapshotRetainsPendingTurnAheadOfEarlyAssistant() {
        val previous = user("previous")
        val assistant = ChatMessage("early","assistant",emptyList(),3)
        val result = OutgoingMessages.reconcile(listOf(previous,assistant),listOf(previous,local("local-a"),assistant))
        assertEquals(listOf("previous","local-a","early"),result.map { it.id })
    }
    @Test fun acknowledgedTurnRetainsStableKeyAcrossSnapshots() {
        val acknowledged = OutgoingMessages.acknowledge(listOf(local("local-a")),"local-a","server-a")
        val first = OutgoingMessages.reconcile(listOf(user("server-a")),acknowledged)
        val second = OutgoingMessages.reconcile(listOf(user("server-a")),first)
        assertEquals("local-a",second.single().uiKey)
        assertEquals("",second.single().delivery)
    }
    @Test fun missingAcknowledgedIdDoesNotProveNonDelivery() {
        val acknowledged = OutgoingMessages.acknowledge(listOf(local("local-a")),"local-a","server-a")
        assertEquals(OutgoingMessages.CONFIRMING,OutgoingMessages.reconcile(emptyList(),acknowledged).single().delivery)
    }
    @Test fun recoveryDistinguishesKnownPreSubmissionFromUncertainAndAcknowledged() {
        val record = DeliveryRecord("local-a","session","text",1)
        assertEquals(OutgoingMessages.UNCERTAIN,OutgoingMessages.restore(record).delivery)
        assertEquals(OutgoingMessages.FAILED,OutgoingMessages.restore(record.copy(submissionStarted = false)).delivery)
        assertEquals(OutgoingMessages.CONFIRMING,OutgoingMessages.restore(record.copy(acknowledgedId = "server-a")).delivery)
        assertTrue(OutgoingMessages.restore(record.copy(hadFiles = true)).files.isEmpty())
    }
    @Test fun oldLedgerDefaultsToUncertainNotSafeToRetry() {
        val record = wireJson.decodeFromString<DeliveryRecord>("""{"token":"local-a","sessionId":"s","text":"t","time":1}""")
        assertTrue(record.submissionStarted)
    }
    @Test fun serializationNeverPersistsTransientRenderDiagnostics() {
        val row = local("local-a").copy(receivedAtNanos = 123)
        val json = wireJson.encodeToString(ChatMessage.serializer(),row)
        assertFalse(json.contains("clientKey")); assertFalse(json.contains("receivedAtNanos")); assertFalse(json.contains("delivery"))
    }
}
