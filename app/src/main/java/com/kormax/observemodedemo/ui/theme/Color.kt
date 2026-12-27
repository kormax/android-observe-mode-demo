package com.kormax.observemodedemo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.MaterialColors

val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)

val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)

val Warning = Color(0xFFFFB300)

/** Share of the base color in a container of the dark theme. */
private const val DARK_CONTAINER_TINT = 0.4f

/** Container and content colors tinted with [color] for the current theme. */
@Composable
fun tintedContainerColors(color: Color): Pair<Color, Color> {
    val neutralColor = MaterialTheme.colorScheme.surfaceBright
    val darkTheme = isSystemInDarkTheme()
    return remember(color, darkTheme, neutralColor) {
        val roles = MaterialColors.getColorRoles(color.toArgb(), !darkTheme)
        val container = Color(roles.accentContainer)
        val containerColor =
            if (darkTheme) lerp(neutralColor, container, DARK_CONTAINER_TINT) else container
        containerColor to Color(roles.onAccentContainer)
    }
}
