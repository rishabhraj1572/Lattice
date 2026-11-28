package app.lattice.data

/** Only explicit Markdown links to supported documents become file cards. A
 * model mentioning a path in prose never causes a file read or a download. */
internal object GeneratedFiles {
    fun fromMarkdown(text: String): List<Attachment> = Regex("(?<!!)\\[([^]\\n]+)]\\((<[^>\\n]+>|[^\\s)]+)(?:[ \\t]+\"[^\"\\n]*\")?\\)").findAll(withoutCode(text)).mapNotNull { match ->
        val escapes = text.take(match.range.first).takeLastWhile { it == '\\' }.length
        if(escapes%2 != 0) return@mapNotNull null
        val uri = match.groupValues[2].removeSurrounding("<",">")
        fromLink(uri,match.groupValues[1])
    }.distinctBy { it.uri }.toList()
    fun fromLink(uri: String,label: String): Attachment? {
        val path = uri.substringBefore('?').substringBefore('#')
        val mime = when(path.substringAfterLast('.').lowercase()) {
            "pdf" -> "application/pdf"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "md" -> "text/markdown"
            else -> return null
        }
        val extension = path.substringAfterLast('.').lowercase()
        return Attachment(if(label.endsWith(".$extension",true)) label else "$label.$extension",mime,uri,serverFile = true)
    }
    fun forMessage(message: ChatMessage): List<Attachment> = if(message.role != "assistant") message.files
        else (message.files + fromMarkdown(message.text)).distinctBy { it.uri }

    /** Code examples are not generated files. Keep offsets so escaped links can
     * still be checked against the original source without interpreting paths. */
    private fun withoutCode(text: String): String {
        val masked = text.toCharArray()
        fun hide(start: Int,end: Int) { for(i in start until end) if(masked[i] != '\n') masked[i] = ' ' }
        var fence: Char? = null; var fenceSize = 0; var offset = 0
        for(line in text.splitToSequence('\n')) {
            val trimmed = line.trimStart(' ')
            val mark = trimmed.firstOrNull()
            val run = if(mark == '`' || mark == '~') trimmed.takeWhile { it == mark }.length else 0
            if(fence != null) {
                hide(offset,offset+line.length)
                if(mark == fence && run >= fenceSize && trimmed.drop(run).isBlank()) fence = null
            } else if(line.length-trimmed.length <= 3 && run >= 3) {
                fence = mark; fenceSize = run; hide(offset,offset+line.length)
            } else if(line.startsWith("    ") || line.startsWith('\t')) hide(offset,offset+line.length)
            offset += line.length+1
        }
        var i = 0
        while(i < masked.size) {
            if(masked[i] != '`') { i++; continue }
            val start = i
            while(i < masked.size && masked[i] == '`') i++
            val length = i-start; var end = i
            while(end < masked.size) {
                if(masked[end] != '`') { end++; continue }
                val close = end
                while(end < masked.size && masked[end] == '`') end++
                if(end-close == length) { hide(start,end); i = end; break }
            }
        }
        return String(masked)
    }
}
