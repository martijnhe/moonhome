package nl.moonhome.ui

import android.text.format.DateFormat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import nl.moonhome.Media
import java.util.Date
import java.util.Locale

private const val SLIDE_MS = 30_000L

/**
 * Moonfin's screensaver: slow-zooming pictures from your own library, dimmed.
 * Logo and clock change corners with every slide, so nothing burns in.
 */
@Composable
fun Screensaver(slides: List<Media>, dim: Int) {
    var turn by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(SLIDE_MS); turn++ } }
    val slide = if (slides.isEmpty()) null else slides[turn % slides.size]
    val swapped = turn % 2 == 1

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (slide == null) {
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF12283A), Color.Black))))
        } else Crossfade(slide, animationSpec = tween(1_000), label = "slide") { item ->
            val zoom = remember { Animatable(1f) }
            LaunchedEffect(Unit) { zoom.animateTo(1.1f, tween(SLIDE_MS.toInt() + 1_000, easing = LinearEasing)) }
            AsyncImage(
                item.backdrop, null, Modifier.fillMaxSize().graphicsLayer { scaleX = zoom.value; scaleY = zoom.value },
                contentScale = ContentScale.Crop,
            )
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (slide == null) 0f else dim / 100f)))

        val edge = Modifier.padding(horizontal = 48.dp, vertical = 40.dp)
        if (slide != null) {
            Box(Modifier.align(if (swapped) Alignment.TopEnd else Alignment.BottomStart).then(edge)) {
                if (slide.logo != null) {
                    AsyncImage(
                        slide.logo, slide.title, Modifier.size(280.dp, 110.dp), contentScale = ContentScale.Fit,
                        alignment = if (swapped) Alignment.TopEnd else Alignment.BottomStart,
                    )
                } else Text(slide.title, fontSize = 36.sp, fontWeight = FontWeight.Bold, style = TextStyle(shadow = Moon.textShadow))
            }
        }
        val corners = listOf(Alignment.BottomEnd, Alignment.TopStart, Alignment.BottomStart, Alignment.TopEnd)
        val corner = if (slide == null) corners[turn % 4] else if (swapped) Alignment.TopStart else Alignment.BottomEnd
        Clock(Modifier.align(corner).then(edge), if (corner == Alignment.BottomEnd || corner == Alignment.TopEnd) Alignment.End else Alignment.Start)
    }
}

@Composable
private fun Clock(modifier: Modifier, side: Alignment.Horizontal) {
    val context = LocalContext.current
    val now by produceState(Date()) {
        while (true) { delay(60_000 - System.currentTimeMillis() % 60_000); value = Date() }
    }
    val shadow = TextStyle(shadow = Moon.textShadow)
    Column(modifier, horizontalAlignment = side) {
        Text(DateFormat.getTimeFormat(context).format(now), fontSize = 56.sp, fontWeight = FontWeight.Light, color = Color.White.copy(0.9f), style = shadow)
        Text(
            DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), now).toString(),
            fontSize = 18.sp, color = Color.White.copy(0.75f), style = shadow,
        )
    }
}
