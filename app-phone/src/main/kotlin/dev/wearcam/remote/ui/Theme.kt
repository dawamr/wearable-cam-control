package dev.wearcam.remote.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import dev.wearcam.remote.design.WearCamColors

private val colors =
    darkColorScheme(
        primary = WearCamColors.Signal,
        onPrimary = Color.Black,
        background = WearCamColors.Black,
        onBackground = WearCamColors.Text,
        surface = WearCamColors.Black,
        onSurface = WearCamColors.Text,
        surfaceVariant = WearCamColors.Panel,
        onSurfaceVariant = WearCamColors.Muted,
        outline = WearCamColors.Muted,
    )

@Composable
fun WearCamTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)
