package io.github.qwertyklave.readmc.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val NocturneDarkColorScheme = darkColorScheme(
    primary = NocturneColors.PrimaryAccent,
    onPrimary = NocturneColors.TextPrimary,
    primaryContainer = NocturneColors.PrimaryAccent,
    onPrimaryContainer = NocturneColors.TextPrimary,
    secondary = NocturneColors.SecondaryAccent,
    onSecondary = NocturneColors.SurfaceDeep,
    secondaryContainer = NocturneColors.SecondaryContainer,
    onSecondaryContainer = NocturneColors.SecondaryAccent,
    tertiary = NocturneColors.ErrorCoral,
    background = NocturneColors.Background,
    onBackground = NocturneColors.TextPrimary,
    surface = NocturneColors.Surface,
    onSurface = NocturneColors.TextPrimary,
    surfaceVariant = NocturneColors.SurfaceContainerHighest,
    onSurfaceVariant = NocturneColors.TextSecondary,
    outline = NocturneColors.SecondaryAccent,
    outlineVariant = NocturneColors.DividerSubtle,
    error = NocturneColors.ErrorCoral,
    onError = NocturneColors.SurfaceDeep,
    errorContainer = NocturneColors.ErrorContainerBg,
    onErrorContainer = NocturneColors.OnErrorText
)

@Composable
fun ReadMcTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NocturneDarkColorScheme,
        typography = NocturneTypography,
        shapes = NocturneMaterialShapes,
        content = content
    )
}
