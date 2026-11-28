package app.lattice.ui

import org.junit.Assert.*
import org.junit.Test

class ProgressiveTextTest {
    @Test fun historyAndNonStreamingRefreshAreImmediate() {
        val reveal = ProgressiveText("Cached history")
        assertEquals(RevealFrame("Cached history"),reveal.update("Cached history",true))
        assertFalse(reveal.pending)
        assertEquals("Different complete history",reveal.update("Different complete history",false).text)
        assertFalse(reveal.pending)
    }
    @Test fun appendIsProgressiveAndGradientNeverTouchesTheStablePrefix() {
        val reveal = ProgressiveText("Stable prefix ")
        reveal.update("Stable prefix ",true)
        val target = "Stable prefix " + "text ".repeat(40)
        assertEquals("Stable prefix ",reveal.update(target,true).text)
        val frame = reveal.tick(16_000_000)
        assertTrue(frame.text.length > "Stable prefix ".length)
        assertTrue(frame.text.length < target.length)
        assertNull(frame.reveal.at(0))
        assertEquals("Stable prefix ".length,frame.reveal.bands.first().start)
        assertEquals(0f,frame.reveal.at(frame.text.lastIndex)!!.trailing,0f)
        var last = frame
        repeat(150) { last = reveal.tick((it+2)*16_000_000L) }
        assertEquals(RevealFrame(target),last); assertFalse(reveal.pending)
    }
    @Test fun completionDrainsBufferedTailAndReplacementNeverLeaksOldContent() {
        val reveal = ProgressiveText("Start")
        reveal.update("Start",true); reveal.update("Start plus streamed tail",true)
        reveal.tick(16_000_000)
        assertTrue(reveal.pending)
        reveal.update("Start plus streamed tail",false)
        repeat(100) { reveal.tick((it+2)*16_000_000L) }
        assertFalse(reveal.pending)
        assertEquals(RevealFrame("Replacement"),reveal.update("Replacement",true))
    }
    @Test fun respectsReducedMotionAndTreatsVeryLargeSnapshotsAsResyncs() {
        val reveal = ProgressiveText("")
        assertEquals("Immediate",reveal.update("Immediate",true,true).text)
        val huge = "Immediate" + "x".repeat(12_001)
        assertEquals(huge,reveal.update(huge,true).text)
        assertFalse(reveal.pending)
    }
    @Test fun neverSplitsSurrogatePairsOrCombiningCharacters() {
        val reveal = ProgressiveText("")
        reveal.update("",true)
        val target = "🙂e\u0301 ".repeat(10)
        reveal.update(target,true)
        repeat(100) {
            val text = reveal.tick((it+1)*16_000_000L).text
            assertFalse(text.lastOrNull()?.isHighSurrogate() == true)
            assertFalse(text.endsWith("e"))
        }
    }

    @Test fun newPacketsNeverRestartOrDimAnExistingGlyph() {
        val reveal = ProgressiveText("Stable ")
        reveal.update("Stable ",true)
        reveal.update("Stable one",true)
        reveal.tick(16_000_000)
        val older = reveal.tick(80_000_000)
        val alpha = older.reveal.at(7)!!.coverage(older.reveal.at(7)!!.leading,false)
        val arrival = older.reveal.bands.first().arrivedAt
        val appended = reveal.update("Stable one two",true)
        assertEquals(older,appended)
        val later = reveal.tick(96_000_000)
        assertEquals(arrival,later.reveal.bands.first().arrivedAt)
        assertTrue(later.reveal.at(7)!!.coverage(later.reveal.at(7)!!.leading,false) > alpha)
        repeat(20) { reveal.tick(112_000_000+it*16_000_000L) }
        val next = reveal.update("Stable one two three",true)
        assertNull(next.reveal.at(7))
        assertNull(reveal.tick(480_000_000).reveal.at(7))
    }

    @Test fun opacityStartsAtZeroAndSettlesMonotonicallyWithoutASnap() {
        val band = RevealBand(0,10,1_000_000_000)
        assertEquals(0f,band.progress(0f,1_000_000_000),0f)
        var previous = 0f
        for(ms in 0..400) {
            val p = band.progress(5f,1_000_000_000+ms*1_000_000L)
            val glyph = GlyphReveal(p,p)
            val alpha = glyph.coverage(p,false)+4*glyph.coverage(p,true)
            assertTrue(alpha >= previous)
            assertTrue(alpha-previous < .008f)
            previous = alpha
        }
        assertEquals(1f,previous,0f)
        assertEquals(0f,GlyphReveal(1f,1f).coverage(1f,true),0f)
        assertTrue(band.progress(0f,1_100_000_000) > band.progress(10f,1_100_000_000))
    }

    @Test fun sourceOffsetsKeepEarlierLinksAndRepeatedCellsOutOfTheFrontier() {
        val source = "**[same](https://example.test/same)** new"
        val inline = renderMarkdownInline(source,androidx.compose.ui.graphics.Color.Blue,{})
        val effect = TextReveal(listOf(RevealBand(source.indexOf("new"),source.length,1_000_000_000)),1_100_000_000)
        val mapped = effect.map(inline.sourceOffsets)
        assertTrue(mapped.take("same ".length).all { it == null })
        assertTrue(mapped.takeLast(3).all { it != null })
        val table = "same | same\n--- | ---\nsame | same"
        val parsed = parseTable(table)!!
        val tail = table.lastIndexOf("same")
        val tableEffect = TextReveal(listOf(RevealBand(tail,table.length,1_000_000_000)),1_100_000_000)
        assertTrue(tableEffect.map(parsed.cells[1][0].sourceOffsets).all { it == null })
        assertTrue(tableEffect.map(parsed.cells[1][1].sourceOffsets).all { it != null })
    }

    @Test fun blockOffsetsDoNotMistakeCodeLanguageOrMarkupForRepeatedContent() {
        val source = "# same\n\n```same\nsame\n```\n\n> same\n\nsame"
        val parser = IncrementalMarkdown()
        // Verify every streaming prefix, including incomplete fences and spaces.
        for(end in 1..source.length) assertEquals(markdownBlocks(source.take(end)),parser.update(source.take(end)))
        val blocks = parser.update(source)
        blocks.filter { it.text.isNotEmpty() }.forEach { block ->
            assertEquals(block.text,source.substring(block.sourceStart,block.sourceStart+block.text.length))
        }
        val code = blocks.first { it.type == "code" }
        assertEquals(source.indexOf("\nsame\n")+1,code.sourceStart)
        val effect = TextReveal(listOf(RevealBand(code.sourceStart,code.sourceStart+code.text.length,1_000_000_000)),1_100_000_000)
        assertNotNull(effect.offset(code.sourceStart).at(0))
        assertNull(effect.offset(blocks.first().sourceStart).at(0))
    }

    @Test fun revealPacingDoesNotSpeedUpOnHighRefreshDisplays() {
        fun length(hz: Int): Int {
            val reveal = ProgressiveText("")
            reveal.update("x".repeat(80),true)
            // Equal initial frame, then the same 100 ms at each refresh rate.
            reveal.tick(1_000_000_000)
            var frame = RevealFrame("")
            repeat(hz/10) { frame = reveal.tick(1_000_000_000+(it+1)*1_000_000_000L/hz) }
            return frame.text.length
        }
        assertEquals(length(60).toDouble(),length(120).toDouble(),3.0)
    }

    @Test fun largeBurstIsRevealedOverSeveralFramesInsteadOfAQuickCatchUp() {
        val target = "x".repeat(240)
        val reveal = ProgressiveText("")
        reveal.update(target,true)
        var frame = reveal.tick(1_000_000_000)
        repeat(10) { frame = reveal.tick(1_000_000_000L+(it+1)*16_000_000L) }
        assertTrue(frame.text.isNotEmpty())
        assertTrue("A 240-character burst should not catch up in 160 ms",frame.text.length < 100)
        assertTrue(reveal.pending)
        repeat(80) { frame = reveal.tick(1_176_000_000L+(it+1)*16_000_000L) }
        assertEquals(target,frame.text)
        assertFalse(reveal.pending)
    }

    @Test fun reducedMotionClearsBothSoftFocusAndBufferedTextEvenMidStream() {
        val reveal = ProgressiveText("Old")
        reveal.update("Old",true); reveal.update("Old and new",true)
        reveal.tick(16_000_000)
        val frame = reveal.update("Old and new",true,true)
        assertEquals(RevealFrame("Old and new"),frame)
        assertFalse(reveal.pending)
    }

    @Test fun splitSurrogatePacketsDoNotFlashAReplacementGlyphOrKeepAnIdleLoopAlive() {
        val reveal = ProgressiveText("")
        reveal.update("\uD83D",true)
        assertFalse(reveal.pending)
        assertEquals("",reveal.tick(16_000_000).text)
        reveal.update("🙂",true)
        assertEquals("🙂",reveal.tick(32_000_000).text)
        assertEquals(0f,reveal.tick(32_000_000).reveal.at(0)!!.leading,0f)
    }
}
