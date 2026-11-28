package app.lattice.ui

internal enum class TableAlignment { Left, Center, Right }
internal data class TableCell(val text: String,val sourceOffsets: List<Int>)
internal data class ParsedTable(val rows: List<List<String>>,val alignments: List<TableAlignment>,val cells: List<List<TableCell>>)

/** Split only real cell separators, preserving escaped pipes and inline code. */
internal fun tableCells(line: String): List<String> = tableSourceCells(line).map { it.text }
private fun tableSourceCells(line: String,offset: Int = 0): List<TableCell> {
    val cells = mutableListOf<TableCell>(); val cell = StringBuilder(); val positions = mutableListOf<Int>()
    var ticks = 0
    var i = line.indexOfFirst { !it.isWhitespace() }.let { if(it < 0) line.length else it }
    val text = line.trimEnd()
    if(text.getOrNull(i) == '|') i++
    fun emit() {
        val start = cell.indexOfFirst { !it.isWhitespace() }.let { if(it < 0) cell.length else it }
        val end = cell.indexOfLast { !it.isWhitespace() }+1
        cells += TableCell(cell.toString().trim(),if(end > start) positions.subList(start,end).toList() else emptyList())
        cell.clear(); positions.clear()
    }
    while(i < text.length) {
        val c = text[i]
        when {
            c == '\\' && text.getOrNull(i+1) == '|' -> { cell.append('|'); positions += offset+i+1; i++ }
            c == '`' -> {
                var count = 1
                while(text.getOrNull(i+count) == '`') count++
                if(ticks == 0) ticks = count else if(ticks == count) ticks = 0
                repeat(count) { cell.append('`'); positions += offset+i+it }; i += count-1
            }
            c == '|' && ticks == 0 -> emit()
            else -> { cell.append(c); positions += offset+i }
        }
        i++
    }
    if(cell.isNotEmpty() || !text.endsWith('|')) emit()
    return cells
}

internal fun tableAlignments(header: String,delimiter: String): List<TableAlignment>? {
    val cells = tableCells(delimiter)
    if(cells.isEmpty() || cells.size != tableCells(header).size || cells.any { !it.matches(Regex(":?-{3,}:?")) }) return null
    return cells.map { when { it.startsWith(':') && it.endsWith(':') -> TableAlignment.Center; it.endsWith(':') -> TableAlignment.Right; else -> TableAlignment.Left } }
}

internal fun parseTable(text: String): ParsedTable? {
    val lines = text.lines()
    if(lines.size < 2) return null
    val alignments = tableAlignments(lines[0],lines[1]) ?: return null
    var offset = 0
    val rows = lines.mapIndexedNotNull { index,line ->
        val start = offset; offset += line.length+1
        if(index == 1) return@mapIndexedNotNull null
        val cells = tableSourceCells(line,start)
        List(alignments.size) { cells.getOrElse(it) { TableCell("",emptyList()) } }
    }
    return ParsedTable(rows.map { row -> row.map { it.text } },alignments,rows)
}
