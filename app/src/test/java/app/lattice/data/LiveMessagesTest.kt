package app.lattice.data

import app.lattice.ui.IncrementalMarkdown
import app.lattice.ui.markdownBlocks
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class LiveMessagesTest {
    private fun event(type: String,time: Long = 1000,vararg fields: Pair<String,JsonElement>) = obj("type" to type.j(),"created" to JsonPrimitive(time),
        "data" to obj("sessionID" to "s".j(),"assistantMessageID" to "m".j(),"ordinal" to JsonPrimitive(0),*fields))
    private fun reduce(vararg e: JsonObject) = LiveMessages.reduce(emptyList(),e.toList(),"s")
    @Test fun terminalTextReplacesPartialAndRejectsLateDelta() {
        val messages = reduce(event("session.text.started"),event("session.text.delta",1100,"delta" to "partial".j()),
            event("session.text.ended",1500,"text" to "Exact final server text.\n".j()),event("session.text.delta",1600,"delta" to "duplicate".j()))
        assertEquals("Exact final server text.\n",messages.single().text)
        assertEquals(500L,messages.single().blocks.single().durationMs)
    }
    @Test fun orderedBatchMatchesIndividualEventsAndPreservesUnicode() {
        val events = listOf(event("session.text.started")) + "👩🏽‍💻 café\n\n**Complete**".map { event("session.text.delta",1100,"delta" to it.toString().j()) }
        val batched = LiveMessages.reduce(emptyList(),events,"s")
        assertEquals(events.fold(emptyList<ChatMessage>()) { m,e -> LiveMessages.reduce(m,listOf(e),"s") },batched)
        assertEquals("👩🏽‍💻 café\n\n**Complete**",batched.single().text)
    }
    @Test fun otherSessionsAndMalformedOrdinalsAreIgnored() {
        assertTrue(LiveMessages.reduce(emptyList(),listOf(event("session.text.delta",1100,"delta" to "private".j())),"other").isEmpty())
        assertTrue(reduce(event("session.text.delta",1100,"ordinal" to JsonPrimitive(999999),"delta" to "invalid".j())).all { it.blocks.isEmpty() })
    }
    @Test fun reasoningTimesUseOnlyServerTimestampsAndMissingTimeStaysUnknown() {
        val b = reduce(event("session.reasoning.started",1000),event("session.reasoning.delta",1100,"delta" to "Provider summary".j()),
            event("session.reasoning.ended",2600,"text" to "Provider summary, complete.".j())).single().blocks.single()
        assertEquals(1600L,b.durationMs)
        assertNull(reduce(event("session.reasoning.delta",1100,"delta" to "summary".j())).single().blocks.single().durationMs)
        assertNull(ContentBlock("reasoning",startedAt = 2000,completedAt = 1000).durationMs)
    }
    @Test fun toolLifecycleKeepsInputOutputProgressAndErrors() {
        val events = listOf(event("session.tool.input.started",1000,"id" to "t".j(),"name" to "read".j()),
            event("session.tool.called",1200,"id" to "t".j(),"input" to obj("path" to "/synthetic".j())),
            event("session.tool.progress",1400,"id" to "t".j(),"metadata" to obj("title" to "Reading synthetic file".j())),
            event("session.tool.failed",2200,"id" to "t".j(),"error" to obj("message" to "Synthetic failure".j())))
        val b = LiveMessages.reduce(emptyList(),events,"s").single().blocks.single()
        assertEquals("error",b.status); assertEquals("Synthetic failure",b.output); assertEquals("read",b.name)
        assertEquals(1000L,b.durationMs); assertEquals("Reading synthetic file",b.progress)
    }
    @Test fun contentUpdateIsAuthoritativeAndNativePayloadsAreNotDecoded() {
        val raw = obj("type" to "reasoning".j(),"text" to "Exposed summary only".j(),"native" to obj("secret" to "not-for-display".j()),
            "time" to obj("created" to JsonPrimitive(1000),"completed" to JsonPrimitive(2000)))
        val b = reduce(event("session.reasoning.delta",1100,"delta" to "stale".j()),event("session.message.content.updated",2100,"content" to JsonArray(listOf(raw)))).single().blocks.single()
        assertEquals("Exposed summary only",b.text); assertEquals(1000L,b.durationMs)
        assertFalse(b.toString().contains("not-for-display"))
    }
    @Test fun lateDeltaCannotChangeAnAuthoritativeContentSnapshot() {
        val result = reduce(event("session.message.content.updated",2100,"content" to JsonArray(listOf(obj("type" to "text".j(),"text" to "Final".j())))),
            event("session.text.delta",2200,"delta" to "duplicate".j()))
        assertEquals("Final",result.single().text)
    }
    @Test fun racingSnapshotAddsUserWithoutRollingLiveAssistantBack() {
        val live = reduce(event("session.text.delta",1100,"delta" to "Newest live content".j()))
        val snapshot = listOf(ChatMessage("u","user",listOf(ContentBlock("text","Prompt"))),ChatMessage("m","assistant",listOf(ContentBlock("text","Old snapshot"))))
        val result = LiveMessages.reconcile(snapshot,live,setOf("m"),active = true)
        assertEquals(listOf("u","m"),result.map { it.id }); assertEquals("Newest live content",result.last().text)
        assertEquals(snapshot,LiveMessages.reconcile(snapshot,result,emptySet(),active = false))
    }
    @Test fun reconnectMidBlockDoesNotAppendAmbiguousDeltasToSnapshot() {
        val snapshot = listOf(ChatMessage("m","assistant",listOf(ContentBlock("text","Repeated repeated"))))
        val restored = LiveMessages.reconcile(snapshot,emptyList(),emptySet(),active = true)
        val result = LiveMessages.reduce(restored,listOf(event("session.text.delta",1100,"delta" to " repeated".j())),"s")
        assertEquals("Repeated repeated",result.single().text)
        assertTrue(result.single().blocks.single().resyncing)
        val ended = LiveMessages.reduce(result,listOf(event("session.text.ended",1500,"text" to "Repeated repeated repeated".j())),"s")
        assertEquals("Repeated repeated repeated",ended.single().text)
        assertFalse(ended.single().blocks.single().resyncing)
    }
    @Test fun wirePersistsTimingAndDefaultsRemainCacheCompatible() {
        val raw = wireJson.parseToJsonElement("""{"id":"m","type":"assistant","time":{"created":1000,"completed":5000},"content":[{"type":"reasoning","text":"summary","time":{"created":1100,"completed":2300}},{"type":"tool","id":"t","name":"read","time":{"created":2400,"ran":2500,"completed":4000},"state":{"status":"completed","input":{},"content":[{"type":"text","text":"done"}]}}]}""")
        val m = Wire.message(raw,Engine.V2)
        assertEquals(5000L,m.completedAt); assertEquals(1200L,m.blocks[0].durationMs); assertEquals(1500L,m.blocks[1].durationMs)
        assertEquals(m,wireJson.decodeFromString(ChatMessage.serializer(),wireJson.encodeToString(ChatMessage.serializer(),m)))
        assertEquals(0L,wireJson.decodeFromString(ContentBlock.serializer(),"""{"type":"reasoning","text":"old cache"}""").startedAt)
    }
    @Test fun incrementalMarkdownMatchesFullParsingAcrossEveryCharacterBoundary() {
        val documents = listOf("Hello **world**.\n\n# Heading\n\nParagraph\n", "Before\n\n```kotlin\nval x = 1\n\nval y = 2\n```\n\nAfter", "| A | B |\n| --- | --- |\n| 1 | 2 |\n\nDone", "One\n\n\n\nTwo\n\n")
        for(text in documents) {
            val parser = IncrementalMarkdown()
            for(end in 1..text.length) assertEquals("prefix $end of $text",markdownBlocks(text.take(end)),parser.update(text.take(end)))
            assertEquals(markdownBlocks("Replaced final text"),parser.update("Replaced final text"))
        }
    }
}
