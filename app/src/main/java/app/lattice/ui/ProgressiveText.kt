package app.lattice.ui

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import java.text.BreakIterator
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext

private const val FADE_NANOS = 300_000_000L
private const val EDGE_NANOS = 30_000_000L

/** Immutable arrival times: a subsequent packet must never dim an older glyph. */
internal data class RevealBand(val start: Int,val end: Int,val arrivedAt: Long) {
    fun progress(position: Float,now: Long): Float {
        val delay = EDGE_NANOS * ((position-start)/(end-start).coerceAtLeast(1)).coerceIn(0f,1f)
        return ((now-arrivedAt-delay)/FADE_NANOS).coerceIn(0f,1f)
    }
}
internal data class GlyphReveal(val leading: Float,val trailing: Float) {
    val settled get() = leading >= 1f && trailing >= 1f
    // Smoothstep has zero velocity at transparent and fully sharp endpoints.
    fun coverage(progress: Float,softSample: Boolean): Float {
        val p = progress.coerceIn(0f,1f)
        val alpha = p*p*(3f-2f*p)
        val softness = .65f*(1f-p)*(1f-p)
        return alpha * if(softSample) softness/4f else 1f-softness
    }
}
internal data class TextReveal(val bands: List<RevealBand> = emptyList(),val now: Long = 0L,val sourceOffset: Int = 0) {
    fun offset(by: Int) = copy(sourceOffset = sourceOffset+by)
    fun at(index: Int): GlyphReveal? {
        val source = index+sourceOffset
        if(bands.isEmpty() || source < bands.first().start || source >= bands.last().end) return null
        val band = bands.firstOrNull { source >= it.start && source < it.end } ?: return null
        return GlyphReveal(band.progress(source.toFloat(),now),band.progress(source+1f,now)).takeUnless { it.settled }
    }
    fun map(offsets: List<Int>): List<GlyphReveal?> = if(bands.isEmpty()) emptyList() else offsets.map { at(it) }
}
internal data class RevealFrame(val text: String,val reveal: TextReveal = TextReveal())

/** Presentation-only buffering; copy/share and persistence always use the full
 * source. Initial history, replacements, reduced motion and resyncs are instant. */
internal class ProgressiveText(initial: String) {
    private var target = initial
    private var visible = initial.length
    private var streaming = false
    private var lastFrame = 0L
    private var budget = 0.0
    private val arrivals = ArrayDeque<RevealBand>()
    private val characters = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(initial) }
    // A network packet can end halfway through a surrogate pair. Wait for its
    // continuation without drawing a replacement box or running an idle loop.
    private val available get() = target.length-if(streaming && target.lastOrNull()?.isHighSurrogate() == true) 1 else 0
    val pending get() = visible < available || arrivals.isNotEmpty()
    fun update(text: String,active: Boolean,reducedMotion: Boolean = false): RevealFrame {
        if(reducedMotion || !text.startsWith(target) || (!streaming && !active) || text.length-visible > 12_000) {
            target = text; visible = text.length; arrivals.clear(); lastFrame = 0L; budget = 0.0
        } else {
            if(!pending) { lastFrame = 0L; budget = 0.0 }
            target = text
        }
        characters.setText(target)
        streaming = active
        return snapshot(lastFrame)
    }
    fun tick(now: Long): RevealFrame {
        val seconds = if(lastFrame == 0L) 1.0/60 else ((now-lastFrame)/1_000_000_000.0).coerceIn(0.0,.05)
        lastFrame = now
        if(visible < available) {
            // Fractional credit makes 60/90/120 Hz equally paced. A burst is
            // eased over several frames rather than flashing through a large backlog.
            val speed = maxOf(if(streaming) 100.0 else 200.0,(target.length-visible)/.35)
            budget += speed*seconds
            val count = budget.toInt()
            if(count > 0) {
                val candidate = (visible+count).coerceAtMost(available)
                val start = visible
                visible = if(candidate == available || characters.isBoundary(candidate)) candidate else characters.following(candidate).coerceAtMost(available)
                budget = (budget-(visible-start)).coerceAtLeast(0.0)
                arrivals.addLast(RevealBand(start,visible,now))
            }
        }
        while(arrivals.isNotEmpty() && now-arrivals.first().arrivedAt >= FADE_NANOS+EDGE_NANOS) arrivals.removeFirst()
        return snapshot(now)
    }
    private fun snapshot(now: Long) = RevealFrame(target.substring(0,visible),
        if(arrivals.isEmpty()) TextReveal() else TextReveal(arrivals.toList(),now))
}

@Composable internal fun rememberProgressiveText(text: String,streaming: Boolean): RevealFrame {
    // Cached/non-live history is immediate. A newly mounted live response also
    // fades its first packet rather than flashing it at full opacity.
    val initial = remember { if(streaming) "" else text }
    val reveal = remember { ProgressiveText(initial) }
    var frame by remember { mutableStateOf(RevealFrame(initial)) }
    LaunchedEffect(text,streaming) {
        val motion = currentCoroutineContext()[MotionDurationScale]
        frame = reveal.update(text,streaming,(motion?.scaleFactor ?: 1f) == 0f)
        while(reveal.pending) withFrameNanos { now ->
            frame = if((motion?.scaleFactor ?: 1f) == 0f) reveal.update(text,streaming,true) else reveal.tick(now)
        }
    }
    return frame
}

/** The layout holder is read at draw time, AFTER Text's synchronous onTextLayout.
 * Capturing the previous layout in a modifier can flash new text unmasked for a
 * frame, or apply the previous packet's glyph boxes to a newly wrapped line. */
internal class StreamingTextLayout { var value: TextLayoutResult? = null }

/** Five-tap soft focus, confined to the unsettled glyph frontier. The sharp
 * centre gains weight while the four subpixel samples disappear. Weighted
 * source-over offscreen composition preserves premultiplied styled text.
 * No whole-paragraph blur, SDK-31-only RenderEffect, cursor or timer per glyph.
 * Settled content is painted once, outside the mask, with its original styling. */
internal fun Modifier.streamingFade(layout: StreamingTextLayout,glyphs: List<GlyphReveal?>): Modifier {
    if(glyphs.none { it != null && !it.settled }) return this
    return drawWithContent {
        val result = layout.value
        if(result == null || result.layoutInput.text.length != glyphs.size) { drawContent(); return@drawWithContent }
        val canvas = drawContext.canvas
        val clip = canvas.nativeCanvas.clipBounds
        val viewport = Rect(clip.left.toFloat(),clip.top.toFloat(),clip.right.toFloat(),clip.bottom.toFloat())
        val boxes = linkedMapOf<Rect,Pair<GlyphReveal,Boolean>>()
        glyphs.forEachIndexed { index,glyph ->
            if(glyph != null && !glyph.settled) {
                val rect = result.getBoundingBox(index)
                if(rect.width > 0 && rect.overlaps(viewport)) {
                    // Surrogate/combining/ligature code units can share a box.
                    val old = boxes[rect]?.first
                    val merged = if(old == null) glyph else GlyphReveal(maxOf(old.leading,glyph.leading),minOf(old.trailing,glyph.trailing))
                    boxes[rect] = merged to (result.getBidiRunDirection(index) == androidx.compose.ui.text.style.ResolvedTextDirection.Rtl)
                }
            }
        }
        if(boxes.isEmpty()) { drawContent(); return@drawWithContent }
        val path = Path().apply { boxes.keys.forEach { addRect(it) } }
        val bounds = boxes.keys.reduce { a,b -> Rect(minOf(a.left,b.left),minOf(a.top,b.top),maxOf(a.right,b.right),maxOf(a.bottom,b.bottom)) }
        clipPath(path,ClipOp.Difference) { this@drawWithContent.drawContent() }
        val spread = .65.dp.toPx()
        val samples = listOf(Offset.Zero,Offset(-spread,0f),Offset(spread,0f),Offset(0f,-spread),Offset(0f,spread))
        clipPath(path) {
            canvas.saveLayer(bounds,Paint())
            samples.forEachIndexed { sample,offset ->
                canvas.saveLayer(bounds,Paint().apply { blendMode = BlendMode.SrcOver })
                translate(offset.x,offset.y) { this@drawWithContent.drawContent() }
                boxes.forEach { (rect,value) ->
                    val (glyph,rtl) = value
                    val leading = glyph.coverage(glyph.leading,sample != 0)
                    val trailing = glyph.coverage(glyph.trailing,sample != 0)
                    // Source-order gradient also follows RTL lines correctly.
                    val left = if(rtl) trailing else leading; val right = if(rtl) leading else trailing
                    drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f-left),Color.Black.copy(alpha = 1f-right)),rect.left,rect.right),
                        rect.topLeft,rect.size,blendMode = BlendMode.DstOut)
                }
                canvas.restore()
            }
            canvas.restore()
        }
    }
}
