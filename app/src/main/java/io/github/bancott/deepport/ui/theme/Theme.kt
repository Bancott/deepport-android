package io.github.bancott.deepport.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalDsColors = staticCompositionLocalOf { DsLightColors }

private val LightScheme = lightColorScheme(
    primary = DsLightColors.primary,
    onPrimary = DsLightColors.onPrimary,
    primaryContainer = DsLightColors.bg,
    onPrimaryContainer = DsLightColors.primary,
    background = DsLightColors.bg,
    onBackground = DsLightColors.textPrimary,
    surface = DsLightColors.surface1,
    onSurface = DsLightColors.textPrimary,
    surfaceVariant = DsLightColors.chipBg,
    onSurfaceVariant = DsLightColors.textSecondary,
    outline = DsLightColors.outline,
    outlineVariant = DsLightColors.outline,
    error = DsLightColors.danger,
    onError = Color.White,
    scrim = Color.Black,
)

private val DarkScheme = darkColorScheme(
    primary = DsDarkColors.primary,
    onPrimary = DsDarkColors.onPrimary,
    primaryContainer = DsDarkColors.bg,
    onPrimaryContainer = DsDarkColors.primary,
    background = DsDarkColors.bg,
    onBackground = DsDarkColors.textPrimary,
    surface = DsDarkColors.surface1,
    onSurface = DsDarkColors.textPrimary,
    surfaceVariant = DsDarkColors.chipBg,
    onSurfaceVariant = DsDarkColors.textSecondary,
    outline = DsDarkColors.outline,
    outlineVariant = DsDarkColors.outline,
    error = DsDarkColors.danger,
    onError = Color.White,
    scrim = Color.Black,
)

@Composable
fun DeepSeekTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    /** 用户在「设置 → 字体」里选的字体；null 表示跟随系统 */
    fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    /** 全局正文加粗（问候语不受影响） */
    boldText: Boolean = false,
    /**
     * 继承上层已经算好的字号/字体表。
     * Dialog 是独立窗口，重提供主题时若继续用默认字体，就会丢掉用户的自定义字体，
     * 所以弹窗里必须传 true。
     */
    inheritTextStyles: Boolean = false,
    content: @Composable () -> Unit,
) {
    val ds = if (darkTheme) DsDarkColors else DsLightColors
    val scheme = if (darkTheme) DarkScheme else LightScheme
    val styles = if (inheritTextStyles) {
        LocalDsTextStyles.current
    } else {
        androidx.compose.runtime.remember(fontFamily, boldText) {
            dsTextStyles(fontFamily ?: androidx.compose.ui.text.font.FontFamily.Default, boldText)
        }
    }
    CompositionLocalProvider(
        LocalDsColors provides ds,
        LocalDsTextStyles provides styles,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = DsTypography,
            shapes = DsShapes,
            content = content,
        )
    }
}

object DsTheme {
    val colors: DsColors
        @Composable @ReadOnlyComposable get() = LocalDsColors.current
}
