package app.lattice.data

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AssistantContentTest {
    private val catalog = "# Code Mode\n\nThe tools listed below, and `search`, cannot be called directly: they only work inside execute.\n\n## Code Mode tools (call only inside execute)\n- tools.automation.create({ name: string })"
    private fun assistant(text: String) = ChatMessage("msg_test","assistant",listOf(ContentBlock("text",text)),completedAt = 10)
    @Test fun parsedHistoryAndCachedMessagesHideCatalogsInBothModesAndEngines() {
        for(mode in ConversationMode.entries) for(engine in Engine.entries) {
            val content = JsonArray(listOf(obj("type" to "text".j(),"text" to "A useful answer.\n\n$catalog".j())))
            val raw = if(engine == Engine.V2) obj("id" to mode.name.j(),"type" to "assistant".j(),"content" to content)
                else obj("info" to obj("id" to mode.name.j(),"role" to "assistant".j()),"parts" to content)
            val message = Wire.message(raw,engine)
            assertEquals("A useful answer.",message.text)
            assertTrue("Keep raw payloads for delta reconciliation",message.blocks.single().text.contains("tools.automation"))
            val cached = wireJson.decodeFromString(ChatMessage.serializer(),wireJson.encodeToString(ChatMessage.serializer(),message))
            assertEquals(message.text,cached.text)
            assertEquals(message.visibleBlocks,cached.visibleBlocks)
        }
    }
    @Test fun everyStreamPrefixIsSafeWithoutCorruptingTheReducer() {
        for(mode in ConversationMode.entries) {
            var messages = emptyList<ChatMessage>()
            val source = "A useful answer.\n\n$catalog"
            for(character in source) {
                messages = LiveMessages.reduce(messages,listOf(obj("type" to "session.text.delta".j(),"data" to obj(
                    "sessionID" to mode.name.j(),"assistantMessageID" to "msg_live".j(),"ordinal" to JsonPrimitive(0),"delta" to character.toString().j()))),mode.name)
                val message = messages.single()
                assertFalse(message.text.contains("Code Mode"))
                assertFalse(message.text.contains("tools.automation"))
                assertFalse(message.visibleBlocks.any { it.text.contains("cannot be called directly") })
            }
            assertEquals(source,messages.single().blocks.single().text)
            assertEquals("A useful answer.",messages.single().text)
            val ended = LiveMessages.reduce(messages,listOf(obj("type" to "session.text.ended".j(),"data" to obj(
                "sessionID" to mode.name.j(),"assistantMessageID" to "msg_live".j(),"ordinal" to JsonPrimitive(0),"text" to source.j()))),mode.name).single()
            assertEquals(source,ended.blocks.single().text)
            assertEquals("A useful answer.",ended.text)
        }
    }
    @Test fun terminalSnapshotsAndLaterCatalogBlocksRemainHidden() {
        val source = listOf(ContentBlock("text","A useful answer.\n\n## Code Mode tools (call only inside execute)"),
            ContentBlock("text","- tools.automation.create({ name: string })"))
        val message = ChatMessage("msg","assistant",source,completedAt = 10)
        assertEquals("A useful answer.",message.text)
        assertEquals("",message.visibleBlocks.last().text)
    }
    @Test fun exposedReasoningAndToolDetailsUseTheSameProjection() {
        val message = ChatMessage("msg","assistant",listOf(ContentBlock("reasoning",catalog),
            ContentBlock("tool",name = "read",input = catalog,output = "Result\n$catalog",progress = catalog)))
        val details = ResponseActivity("msg",listOf(message)).details
        assertEquals("",details.first().text)
        assertEquals("",details.last().input)
        assertEquals("Result",details.last().output)
        assertEquals("",details.last().progress)
    }
    @Test fun markdownDecorationsAndKnownSchemaPreamblesDoNotBypassFiltering() {
        for(marker in listOf("## Code Mode","**Code Mode**","> # Code Mode","Code Mode tools (call only inside `execute`)",
            "The tools listed below, and `search`, cannot be called directly:",
            "Tools are grouped by namespace where each namespace has one or more tools defined.")) {
            assertEquals("",assistant("$marker\ninternal schema").text)
        }
    }
    @Test fun streamingToolDetailsHoldIncompleteCatalogMarkersWithoutChangingRawFields() {
        val source = "Useful output.\n\nThe tools listed below, and `search`, cannot be called directly:\ninternal schema"
        for(end in 1..source.length) {
            val raw = source.take(end)
            val block = ContentBlock("tool",name = "read",status = "running",input = raw,output = raw,progress = raw)
            val message = ChatMessage("msg","assistant",listOf(block))
            val visible = message.visibleBlocks.single()
            val expected = AssistantContent.text(raw,streaming = true)
            assertEquals(expected,visible.input)
            assertEquals(expected,visible.output)
            assertEquals(expected,visible.progress)
            assertEquals(block,message.blocks.single())
        }
        val completed = ContentBlock("tool",status = "completed",output = "Co")
        assertEquals("Co",ChatMessage("done","assistant",listOf(completed),completedAt = 10).visibleBlocks.single().output)
    }
    @Test fun ordinaryAnswersCodeSamplesAndUserMessagesAreUntouched() {
        val answer = "Code Mode is one way to call tools.\n\n```kotlin\nval mode = \"Code Mode\"\n```\n\nThe tools below are examples."
        assertEquals(answer,assistant(answer).text)
        val user = ChatMessage("user","user",listOf(ContentBlock("text",catalog)))
        assertEquals(catalog,user.text)
        assertEquals(user.blocks,user.visibleBlocks)
    }
    @Test fun partialMarkerIsHeldOnlyWhileStreamingAndOrdinaryContinuationReappears() {
        assertEquals("",AssistantContent.text("Co",streaming = true))
        assertEquals("Continue with the fix.",AssistantContent.text("Continue with the fix.",streaming = true))
        assertEquals("Co",AssistantContent.text("Co",streaming = false))
    }
}
