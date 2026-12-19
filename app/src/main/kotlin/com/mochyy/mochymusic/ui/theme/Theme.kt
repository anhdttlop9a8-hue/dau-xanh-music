// Theme.kt

package com.mochyy.mochymusic.ui.theme

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.rememberDynamicColorScheme
import com.materialkolor.score.Score
import com.mochyy.mochymusic.modules.skin.ActiveSkin
import com.mochyy.mochymusic.modules.skin.ActiveTheme
import com.mochyy.mochymusic.ui.component.FlickerTap

val DefaultThemeColor = Color(0xFF8E8E8E)

// Dau xanh v2.3.0+ adapts cleanly to system Light and Dark themes (with light/dark Liquid Glass)
const val ForceDarkTheme = false

// hoisted base palettes keep color scheme reference stability across recompositions
private val DarkBaseColorScheme = darkColorScheme(
    primary = Color(0xFF36DA7C),
    onPrimary = Color(0xFF07160E),
    primaryContainer = Color(0xFF143824),
    onPrimaryContainer = Color(0xFFD5FCE6),
    secondary = Color(0xFFB0BDB6),
    onSecondary = Color(0xFF0D1410),
    secondaryContainer = Color(0xFF232B26),
    onSecondaryContainer = Color.White,
    background = Color(0xFF080C0A),
    onBackground = Color.White,
    surface = Color(0xFF0C120F),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF18201C),
    onSurfaceVariant = Color(0xFFC2CEC8),
    surfaceTint = Color(0xFF080C0A),
    surfaceContainerLowest = Color(0xFF050806),
    surfaceContainerLow = Color(0xFF0E1411),
    surfaceContainer = Color(0xFF121916),
    surfaceContainerHigh = Color(0xFF19221E),
    surfaceContainerHighest = Color(0xFF222D28),
    inverseSurface = Color(0xFFF1F5F3),
    inverseOnSurface = Color(0xFF0F1612),
    outline = Color(0xFF3B4A42),
    outlineVariant = Color(0xFF26312B),
)

private val LightBaseColorScheme = lightColorScheme(
    primary = Color(0xFF129954),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8F5E5),
    onPrimaryContainer = Color(0xFF0A2417),
    secondary = Color(0xFF2E3D35),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4ECE7),
    onSecondaryContainer = Color(0xFF121A16),
    background = Color(0xFFF3F6F4),
    onBackground = Color(0xFF0F1612),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F1612),
    surfaceVariant = Color(0xFFE8EEEC),
    onSurfaceVariant = Color(0xFF44544C),
    surfaceTint = Color(0xFFF3F6F4),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7FAF8),
    surfaceContainer = Color(0xFFF0F4F2),
    surfaceContainerHigh = Color(0xFFE7EDE9),
    surfaceContainerHighest = Color(0xFFDDE5E0),
    inverseSurface = Color(0xFF121A16),
    inverseOnSurface = Color(0xFFF3F6F4),
    outline = Color(0xFFC2CEC8),
    outlineVariant = Color(0xFFD8E2DC),
)

@Composable
fun MochyTheme(
    darkTheme: Boolean = ForceDarkTheme,
    pureBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    LookTheme.systemIsDark = darkTheme
    val baseColorScheme = if (darkTheme) DarkBaseColorScheme else LightBaseColorScheme

    val look = ActiveSkin.theme
    val colorScheme = remember(baseColorScheme, pureBlack, darkTheme, look) {
        if (darkTheme && pureBlack) {
            baseColorScheme.pureBlack(true)
        } else {
            baseColorScheme
        }.withLook(look)
    }

    val resolvedFonts = AppFonts.resolvedFonts()
    val typography = remember(resolvedFonts) { appTypography(resolvedFonts) }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = if (LookShapes.square) SquareShapes else DefaultShapes,
    ) {
        // material put its ripple here; a theme that flickers taps puts its flash on every plain tap instead
        if (look?.flickerPress == true) {
            CompositionLocalProvider(LocalIndication provides FlickerTap) {
                ProvideTextStyle(value = typography.bodyLarge, content = content)
            }
        } else {
            ProvideTextStyle(
                value = typography.bodyLarge,
                content = content
            )
        }
    }
}

fun Bitmap.extractThemeColor(): Color {
    val colorsToPopulation = Palette.from(this)
        .maximumColorCount(8)
        .generate()
        .swatches
        .associate { it.rgb to it.population }
    val rankedColors = Score.score(colorsToPopulation)
    return Color(rankedColors.first())
}

fun Bitmap.extractGradientColors(): List<Color> {
    val extractedColors = Palette.from(this)
        .maximumColorCount(64)
        .generate()
        .swatches
        .associate { it.rgb to it.population }

    val orderedColors = Score.score(extractedColors, 2, 0xff4285f4.toInt(), true)
        .sortedByDescending { Color(it).luminance() }

    return if (orderedColors.size >= 2)
        listOf(Color(orderedColors[0]), Color(orderedColors[1]))
    else
        listOf(Color(0xFF595959), Color(0xFF0D0D0D))
}

private val DefaultShapes = Shapes()

// material's own cards, sheets, fields and dialogs under a theme that squares every corner
private val SquareShapes = Shapes(
    extraSmall = RoundedCornerShape(0),
    small = RoundedCornerShape(0),
    medium = RoundedCornerShape(0),
    large = RoundedCornerShape(0),
    extraLarge = RoundedCornerShape(0),
)

// a look's theme colours laid over mochy's dark scheme, each one it leaves out stays mochy's
private fun ColorScheme.withLook(look: ActiveTheme?): ColorScheme {
    look ?: return this
    // the locals are named apart from the theme's colours, or the lambdas below would read a local instead of the theme
    val paper = look.color { background } ?: background
    val sheet = look.color { surface } ?: look.color { background } ?: surface
    val text = look.color { ink } ?: onSurface
    val soft = look.color { muted } ?: onSurfaceVariant
    val lit = look.color { accent } ?: primary
    val edge = look.color { line } ?: outline
    // containers stay pure surface when pure outline is on (no grey wash), or low-alpha ink over surface otherwise
    val pureOutline = look.theme.outline.value > 0f
    val container = if (pureOutline) sheet else text.copy(alpha = 0.16f).compositeOver(sheet)
    return copy(
        primary = lit,
        onPrimary = paper,
        primaryContainer = container,
        onPrimaryContainer = text,
        secondary = soft,
        onSecondary = paper,
        secondaryContainer = container,
        onSecondaryContainer = text,
        tertiary = lit,
        onTertiary = paper,
        background = paper,
        onBackground = text,
        surface = sheet,
        onSurface = text,
        surfaceVariant = sheet,
        onSurfaceVariant = soft,
        surfaceTint = sheet,
        surfaceContainerLowest = sheet,
        surfaceContainerLow = sheet,
        surfaceContainer = sheet,
        surfaceContainerHigh = container,
        surfaceContainerHighest = container,
        inverseSurface = text,
        inverseOnSurface = paper,
        outline = edge,
        outlineVariant = if (pureOutline) edge else soft,
    )
}

fun ColorScheme.pureBlack(apply: Boolean) =
    if (apply) copy(
        surface = Color.Black,
        background = Color.Black
    ) else this

val ColorSaver = object : Saver<Color, Int> {
    override fun restore(value: Int): Color = Color(value)
    override fun SaverScope.save(value: Color): Int = value.toArgb()
}
