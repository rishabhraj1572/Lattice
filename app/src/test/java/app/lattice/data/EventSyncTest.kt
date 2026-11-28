package app.lattice.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class EventSyncTest {
    private fun event(type: String,data: JsonObject = obj(),id: String = "",time: Long = 1,seq: Long = 0) = obj(
        "type" to type.j(),"data" to data,"id" to id.j(),"created" to JsonPrimitive(time),
        "durable" to if(seq > 0) obj("aggregateID" to "ses_a".j(),"seq" to JsonPrimitive(seq)) else null)
    private fun d() = obj("sessionID" to "ses_a".j(),"assistantMessageID" to "msg_a".j(),"ordinal" to JsonPrimitive(0))
    @Test fun inboxAndFileChangesUseStableTargetedMessageIds() {
        val inbox = EventSync.plan(event("session.inbox.delivered",obj("sessionID" to "ses_a".j(),"inboxID" to "msg_user".j())))
        assertEquals(setOf("ses_a" to "msg_user"),inbox.messages); assertTrue(inbox.conversations.isEmpty())
        val files = EventSync.plan(event("message.files.updated",obj("sessionID" to "ses_a".j(),"messageID" to "msg_user".j())))
        assertEquals(inbox,files)
        assertEquals(setOf("ses_a"),EventSync.plan(event("session.inbox.delivered",obj("sessionID" to "ses_a".j()))).conversations)
    }
    @Test fun nestedFormsSessionsAndV1PropertiesResolveOwner() {
        assertEquals(setOf("ses_a"),EventSync.plan(event("form.created",obj("form" to obj("id" to "form_a".j(),"sessionID" to "ses_a".j())))).forms)
        assertEquals(setOf("ses_a"),EventSync.plan(event("session.updated",obj("info" to obj("id" to "ses_a".j())))).sessions)
        val v1 = obj("type" to "message.updated".j(),"properties" to obj("info" to obj("id" to "msg_a".j(),"sessionID" to "ses_a".j())))
        assertEquals(setOf("ses_a" to "msg_a"),EventSync.plan(v1).messages)
    }
    @Test fun tokensNeverScheduleHttpAndTerminalStructuralChangesDo() {
        for(type in listOf("session.text.delta","session.text.ended","session.reasoning.delta","session.tool.progress","session.message.content.updated"))
            assertTrue(type,EventSync.plan(event(type,d())).empty)
        val terminal = EventSync.plan(event("session.execution.failed",d()))
        assertEquals(setOf("ses_a"),terminal.conversations); assertEquals(setOf("ses_a"),terminal.forms); assertTrue(terminal.approvals)
        assertEquals(setOf("ses_a"),EventSync.plan(event("message.removed",d())).conversations)
        assertTrue(EventSync.plan(event("permission.asked")).approvals)
    }
    @Test fun coalescingDeduplicatesWithoutLosingResources() {
        val message = EventSyncPlan(messages = setOf("s" to "m"),sessions = setOf("s"))
        assertEquals(message,message + message)
        val all = message + EventSyncPlan(forms = setOf("s"),approvals = true)
        assertEquals(message.messages,all.messages); assertEquals(setOf("s"),all.forms); assertTrue(all.approvals)
    }
    @Test fun stableUpsertPreservesUiIdentityFilesAndDeterministicOrdering() {
        val old = ChatMessage("m","user",emptyList(),2,clientKey = "local-a",receivedAtNanos = 22)
        val file = Attachment("photo","image/png","data:image/png;base64,YQ==",1)
        val next = old.copy(clientKey = "",receivedAtNanos = 0,files = listOf(file))
        val rows = EventSync.upsert(listOf(old,ChatMessage("a","user",emptyList(),2)),next)
        assertEquals(listOf("a","m"),rows.map { it.id }); assertEquals(2,EventSync.upsert(rows,next).size)
        assertEquals("local-a",rows.last().uiKey); assertEquals(22L,rows.last().receivedAtNanos); assertEquals(listOf(file),rows.last().files)
        assertEquals(rows,EventSync.upsert(rows,next.copy(id = "")))
    }
    @Test fun duplicateAndDurableGapsRequireReconcileNotReplay() {
        val order = EventOrder()
        assertEquals(EventOrder.Decision(true),order.accept(event("session.updated",d(),"one",seq = 1)))
        assertEquals(EventOrder.Decision(false),order.accept(event("session.updated",d(),"one",seq = 1)))
        assertEquals(EventOrder.Decision(true,true),order.accept(event("session.updated",d(),"three",seq = 3)))
        assertEquals(EventOrder.Decision(false,true),order.accept(event("session.updated",d(),"two",seq = 2)))
        order.reset()
        assertFalse(order.accept(event("session.updated",d(),"one",seq = 1)).accept)
        assertEquals(EventOrder.Decision(true),order.accept(event("session.updated",d(),"new",seq = 10)))
    }
    @Test fun tokenClockReorderIsScopedToMessageBlockAndTool() {
        val order = EventOrder()
        assertTrue(order.accept(event("session.text.delta",d(),time = 10)).accept)
        assertEquals(EventOrder.Decision(false,true),order.accept(event("session.text.delta",d(),time = 9)))
        assertTrue(order.accept(event("session.text.delta",JsonObject(d() + ("ordinal" to JsonPrimitive(1))),time = 9)).accept)
        assertTrue(order.accept(event("session.text.delta",d(),time = 10)).accept) // Same-ms chunks are not duplicates.
        order.reset(); assertTrue(order.accept(event("session.text.delta",d(),time = 1)).accept)
    }
    @Test fun boundedIdWindowAndProfileResetAreExplicit() {
        val order = EventOrder()
        repeat(4097) { assertTrue(order.accept(event("noop",id = "e$it")).accept) }
        assertTrue(order.accept(event("noop",id = "e0")).accept)
        assertFalse(order.accept(event("noop",id = "e4096")).accept)
        order.reset(true); assertTrue(order.accept(event("noop",id = "e4096")).accept)
    }
}
