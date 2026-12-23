@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalTextApi::class)

package app.kino.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.kino.R

/** Google Sans Flex with fully rounded terminals, as in Material 3 Expressive. */
private val rounded = FontFamily(
    listOf(400, 500, 600, 700).map {
        Font(R.font.google_sans_flex, FontWeight(it), variationSettings = FontVariation.Settings(
            FontVariation.weight(it), FontVariation.Setting("ROND", 100f)))
    },
)

private val typography = Typography().run {
    fun TextStyle.r(weight: FontWeight? = null) = copy(fontFamily = rounded, fontWeight = weight ?: fontWeight)
    val strong = FontWeight(600)
    copy(
        displayLarge = displayLarge.r(), displayMedium = displayMedium.r(), displaySmall = displaySmall.r(strong),
        headlineLarge = headlineLarge.r(), headlineMedium = headlineMedium.r(), headlineSmall = headlineSmall.r(),
        titleLarge = titleLarge.r(), titleMedium = titleMedium.r(), titleSmall = titleSmall.r(),
        bodyLarge = bodyLarge.r(), bodyMedium = bodyMedium.r(), bodySmall = bodySmall.r(),
        labelLarge = labelLarge.r(), labelMedium = labelMedium.r(), labelSmall = labelSmall.r(),
        displayLargeEmphasized = displayLargeEmphasized.r(), displayMediumEmphasized = displayMediumEmphasized.r(strong),
        displaySmallEmphasized = displaySmallEmphasized.r(strong), headlineLargeEmphasized = headlineLargeEmphasized.r(strong),
        headlineMediumEmphasized = headlineMediumEmphasized.r(strong), headlineSmallEmphasized = headlineSmallEmphasized.r(strong),
        titleLargeEmphasized = titleLargeEmphasized.r(strong), titleMediumEmphasized = titleMediumEmphasized.r(strong),
        titleSmallEmphasized = titleSmallEmphasized.r(strong), bodyLargeEmphasized = bodyLargeEmphasized.r(),
        bodyMediumEmphasized = bodyMediumEmphasized.r(), bodySmallEmphasized = bodySmallEmphasized.r(),
        labelLargeEmphasized = labelLargeEmphasized.r(strong), labelMediumEmphasized = labelMediumEmphasized.r(strong),
        labelSmallEmphasized = labelSmallEmphasized.r(strong),
    )
}

@Composable
fun KinoTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialExpressiveTheme(
        colorScheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context),
        motionScheme = MotionScheme.expressive(),
        typography = typography,
        content = content,
    )
}

/** Hands the phone's Material You colours to the web page. */
fun webTheme(context: Context): String {
    fun Color.css() = "#%06x".format(java.util.Locale.ROOT, toArgb() and 0xffffff)
    fun ColorScheme.css() = listOf(
        "primary" to primary, "on-primary" to onPrimary, "primary-container" to primaryContainer, "on-primary-container" to onPrimaryContainer,
        "secondary-container" to secondaryContainer, "on-secondary-container" to onSecondaryContainer,
        "tertiary-container" to tertiaryContainer, "on-tertiary-container" to onTertiaryContainer,
        "error" to error, "error-container" to errorContainer, "on-error-container" to onErrorContainer,
        "surface" to surface, "on-surface" to onSurface, "on-surface-variant" to onSurfaceVariant, "outline-variant" to outlineVariant,
        "surface-container" to surfaceContainer, "surface-container-high" to surfaceContainerHigh, "surface-container-highest" to surfaceContainerHighest,
        "inverse-surface" to inverseSurface, "inverse-on-surface" to inverseOnSurface,
    ).joinToString("") { (k, v) -> "--$k:${v.css()};" }
    return ":root{${dynamicLightColorScheme(context).css()}}\n@media (prefers-color-scheme:dark){:root{${dynamicDarkColorScheme(context).css()}}}\n"
}
