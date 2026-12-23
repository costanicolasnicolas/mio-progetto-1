package it.voxlibro.app.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import it.voxlibro.app.R
import it.voxlibro.app.data.ThemeMode

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun lit(w: Int) = Font(R.font.literata, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
/** Literata: disegnata per la lettura di libri su schermo. */
val Literata = FontFamily(lit(400), lit(500), lit(600))

private val Light = lightColorScheme(
    primary = Color(0xFF17493B), onPrimary = Color.White, primaryContainer = Color(0xFFCFE6DC), onPrimaryContainer = Color(0xFF06281E),
    secondary = Color(0xFFB4572A), onSecondary = Color.White, secondaryContainer = Color(0xFFFBE0D2), onSecondaryContainer = Color(0xFF4A1D07),
    background = Color(0xFFF6F8F6), onBackground = Color(0xFF14201B), surface = Color(0xFFF6F8F6), onSurface = Color(0xFF14201B),
    surfaceVariant = Color(0xFFE3EAE6), onSurfaceVariant = Color(0xFF4A5A53), surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainer = Color(0xFFEDF2EF),
    surfaceContainerHigh = Color(0xFFE6EDE9), surfaceContainerHighest = Color(0xFFDFE7E3), outline = Color(0xFF75857E), outlineVariant = Color(0xFFC9D4CE), error = Color(0xFFB3261E),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8CCFB6), onPrimary = Color(0xFF05372A), primaryContainer = Color(0xFF1E4F40), onPrimaryContainer = Color(0xFFCFE6DC),
    secondary = Color(0xFFF2A074), onSecondary = Color(0xFF4A1D07), secondaryContainer = Color(0xFF6B3417), onSecondaryContainer = Color(0xFFFBE0D2),
    background = Color(0xFF0D1512), onBackground = Color(0xFFE1E9E5), surface = Color(0xFF0D1512), onSurface = Color(0xFFE1E9E5),
    surfaceVariant = Color(0xFF26322D), onSurfaceVariant = Color(0xFFA9B8B1), surfaceContainerLowest = Color(0xFF09100D), surfaceContainerLow = Color(0xFF141E1A), surfaceContainer = Color(0xFF18231F),
    surfaceContainerHigh = Color(0xFF1F2B26), surfaceContainerHighest = Color(0xFF283530), outline = Color(0xFF7E8E87), outlineVariant = Color(0xFF33413B), error = Color(0xFFF2B8B5),
)

@Composable
fun VoxTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        (view.context as? Activity)?.window?.let { w ->
            w.decorView.setBackgroundColor((if (dark) 0xFF0D1512 else 0xFFF6F8F6).toInt())
            WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
        }
    }
    val base = Typography()
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(20.dp)),
        typography = base.copy(
            headlineLarge = TextStyle(fontFamily = Literata, fontWeight = FontWeight.Medium, fontSize = 32.sp, lineHeight = 38.sp),
            headlineSmall = TextStyle(fontFamily = Literata, fontWeight = FontWeight.Medium, fontSize = 23.sp, lineHeight = 29.sp),
            titleLarge = TextStyle(fontFamily = Literata, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp),
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        ),
        content = content,
    )
}
