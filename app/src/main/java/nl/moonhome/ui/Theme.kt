package nl.moonhome.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Moonfin's default theme. */
object Moon {
    val background = Color(0xFF101010)
    val surface = Color(0xFF1A1A1A)
    val surfaceVariant = Color(0xFF252525)
    val button = Color(0xFF2A2A2A)
    val inputBorder = Color(0xFF404040)
    val accent = Color(0xFF00A4DC)
    val error = Color(0xFFCF6679)
    /** Moonfin's "gray" overlay, behind the navbar and the hero's info card. */
    val overlay = Color(0xFF6B7280)
    val panel = Color(0xFF101218)
    val chipBorder = Color(0x558EC8F0)
    val chipFill = Color(0x1F8EC8F0)
    val star = Color(0xFFFFC107)

    val rowInset = 16.dp
    val cardSpacing = 16.dp
    val cardHeight = 180.dp
    val appSize = 88.dp
    val appRowHeight = 122.dp
    val toolbarHeight = 95.dp
    val panelHeight = 288.dp

    val textShadow = Shadow(Color.Black.copy(alpha = 0.54f), blurRadius = 6f)
}

/**
 * Lays everything out on Moonfin's TV canvas, 1150 units wide, whatever
 * density the television reports.
 */
@Composable
fun TvCanvas(content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalDensity provides Density(constraints.maxWidth / 1150f, 1f),
            LocalContentColor provides Color.White,
            LocalTextStyle provides TextStyle(color = Color.White, fontSize = 14.sp),
            content = content,
        )
    }
}

val Key.isSelect
    get() = this == Key.DirectionCenter || this == Key.Enter || this == Key.NumPadEnter || this == Key.ButtonA
