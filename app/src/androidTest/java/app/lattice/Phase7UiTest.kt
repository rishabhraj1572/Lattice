package app.lattice

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lattice.data.*
import app.lattice.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Production composables with synthetic state; never connects to a saved profile. */
@RunWith(AndroidJUnit4::class)
class Phase7UiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var state by mutableStateOf(ChatState())
    @Before fun debugOnly() { assertEquals("app.lattice.debug",InstrumentationRegistry.getInstrumentation().targetContext.packageName) }
    private fun conversation() = ui.setContent { LatticeTheme("Light","Default") { Conversation(state,16.dp,16.dp,"",{},{},{},{}) } }
    private fun messages(count: Int) = (0 until count).map { ChatMessage("p7-$it",if(it%2 == 0) "user" else "assistant",listOf(ContentBlock("text","Synthetic message $it\n" + "A line of sample content.\n".repeat(4)))) }
    private fun shot(name: String) {
        val file = java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"phase8-evidence/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
    }

    @Test fun assistantActionRowRemovesInlineShareAndKeepsOverflowShareText() {
        state = ChatState(conversationKey = "phase9-message-actions",messages = listOf(
            ChatMessage("assistant-actions","assistant",listOf(ContentBlock("text","Synthetic assistant response")))))
        conversation()
        ui.onNodeWithContentDescription("Share message").assertDoesNotExist()
        ui.onNodeWithContentDescription("More message actions").performClick()
        ui.onNodeWithText("Share text").assertIsDisplayed()
    }

    @Test fun frameDrivenGrowthFollowsLatestButNeverReclaimsReaderOwnedScroll() {
        ui.mainClock.autoAdvance = false
        state = ChatState(conversationKey = "p8-frame-scroll",busy = true,messages = messages(12).dropLast(1) + ChatMessage("live","assistant",listOf(ContentBlock("text","Streaming start"))))
        conversation(); ui.mainClock.advanceTimeBy(96)
        val list = ui.onNodeWithContentDescription("Conversation messages")
        fun position() = list.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        fun append(value: String) = ui.runOnIdle {
            state = state.copy(messages = state.messages.dropLast(1) + state.messages.last().copy(blocks = listOf(ContentBlock("text",state.messages.last().text+value))))
        }
        append((1..45).joinToString("") { "\nProgressively revealed line $it" }+"\nSTREAM TAIL")
        ui.mainClock.advanceTimeBy(96); val early = position()
        ui.mainClock.advanceTimeBy(320); val later = position()
        assertTrue("Layout growth between packets must move the tail",later > early)
        ui.mainClock.advanceTimeBy(3_000)
        ui.onNodeWithText("STREAM TAIL").assertIsDisplayed()
        list.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Following latest messages"))
        shot("stream-following")
        // Do not mistake the gesture's continuing upward fling for a stream-
        // initiated jump. Own a settled reader position before appending again.
        list.performTouchInput { swipeDown(durationMillis = 1_000) }; ui.mainClock.advanceTimeBy(3_000)
        list.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Reading earlier messages"))
        val owned = position()
        shot("stream-reader-owned")
        append((1..20).joinToString("") { "\nLater live line $it" })
        ui.mainClock.advanceTimeBy(800)
        list.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Reading earlier messages"))
        assertEquals("Streaming cannot reclaim the reader's position",owned,position(),.01f)
        ui.onNodeWithContentDescription("Jump to latest").performClick(); ui.mainClock.advanceTimeBy(2_000)
        ui.onNodeWithText("Later live line 20").assertIsDisplayed()
    }

    @Test fun streamingKeepsReaderPositionAndResumesAfterJumpOrManualBottom() {
        state = ChatState(conversationKey = "p7-scroll",messages = messages(18))
        conversation()
        val list = ui.onNodeWithContentDescription("Conversation messages")
        ui.onNodeWithText("Synthetic message 17").assertIsDisplayed()
        list.performTouchInput { swipeDown() }
        list.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Reading earlier messages"))
        ui.runOnIdle { state = state.copy(messages = state.messages + messages(2).mapIndexed { i,m -> m.copy(id = "extra-$i",blocks = listOf(ContentBlock("text","New streamed content $i"))) }) }
        ui.onNodeWithText("New streamed content 1").assertIsNotDisplayed()
        list.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Reading earlier messages"))
        ui.onNodeWithContentDescription("Jump to latest").performClick()
        ui.onNodeWithText("New streamed content 1").assertIsDisplayed()
        ui.runOnIdle { state = state.copy(messages = state.messages + ChatMessage("extra-tail","assistant",listOf(ContentBlock("text","Following tail")))) }
        ui.onNodeWithText("Following tail").assertIsDisplayed()
        list.performTouchInput { swipeDown() }
        repeat(8) { list.performTouchInput { swipeUp() } }
        list.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Following latest messages"))
        ui.runOnIdle { state = state.copy(messages = state.messages + ChatMessage("manual-tail","assistant",listOf(ContentBlock("text","Manual bottom resumes")))) }
        ui.onNodeWithText("Manual bottom resumes").assertIsDisplayed()
    }

    @Test fun userGalleryAndPartialRowEndAtRightInset() {
        val files = (1..4).map { Attachment("Sample $it.pdf","application/pdf","data:application/pdf;base64,JVBERi0=") }
        state = ChatState(conversationKey = "p7-gallery",messages = listOf(ChatMessage("p7-user","user",listOf(ContentBlock("text","Right aligned text")),files = files)))
        conversation()
        val root = ui.onRoot().fetchSemanticsNode().boundsInRoot
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        val last = ui.onNodeWithTag("Attachment tile Sample 4.pdf").fetchSemanticsNode().boundsInRoot
        assertEquals(root.right-16f*density,last.right,3f)
        assertTrue(last.center.x > root.center.x)
    }

    @Test fun semanticJumpOwnsEarlierPositionUntilExplicitlyJumpingToTheEnd() {
        state = ChatState(conversationKey = "p8-accessibility-scroll",messages = messages(24))
        val firstText = state.messages.first().text // User blocks remain one multi-line Text node.
        conversation()
        val list = ui.onNodeWithContentDescription("Conversation messages")
        ui.onNodeWithText("Synthetic message 23").assertIsDisplayed()
        list.performScrollToIndex(0)
        ui.onNodeWithText(firstText).assertIsDisplayed()
        list.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Reading earlier messages"))
        ui.runOnIdle { state = state.copy(messages = state.messages + ChatMessage("semantic-tail","assistant",listOf(ContentBlock("text","New accessibility tail")))) }
        ui.onNodeWithText(firstText).assertIsDisplayed()
        ui.onNodeWithText("New accessibility tail").assertIsNotDisplayed()
        list.performScrollToIndex(25)
        ui.onNodeWithText("New accessibility tail").assertIsDisplayed()
        list.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"Following latest messages"))
    }

    @Test fun chatLoadingHasMovingShimmerAndDisappearsWhenLoaded() {
        ui.mainClock.autoAdvance = false
        state = ChatState(conversationKey = "p7-loading",loading = true)
        conversation()
        ui.mainClock.advanceTimeBy(240)
        val before = ui.onRoot().captureToImage().asAndroidBitmap()
        ui.onAllNodesWithContentDescription("Loading chat messages").assertCountEquals(3)
        ui.onNodeWithText("The beginning of a conversation").assertDoesNotExist()
        ui.mainClock.advanceTimeBy(420)
        val after = ui.onRoot().captureToImage().asAndroidBitmap()
        assertFalse("Shimmer must visibly move",before.sameAs(after))
        ui.runOnIdle { state = state.copy(loading = false,messages = listOf(ChatMessage("loaded","assistant",listOf(ContentBlock("text","Loaded content"))))) }
        ui.mainClock.advanceTimeBy(48)
        ui.onAllNodesWithContentDescription("Loading chat messages").assertCountEquals(0)
        ui.onNodeWithText("Loaded content").assertIsDisplayed()
    }

    @Test fun cachedContentCanStayVisibleWhileServerSnapshotLoadsThenGenuineEmptyStateAppears() {
        state = ChatState(loading = true,messages = listOf(ChatMessage("cached","assistant",listOf(ContentBlock("text","Cached content")))))
        conversation()
        ui.onNodeWithText("Cached content").assertIsDisplayed()
        ui.onAllNodesWithContentDescription("Loading chat messages").assertCountEquals(0)
        ui.onNodeWithText("The beginning of a conversation").assertDoesNotExist()
        shot("cached-chat")
        ui.runOnIdle { state = state.copy(loading = false,messages = emptyList()) }
        ui.onAllNodesWithContentDescription("Loading chat messages").assertCountEquals(0)
        ui.onNodeWithText("The beginning of a conversation").assertIsDisplayed()
    }

    @Test fun topFadeVanishesSmoothlyIntoBackgroundAndLeavesContentBelowUntouched() {
        ui.setContent { LatticeTheme("Light","Default") {
            Box(Modifier.size(200.dp).background(MaterialTheme.colorScheme.background)) {
                Box(Modifier.fillMaxSize().background(Color.Black))
                ConversationTopFade(100.dp,solidHeight = 60.dp)
            }
        } }
        val image = ui.onRoot().captureToImage().asAndroidBitmap()
        fun brightness(y: Float): Int {
            val pixel = image.getPixel(image.width/2,(image.height*y).toInt())
            return android.graphics.Color.red(pixel)+android.graphics.Color.green(pixel)+android.graphics.Color.blue(pixel)
        }
        assertEquals(brightness(.02f),brightness(.29f))
        assertTrue(brightness(.29f) > brightness(.36f))
        assertTrue(brightness(.36f) > brightness(.45f))
        assertEquals(0,brightness(.65f))
        shot("top-fade")
    }

    @Test fun progressiveTextDoesNotReplayHistoryAndAppendedGlyphsFadeThenSettle() {
        ui.mainClock.autoAdvance = false
        var text by mutableStateOf("Cached history")
        var streaming by mutableStateOf(false)
        ui.setContent { LatticeTheme("Light","Default") { RichText(text,streaming = streaming) } }
        ui.onNodeWithText("Cached history").assertIsDisplayed()
        val full = "Cached history " + "newly arriving words ".repeat(5)
        ui.runOnIdle { streaming = true; text = full }
        ui.mainClock.advanceTimeBy(80)
        val rendered = ui.onAllNodes(hasText("Cached history",substring = true)).fetchSemanticsNodes().single().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
        assertTrue(rendered.length > "Cached history".length)
        assertTrue(rendered.length < full.length)
        ui.runOnIdle { streaming = false }
        ui.mainClock.advanceTimeBy(2_000)
        ui.onNodeWithText(full).assertIsDisplayed()
        // Hold the same revealed text while alpha settles, not a second typewriter.
        val settled = ui.onRoot().captureToImage().asAndroidBitmap()
        ui.mainClock.advanceTimeBy(400)
        assertTrue(settled.sameAs(ui.onRoot().captureToImage().asAndroidBitmap()))
    }

    @Test fun liveGradientChangesPixelsWithoutReanimatingCachedPrefix() {
        ui.mainClock.autoAdvance = false
        var text by mutableStateOf("Stable prefix ")
        var streaming by mutableStateOf(false)
        ui.setContent { LatticeTheme("Light","Default") { RichText(text,streaming = streaming) } }
        ui.runOnIdle { streaming = true; text += "new" }
        ui.mainClock.advanceTimeBy(64)
        ui.onNodeWithText("Stable prefix new").assertIsDisplayed()
        val fading = ui.onRoot().captureToImage().asAndroidBitmap()
        shot("stream-fading")
        ui.mainClock.advanceTimeBy(300)
        val solid = ui.onRoot().captureToImage().asAndroidBitmap()
        shot("stream-settled")
        assertFalse("New text should visibly fade in",fading.sameAs(solid))
        for(y in 0 until minOf(40,fading.height)) for(x in 0 until minOf(70,fading.width)) assertEquals(fading.getPixel(x,y),solid.getPixel(x,y))
    }

    @Test fun frontierHasRealSoftFocusAndSettledPixelsMatchUnmodifiedText() {
        var mode by mutableStateOf(0)
        val source = "Stable M"
        val frontier = source.lastIndex
        val layout = StreamingTextLayout()
        ui.setContent { LatticeTheme("Light","Default") {
            val glyphs = List(source.length) { if(it == frontier && (mode <= 1 || mode == 3)) {
                val progress = when(mode) { 0 -> 0f; 1 -> .5f; else -> 1f }
                GlyphReveal(progress,progress)
            } else null }
            val text = if(mode == 2) AnnotatedString(source,listOf(AnnotatedString.Range(SpanStyle(color = Color.Black.copy(alpha = .5f)),frontier,source.length))) else AnnotatedString(source)
            Box(Modifier.size(240.dp,70.dp).background(Color.White).testTag("soft-focus-fixture")) {
                Text(text,Modifier.streamingFade(layout,glyphs),color = Color.Black,style = TextStyle(fontSize = 28.sp),onTextLayout = { layout.value = it })
            }
        } }
        fun image() = ui.onNodeWithTag("soft-focus-fixture").captureToImage().asAndroidBitmap()
        val transparent = image()
        val box = layout.value!!.getBoundingBox(frontier)
        assertTrue("First frame must have no abruptly opaque new glyph",(box.left.toInt() until box.right.toInt()).all { x ->
            (box.top.toInt() until box.bottom.toInt()).all { y -> transparent.getPixel(x,y) == android.graphics.Color.WHITE }
        })
        ui.runOnIdle { mode = 1 }; val soft = image()
        ui.runOnIdle { mode = 2 }; val sharpHalf = image()
        var halo = 0
        for(y in box.top.toInt() until box.bottom.toInt()) for(x in box.left.toInt() until box.right.toInt()) {
            if(android.graphics.Color.red(sharpHalf.getPixel(x,y)) >= 254 && android.graphics.Color.red(soft.getPixel(x,y)) < 252) halo++
        }
        assertTrue("Soft focus must spread glyph coverage, not only lower opacity",halo > 10)
        ui.runOnIdle { mode = 3 }; val settled = image()
        ui.runOnIdle { mode = 4 }; assertTrue("Settled output must be the original sharp text",settled.sameAs(image()))
        for(y in 0 until soft.height) for(x in 0 until maxOf(0,box.left.toInt()-3)) {
            assertEquals("Previously rendered prefix must never be blurred or dimmed",settled.getPixel(x,y),soft.getPixel(x,y))
        }
    }

    @Test fun initiallyLiveTextAnimatesButCachedHistoryDoesNot() {
        ui.mainClock.autoAdvance = false
        ui.setContent { LatticeTheme("Light","Default") { Column {
            RichText("Cached history")
            RichText("A newly streamed response",streaming = true)
        } } }
        ui.onNodeWithText("Cached history").assertIsDisplayed()
        ui.onNodeWithText("A newly streamed response").assertDoesNotExist()
        ui.mainClock.advanceTimeBy(48)
        val partial = ui.onAllNodes(hasText("A ",substring = true)).fetchSemanticsNodes().single().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
        assertTrue(partial.isNotEmpty() && partial.length < "A newly streamed response".length)
        ui.mainClock.advanceTimeBy(1_000)
        ui.onNodeWithText("A newly streamed response").assertIsDisplayed()
    }

    @Test fun wrappedRtlAndStyledFrontiersPreserveSettledPrefixAndFinalColours() {
        var phase by mutableStateOf(0)
        val prefix = "Stable prefix\n"
        val source = prefix + "Coloured streaming words wrap naturally across lines.\nنص عربي متدفق بسلاسة"
        val layout = StreamingTextLayout()
        ui.setContent { LatticeTheme("Light","Default") {
            val p = when(phase) { 0 -> 0f; 1 -> .5f; 2 -> .999f; else -> 1f }
            val glyphs = List(source.length) { if(it >= prefix.length && phase < 4) GlyphReveal(p,p) else null }
            val styled = AnnotatedString(source,listOf(
                AnnotatedString.Range(SpanStyle(color = Color(0xFF16853B)),prefix.length,source.indexOf('\n',prefix.length)),
                AnnotatedString.Range(SpanStyle(color = Color.Blue),source.lastIndexOf('\n')+1,source.length)))
            Box(Modifier.size(220.dp,240.dp).background(Color.White).testTag("wrapped-frontier")) {
                Text(styled,Modifier.fillMaxWidth().streamingFade(layout,glyphs),color = Color.Black,
                    style = TextStyle(fontSize = 24.sp),onTextLayout = { layout.value = it })
            }
        } }
        fun image() = ui.onNodeWithTag("wrapped-frontier").captureToImage().asAndroidBitmap()
        val transparent = image()
        assertTrue(layout.value!!.lineCount > 2)
        assertEquals(androidx.compose.ui.text.style.ResolvedTextDirection.Rtl,layout.value!!.getBidiRunDirection(source.lastIndex))
        ui.runOnIdle { phase = 1 }; val fading = image()
        assertFalse(transparent.sameAs(fading))
        ui.runOnIdle { phase = 2 }; val almostSettled = image()
        ui.runOnIdle { phase = 3 }; val settled = image()
        ui.runOnIdle { phase = 4 }; val original = image()
        assertTrue("Removing the completed effect must not change wrapped, styled or RTL pixels",settled.sameAs(original))
        var changedPixels = 0
        for(y in 0 until original.height) for(x in 0 until original.width) {
            val before = almostSettled.getPixel(x,y); val after = original.getPixel(x,y)
            if(before != after) changedPixels++
        }
        assertTrue("Only a small antialiased glyph-edge area may differ at 99.9% progress (changed pixels $changedPixels)",
            changedPixels <= original.width*original.height/2_000)
        for(y in 0 until layout.value!!.getLineBottom(0).toInt()) for(x in 0 until original.width) {
            assertEquals("Near-settled effect must not touch stable prefix",original.getPixel(x,y),almostSettled.getPixel(x,y))
        }
        assertFalse(fading.sameAs(settled))
        for(y in 0 until layout.value!!.getLineBottom(0).toInt()) for(x in 0 until original.width) {
            assertEquals("Settled prefix must remain unchanged",original.getPixel(x,y),fading.getPixel(x,y))
        }
        val pixels = IntArray(original.width*original.height)
        original.getPixels(pixels,0,original.width,0,0,original.width,original.height)
        assertTrue("Green style must survive composition",pixels.any { android.graphics.Color.green(it) > android.graphics.Color.red(it)+40 && android.graphics.Color.green(it) > android.graphics.Color.blue(it)+30 })
        assertTrue("RTL blue style must survive composition",pixels.any { android.graphics.Color.blue(it) > android.graphics.Color.red(it)+80 && android.graphics.Color.blue(it) > android.graphics.Color.green(it)+80 })
    }

    @Test fun historyLoadingUsesSkeletonInsteadOfEmptyState() {
        state = ChatState(historyLoading = true)
        ui.setContent { LatticeTheme("Light","Default") { HistoryDrawer(state,{},{},{},{},{},{},{},{},{},{},{}) } }
        ui.onAllNodesWithContentDescription("Loading conversation history").assertCountEquals(6)
        ui.onNodeWithText("Your conversations will appear here.").assertDoesNotExist()
        ui.runOnIdle { state = state.copy(historyLoading = false,sessions = listOf(ChatSession("p7-history","Loaded history"))) }
        ui.onAllNodesWithContentDescription("Loading conversation history").assertCountEquals(0)
        ui.onNodeWithText("Loaded history").assertIsDisplayed()
    }

    @Test fun markdownTableUsesSharedColumnWidthsAndRequestedTextAlignment() {
        ui.setContent { LatticeTheme("Light","Default") {
            RichText("Left | Centre | Right\n:--- | :---: | ---:\nAlpha | Beta | 42")
        } }
        fun layout(text: String): androidx.compose.ui.text.TextLayoutResult {
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            ui.onNodeWithText(text).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(results) }
            return results.single()
        }
        val left = layout("Alpha"); val centre = layout("Beta"); val right = layout("42")
        assertEquals(left.size.width,centre.size.width); assertEquals(left.size.width,right.size.width)
        assertEquals(0f,left.getLineLeft(0),1f)
        assertEquals(centre.size.width/2f,(centre.getLineLeft(0)+centre.getLineRight(0))/2f,1f)
        assertEquals(right.size.width.toFloat(),right.getLineRight(0),1f)
        assertEquals(layout("Right").size.width,right.size.width)
        ui.onNodeWithText(":--- | :---: | ---:").assertDoesNotExist()
    }
}
