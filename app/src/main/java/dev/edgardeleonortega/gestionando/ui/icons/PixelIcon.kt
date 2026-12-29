package dev.edgardeleonortega.gestionando.ui.icons

import androidx.compose.foundation.Image
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Replaces Material's Icon. Pixel icons have their own colors, so only the alpha of [tint] is
 * used (for disabled buttons).
 */
@Composable
fun PixelIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") tint: Color = Color.Unspecified,
) {
    Image(
        imageVector = imageVector,
        contentDescription = contentDescription,
        modifier = modifier,
        alpha = LocalContentColor.current.alpha,
    )
}
