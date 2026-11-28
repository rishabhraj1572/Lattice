package app.lattice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Non-interactive, theme-aware scrim behind the floating composer. Its clear
 * edge matches the list's bottom padding, keeping the final line fully readable. */
@Composable internal fun ConversationBottomFade(height: Dp,modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.background
    val stop = (20.dp / height.coerceAtLeast(1.dp)).coerceIn(.01f,1f)
    Box(modifier.testTag("Conversation bottom fade").fillMaxWidth().height(height).background(Brush.verticalGradient(
        0f to background.copy(alpha = 0f),stop to background,1f to background)))
}
