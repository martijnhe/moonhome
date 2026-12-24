package nl.moonhome.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import nl.moonhome.AppEntry
import nl.moonhome.Media

fun Modifier.heightOf(h: Dp) = height(h)

val cardShape = RoundedCornerShape(8.dp)

/** Focus and Select for a single button-like thing. */
@Composable
fun Modifier.press(onFocus: (Boolean) -> Unit, onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier {
    val press = remember { PressTracker() }
    return onFocusChanged { onFocus(it.isFocused); if (!it.isFocused) press.reset() }
        .onKeyEvent {
            it.key.isSelect && press.handle(it.type, it.nativeKeyEvent.repeatCount, onClick, onLongClick)
        }
        .focusable()
}

fun Modifier.focusRing(on: Boolean, shape: Shape = cardShape) =
    if (on) border(2.dp, Color.White, shape) else this

@Composable
fun RowTitle(text: String, note: String? = null) {
    Row(
        Modifier.height(30.dp).padding(start = Moon.rowInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, style = TextStyle(shadow = Moon.textShadow))
        if (note != null) Text(note, fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
    }
}

/** An app as just its icon. The name shows under the one that's selected. */
@Composable
fun AppIcon(app: AppEntry, focused: Boolean, moving: Boolean = false, alwaysName: Boolean = false, size: Dp = Moon.appSize) {
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, tween(150), label = "app")
    val shape = CircleShape
    Column(Modifier.width(size), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(size).scale(scale).clip(shape).background(Moon.surfaceVariant)
                .then(if (moving) Modifier.border(3.dp, Moon.accent, shape) else Modifier.focusRing(focused, shape)),
            contentAlignment = Alignment.Center,
        ) {
            if (app.icon != null) Image(app.icon, app.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(app.label.take(1), fontSize = 34.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            app.label, Modifier.padding(top = 8.dp).height(18.dp).alpha(if (focused) 1f else if (alwaysName) 0.7f else 0f),
            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium,
            style = TextStyle(shadow = Moon.textShadow),
        )
    }
}

/** A Moonfin "Modern" card: a poster that widens into a 16:9 picture on focus. */
@Composable
fun MediaCard(item: Media, focused: Boolean, banner: ImageBitmap? = null) {
    val height = Moon.cardHeight
    val width by animateDpAsState(
        if (focused) height * 16 / 9 else height * 2 / 3,
        tween(300, easing = FastOutSlowInEasing), label = "width",
    )
    val open by animateFloatAsState(if (focused) 1f else 0f, tween(300), label = "open")
    Box(
        Modifier.size(width, height).clip(cardShape).background(Moon.surfaceVariant).focusRing(focused),
        contentAlignment = Alignment.Center,
    ) {
        if (item.poster == null && item.wide == null && banner != null) {
            Image(banner, item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else if (item.poster == null && item.wide == null) {
            Text(
                item.title, Modifier.padding(12.dp), textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold, maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
        }
        AsyncImage(item.poster ?: item.wide, item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (item.wide != null && item.wide != item.poster && open > 0f) {
            AsyncImage(item.wide, null, Modifier.fillMaxSize().alpha(open), contentScale = ContentScale.Crop)
        }
        if (item.packageName != null || item.places.isNotEmpty()) {
            Text(
                item.sourceLabel + if (item.places.size > 1) "  +${item.places.size - 1}" else "",
                Modifier.align(Alignment.TopStart).padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        item.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter).padding(8.dp)) }
    }
}

@Composable
private fun ProgressLine(progress: Float, modifier: Modifier) {
    Box(
        modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.Black.copy(alpha = 0.6f)),
    ) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).height(4.dp).background(Moon.accent))
    }
}

/** "2024 • [PG-13] • 2h 4m • Drama, Comedy", with the rating as a chip. */
@Composable
fun InfoLine(item: Media, size: Int, modifier: Modifier = Modifier) {
    val parts = buildList<Pair<String, Boolean>> {
        item.year?.let { add("$it" to false) }
        item.officialRating?.let { add(it to true) }
        item.runtimeMinutes?.let { add((if (it >= 60) "${it / 60}h ${it % 60}m" else "${it}m") to false) }
        if (item.genres.isNotEmpty()) add(item.genres.take(3).joinToString(", ") to false)
        if (item.places.isNotEmpty()) item.places.forEach { add(it.sourceLabel to true) }
        else if (item.packageName != null) add(item.sourceLabel to true)
    }
    if (parts.isEmpty() && item.communityRating == null) return
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        parts.forEachIndexed { i, (text, chip) ->
            if (i > 0) Text("•", fontSize = size.sp, color = Color.White.copy(alpha = 0.45f))
            Text(
                text,
                if (!chip) Modifier else Modifier
                    .background(Moon.chipFill, RoundedCornerShape(50))
                    .border(1.dp, Moon.chipBorder, RoundedCornerShape(50))
                    .padding(horizontal = 7.dp, vertical = 1.dp),
                fontSize = (if (chip) size - 2 else size).sp, fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.87f), maxLines = 1, style = TextStyle(shadow = Moon.textShadow),
            )
        }
        item.communityRating?.let {
            Icon(Icons.Rounded.Star, null, Modifier.size((size + 3).dp), tint = Moon.star)
            Text("%.1f".format(it), fontSize = size.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The focused card in one line, for the layouts without the big panel. */
@Composable
fun DetailsLine(item: Media) {
    val shadow = TextStyle(shadow = Moon.textShadow)
    Row(Modifier.padding(horizontal = Moon.rowInset), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(item.title, Modifier.widthIn(max = 460.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = shadow)
        if (item.lead.isNotEmpty()) Text(item.lead, Modifier.widthIn(max = 300.dp), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = shadow)
        item.minutesLeft?.let {
            Text(if (it >= 60) "${it / 60}h ${it % 60}m left" else "${it.coerceAtLeast(1)}m left", fontSize = 13.sp, color = Moon.accent, fontWeight = FontWeight.SemiBold)
        }
        InfoLine(item, 12)
    }
}

/** Moonfin's Carousel panel: the focused card's details under its row. */
@Composable
fun DetailsPanel(item: Media) {
    val shape = RoundedCornerShape(17.dp)
    Box(
        Modifier.padding(horizontal = Moon.rowInset).fillMaxWidth().height(Moon.panelHeight).clip(shape)
            .background(if (item.backdrop != null) Moon.panel else Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = if (item.backdrop != null) 0.08f else 0.12f), shape),
    ) {
        if (item.backdrop != null) {
            AsyncImage(
                item.backdrop, null,
                Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.7f).height(Moon.panelHeight),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to Moon.panel, 0.34f to Moon.panel, 0.46f to Moon.panel.copy(alpha = 0.9f),
                        0.6f to Moon.panel.copy(alpha = 0.5f), 0.78f to Moon.panel.copy(alpha = 0f),
                    ),
                ),
            )
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 43.dp).fillMaxWidth(0.54f)) {
            val shadow = TextStyle(shadow = Moon.textShadow)
            Text(
                item.title, fontSize = 38.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = shadow,
            )
            if (item.lead.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(item.lead, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = shadow)
            }
            InfoLine(item, 13, Modifier.padding(top = 9.dp))
            item.minutesLeft?.let {
                Text(
                    if (it >= 60) "${it / 60}h ${it % 60}m left" else "${it.coerceAtLeast(1)}m left",
                    Modifier.padding(top = 9.dp), fontSize = 13.sp, color = Moon.accent, fontWeight = FontWeight.SemiBold,
                )
            }
            if (item.overview.isNotEmpty()) {
                Text(
                    item.overview, Modifier.padding(top = 11.dp), fontSize = 13.sp, lineHeight = 19.sp,
                    color = Color.White.copy(alpha = 0.8f), maxLines = 3, overflow = TextOverflow.Ellipsis, style = shadow,
                )
            }
        }
    }
}

/** A list row in settings and menus: filled white when focused, as in Moonfin. */
@Composable
fun MenuItem(
    text: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    detail: String? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val fill by animateColorAsState(if (focused) Color.White else Color.Transparent, tween(120), label = "fill")
    val ink = if (focused) Color.Black.copy(alpha = 0.87f) else Color.White
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(fill)
            .press({ focused = it }, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, fontSize = 15.sp, color = ink, fontWeight = FontWeight.Medium)
            if (detail != null) Text(detail, fontSize = 12.sp, lineHeight = 16.sp, color = ink.copy(alpha = 0.6f))
        }
        if (value != null) {
            Spacer(Modifier.width(12.dp))
            Text(value, fontSize = 14.sp, color = if (focused) ink else Moon.accent, fontWeight = FontWeight.SemiBold)
        }
    }
}
