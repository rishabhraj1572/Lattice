package app.lattice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag

/** Non-interactive scrim: content vanishes under the floating header without
 * deleting messages, blocking scroll gestures or fading the controls themselves. */
@Composable internal fun ConversationTopFade(height: Dp,modifier: Modifier = Modifier,solidHeight: Dp = height * .65f) {
    val background = MaterialTheme.colorScheme.background
    val stop = (solidHeight / height.coerceAtLeast(1.dp)).coerceIn(0f,.95f)
    Box(modifier.testTag("Conversation top fade").fillMaxWidth().height(height).background(Brush.verticalGradient(
        0f to background,stop to background,1f to background.copy(alpha = 0f))))
}
