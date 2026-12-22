package dev.foldcam.remote.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import dev.foldcam.remote.design.FoldColors

private val colors =
    darkColorScheme(
        primary = FoldColors.Signal,
        onPrimary = Color.Black,
        background = FoldColors.Black,
        onBackground = FoldColors.Text,
        surface = FoldColors.Black,
        onSurface = FoldColors.Text,
        surfaceVariant = FoldColors.Panel,
        onSurfaceVariant = FoldColors.Muted,
        outline = FoldColors.Muted,
    )

@Composable
fun FoldCamTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)
