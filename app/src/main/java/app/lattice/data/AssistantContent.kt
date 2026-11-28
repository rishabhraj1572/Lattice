package app.lattice.data

/** Display projection only. Keep raw stream text so split deltas can still be reconciled.
 * Harness/tool catalogs are not conversation content, including in old cached messages. */
object AssistantContent {
    private val markers = listOf(
        "Code Mode", "Code Mode tools (call only inside execute)",
        "The tools listed below, and `search`, cannot be called directly:",
        "Run JavaScript in a confined Code Mode runtime",
        "Within `{ code }`, the only callable tools",
        "Tools are grouped by namespace where each namespace has one or more tools defined.",
    )
    private fun plain(line: String) = line.trimStart().removePrefix("> ").trimStart('#','*',' ','\t')

    fun text(source: String,streaming: Boolean = false): String {
        var offset = 0
        for(line in source.splitToSequence('\n')) {
            val value = plain(line).trimEnd('*',' ','\r')
            val catalog = value == "Code Mode" || value.startsWith("Code Mode tools") ||
                markers.drop(2).any { value.startsWith(it) }
            // Hold incomplete marker lines before they can flash during token streaming.
            val partial = streaming && offset + line.length == source.length && value.isNotEmpty() &&
                markers.any { it.startsWith(value) }
            if(catalog || partial) return source.take(offset).trimEnd()
            offset += line.length + 1
        }
        return source
    }

    fun blocks(source: List<ContentBlock>,streaming: Boolean): List<ContentBlock> {
        val hidden = mutableSetOf<String>()
        return source.map { block ->
            val active = streaming && block.status != "completed"
            if(block.type !in listOf("text","reasoning")) block.copy(
                input = text(block.input,active),output = text(block.output,active),progress = text(block.progress,active))
            else if(block.type in hidden) block.copy(text = "")
            else {
                val visible = text(block.text,active)
                // A catalog may span multiple blocks of the same channel.
                if(visible != block.text && text(block.text) != block.text) hidden += block.type
                block.copy(text = visible)
            }
        }
    }
}
