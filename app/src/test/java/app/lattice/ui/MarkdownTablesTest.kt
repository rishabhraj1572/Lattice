package app.lattice.ui

import org.junit.Assert.*
import org.junit.Test

class MarkdownTablesTest {
    @Test fun repeatedAndEscapedCellsRetainTheirOwnSourcePositionsForStreaming() {
        val source = "Same | Same\n--- | ---\nSame | A\\|B"
        val table = parseTable(source)!!
        assertEquals(0,table.cells[0][0].sourceOffsets.first())
        assertEquals(7,table.cells[0][1].sourceOffsets.first())
        assertEquals(source.indexOf("Same",10),table.cells[1][0].sourceOffsets.first())
        assertEquals(listOf(source.indexOf("A\\|B"),source.indexOf("A\\|B")+2,source.indexOf("A\\|B")+3),table.cells[1][1].sourceOffsets)
        val boundary = source.lastIndexOf("Same")
        assertTrue(table.cells[0].all { cell -> cell.sourceOffsets.none { it >= boundary } })
    }
    @Test fun delimiterAlignmentIsRetainedAndNeverRenderedAsData() {
        val text = "| Name | Count | Price |\n| :--- | :---: | ---: |\n| Apples | 3 | 12.50 |"
        val block = markdownBlocks(text).single()
        assertEquals("table",block.type)
        val table = parseTable(block.text)!!
        assertEquals(listOf(TableAlignment.Left,TableAlignment.Center,TableAlignment.Right),table.alignments)
        assertEquals(listOf(listOf("Name","Count","Price"),listOf("Apples","3","12.50")),table.rows)
    }
    @Test fun cellCountUsesHeaderAndHandlesOptionalEdgesEscapesAndCode() {
        val table = parseTable("Name | Value\n--- | ---:\nA\\|B | `x|y`\nshort\n1 | 2 | ignored")!!
        assertEquals(listOf("A|B","`x|y`"),table.rows[1])
        assertEquals(listOf("short",""),table.rows[2])
        assertEquals(listOf("1","2"),table.rows[3])
        assertEquals(listOf("a",""),tableCells("| a | |"))
    }
    @Test fun invalidDelimitersRemainProse() {
        for(delimiter in listOf("| -- | --- |","| --- |","| : | --- |","|     |     |")) {
            assertNull(tableAlignments("| a | b |",delimiter))
            assertTrue(markdownBlocks("| a | b |\n$delimiter").none { it.type == "table" })
        }
    }
    @Test fun incrementalChunksAndReplacementsMatchFullParsing() {
        val text = "Before\n\n| A | B |\n| :---: | ---: |\n| longer text | 2 |\n\nAfter"
        val parser = IncrementalMarkdown()
        text.indices.forEach { end -> assertEquals(markdownBlocks(text.take(end+1)),parser.update(text.take(end+1))) }
        assertEquals(markdownBlocks("Replacement"),parser.update("Replacement"))
        assertEquals(markdownBlocks(text),parser.update(text))
    }
}
