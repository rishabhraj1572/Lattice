package app.lattice.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/** Reference-led neutral system. Accent is reserved for actionable controls, not prose. */
val Pine = Color(0xFF3F65ED)
internal data class MessageColors(val bubble: Color,val onBubble: Color,val pulse: Color)
internal val LightMessageColors = MessageColors(Color(0xFFECF2FE),Color(0xFF171717),Color(0xFF3566EF))
internal val DarkMessageColors = MessageColors(Color(0xFF020562),Color(0xFFF2F4FF),Color(0xFF9AB8FF))
internal val LocalMessageColors = staticCompositionLocalOf { LightMessageColors }
internal val UnreadBlue = Color(0xFF3566EF)
private val Light = lightColorScheme(
    primary = Pine,onPrimary = Color.White,primaryContainer = Color(0xFFEDF0FF),onPrimaryContainer = Color(0xFF253978),
    secondary = Color(0xFF505050),onSecondary = Color.White,secondaryContainer = Color(0xFFEEEEEE),onSecondaryContainer = Color(0xFF202020),
    background = Color(0xFFFCFDFD),onBackground = Color(0xFF171717),surface = Color(0xFFFCFDFD),onSurface = Color(0xFF171717),
    surfaceContainer = Color(0xFFF4F4F4),surfaceContainerLow = Color(0xFFF8F8F8),surfaceContainerHigh = Color(0xFFEAEAEA),
    surfaceVariant = Color(0xFFF3F3F3),onSurfaceVariant = Color(0xFF747474),outline = Color(0xFF989898),outlineVariant = Color(0xFFE5E5E5),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF87A4FF),onPrimary = Color(0xFF132550),primaryContainer = Color(0xFF263359),onPrimaryContainer = Color(0xFFDDE4FF),
    secondary = Color(0xFFCCCCCC),onSecondary = Color(0xFF202020),secondaryContainer = Color(0xFF333333),onSecondaryContainer = Color(0xFFF2F2F2),
    background = Color(0xFF171717),onBackground = Color(0xFFECECEC),surface = Color(0xFF171717),onSurface = Color(0xFFECECEC),
    surfaceContainer = Color(0xFF262626),surfaceContainerLow = Color(0xFF202020),surfaceContainerHigh = Color(0xFF333333),
    surfaceVariant = Color(0xFF282828),onSurfaceVariant = Color(0xFFA3A3A3),outline = Color(0xFF727272),outlineVariant = Color(0xFF3A3A3A),
)
@Composable fun LatticeTheme(mode: String,textSize: String,content: @Composable () -> Unit) {
    val dark = mode == "Dark" || mode == "System" && isSystemInDarkTheme()
    val view = LocalView.current
    if(!view.isInEditMode) SideEffect {
        (view.context as? Activity)?.let { activity ->
            WindowCompat.getInsetsController(activity.window,view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val extra = if(textSize == "Large") 2 else 0
    CompositionLocalProvider(LocalMessageColors provides if(dark) DarkMessageColors else LightMessageColors) {
    MaterialTheme(colorScheme = if(dark) Dark else Light,typography = Typography(
        bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif,fontSize = (16+extra).sp,lineHeight = (25+extra).sp),
        bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif,fontSize = (14+extra).sp,lineHeight = (21+extra).sp),
        titleLarge = TextStyle(fontFamily = FontFamily.SansSerif,fontSize = 22.sp,fontWeight = FontWeight.SemiBold,letterSpacing = (-0.5).sp),
        titleMedium = TextStyle(fontFamily = FontFamily.SansSerif,fontSize = 18.sp,lineHeight = 25.sp,fontWeight = FontWeight.SemiBold,letterSpacing = (-0.25).sp),
        headlineLarge = TextStyle(fontSize = 34.sp,lineHeight = 41.sp,fontWeight = FontWeight.SemiBold,letterSpacing = (-1.2).sp),
        labelLarge = TextStyle(fontSize = 14.sp,fontWeight = FontWeight.Medium),
    ),content = content)
    }
}
