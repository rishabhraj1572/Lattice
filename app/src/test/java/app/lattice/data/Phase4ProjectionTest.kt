package app.lattice.data

import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.Assert.*

class Phase4ProjectionTest {
    private fun message(id: String,role: String = "assistant",attempt: Int = 0,blocks: List<ContentBlock> = emptyList()) =
        ChatMessage(id,role,blocks,time = 100,completedAt = 300,retryAttempt = attempt)
    @Test fun overlappingDuplicateIntervalsAndGapsCountOnce() {
        assertEquals(35L,intervalUnion(listOf(10L to 30L,20L to 40L,10L to 30L,45L to 50L,0L to 9L,90L to 80L)))
    }
    @Test fun toolLoopAndConfigurationDoNotSplitLogicalResponse() {
        val rows = listOf(message("u","user"),message("a1"),message("configuration","model-switched"),message("a2"),message("a2"),message("u2","user"),message("a3"))
        val groups = ResponseActivities.project(rows)
        assertEquals(listOf("a1","a3"),groups.keys.toList())
        assertEquals(listOf("a1","a2"),groups.getValue("a1").messages.map { it.id })
        assertEquals(7,rows.size) // projection never mutates original text/IDs/order
    }
    @Test fun explicitRetriesSeparateButZeroOnContinuationDoesNotRepeatAttempt() {
        val groups = ResponseActivities.project(listOf(message("a"),message("b",attempt = 1),message("c"),message("d",attempt = 1),message("e",attempt = 2)))
        assertEquals(listOf("a","b","e"),groups.keys.toList())
        assertEquals(listOf("b","c","d"),groups.getValue("b").messages.map { it.id })
    }
    @Test fun thinkingDetailsKeepEveryToolStepInOrderWithoutChangingAnswersOrPayloads() {
        val reasoning = ContentBlock("reasoning","Exposed summary",id = "r")
        val tools = (1..6).map { ContentBlock("tool",id = "t$it",name = "shell",input = "input $it",output = "output $it",status = if(it == 3) "error" else "completed") }
        val rows = listOf(message("u","user"),message("a1",blocks = listOf(reasoning,tools.first()))) +
            tools.drop(1).mapIndexed { i,t -> message("a${i+2}",blocks = listOf(t)) } +
            message("answer",blocks = listOf(ContentBlock("text","Unchanged final answer")))
        val before = rows.toList()
        val group = ResponseActivities.project(rows).values.single()
        assertEquals(listOf(reasoning)+tools,group.details)
        assertEquals("Unchanged final answer",group.messages.last().text)
        assertEquals(before,rows)
        assertEquals("output 3",group.details.single { it.status == "error" }.output)
    }
    @Test fun unknownOrOpenReasoningHasNoInventedDuration() {
        val open = ContentBlock("reasoning","exposed",startedAt = 100)
        val closed = open.copy(completedAt = 200)
        assertNull(ResponseActivity("a",listOf(message("a",blocks = listOf(open,closed)))).reasoningMs)
        assertEquals(150L,ResponseActivity("a",listOf(message("a",blocks = listOf(closed,closed.copy(startedAt = 150,completedAt = 250))))).reasoningMs)
    }
    @Test fun metadataCannotBecomeConversationTextAndRetrySurvivesWireRoundTrip() {
        for(type in listOf("model-switched","agent-switched","location-switched")) {
            val row = Wire.message(obj("id" to "config".j(),"type" to type.j(),"model" to obj("id" to "hidden".j())),Engine.V2)
            assertTrue(row.isConfiguration); assertTrue(row.text.isEmpty())
        }
        val row = Wire.message(obj("id" to "a".j(),"type" to "assistant".j(),"retry" to obj("attempt" to JsonPrimitive(2))),Engine.V2)
        assertEquals(2,wireJson.decodeFromString(ChatMessage.serializer(),wireJson.encodeToString(ChatMessage.serializer(),row)).retryAttempt)
    }
    @Test fun requestedIdIsExactIdentityNotAnAcknowledgement() {
        val record = DeliveryRecord("local-a","ses_a","same",1,submissionStarted = true,requestedId = "msg_known")
        val local = OutgoingMessages.restore(record)
        assertEquals("msg_known",local.id); assertEquals(OutgoingMessages.UNCERTAIN,local.delivery)
        val remote = message("msg_known","user").copy(blocks = listOf(ContentBlock("text","same")))
        val merged = OutgoingMessages.reconcile(listOf(remote),listOf(local),setOf(record.token))
        assertEquals(1,merged.size); assertEquals(record.token,merged.single().clientKey); assertEquals("",merged.single().delivery)
        assertEquals("",record.acknowledgedId)
    }
}
