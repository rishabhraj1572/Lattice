package app.lattice.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

/** Incoming-response wait only; history/cache fetches keep their existing skeletons. */
@Composable internal fun ResponsePulse() {
    val transition = rememberInfiniteTransition(label = "Response pulse")
    val scale by transition.animateFloat(.55f,1f,infiniteRepeatable(tween(650,easing = FastOutSlowInEasing),RepeatMode.Reverse),label = "Pulse size")
    val color = LocalMessageColors.current.pulse
    Canvas(Modifier.padding(vertical = 12.dp).size(24.dp).semantics {
        contentDescription = "Waiting for response"
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }) { drawCircle(color,radius = size.minDimension * .375f * scale) }
}

/** One shared animation per placeholder group; no infinite work once content arrives. */
@Composable internal fun LoadingSkeleton(history: Boolean = false) {
    val transition = rememberInfiniteTransition(label = "Loading shimmer")
    val progress by transition.animateFloat(-1f,2f,infiniteRepeatable(tween(1200,easing = LinearEasing)),label = "Shimmer sweep")
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlight = MaterialTheme.colorScheme.surface
    fun Modifier.shimmer() = clip(RoundedCornerShape(8.dp)).background(base).drawBehind {
        val x = size.width * progress
        drawRect(Brush.linearGradient(listOf(base,highlight,base),Offset(x-size.width*.6f,0f),Offset(x+size.width*.6f,size.height)))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = if(history) 20.dp else 0.dp,vertical = 14.dp)
        .clearAndSetSemantics { contentDescription = if(history) "Loading conversation history" else "Loading chat messages"; liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(if(history) 10.dp else 12.dp)) {
        Box(Modifier.fillMaxWidth(if(history) .78f else .65f).height(if(history) 16.dp else 20.dp).shimmer())
        Box(Modifier.fillMaxWidth(if(history) .45f else .95f).height(14.dp).shimmer())
        if(!history) Box(Modifier.fillMaxWidth(.8f).height(14.dp).shimmer())
    }
}
