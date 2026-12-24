package nl.moonhome.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Recommend
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import nl.moonhome.AppEntry
import nl.moonhome.HomeLayout
import nl.moonhome.HomeModel
import nl.moonhome.Library
import nl.moonhome.Media
import nl.moonhome.MediaRow
import java.util.Date

/** What the home screen asks its activity to do. */
interface HomeActions {
    fun open(app: AppEntry)
    fun open(item: Media)
    fun open(library: Library)
    fun menu(app: AppEntry)
    fun menu(item: Media)
    fun showApps()
    fun showSearch()
    fun showSettings()
    fun showConnect()
}

/** Focus and scroll, kept while other screens are on top. */
class HomeState {
    val scroll = ScrollState(0)
    val rowStates = mutableStateMapOf<String, RowState>()
    val toolbar = FocusRequester()
    var current by mutableStateOf(APPS)
    var slide by mutableIntStateOf(0)
    /** Showing the For You tab instead of the home rows. */
    var forYou by mutableStateOf(false)
    /** Package being moved along the apps row, if any. */
    var moving by mutableStateOf<String?>(null)

    fun row(key: String) = rowStates.getOrPut(key) { RowState() }

    /** A panel or menu is on top. Home may still change underneath, but must not take focus. */
    var covered by mutableStateOf(false)

    fun focus(key: String) {
        if (!covered) runCatching { (if (key.isEmpty()) toolbar else row(key).focus).requestFocus() }
    }

    /** Back to how Home looks when it's first opened. */
    fun reset() {
        moving = null
        forYou = false
        rowStates.values.forEach { it.index = 0 }
        current = APPS
        focus(APPS)
    }

    companion object {
        const val HERO = "hero"
        const val APPS = "apps"
        const val CONNECT = "connect"
    }
}

@Composable
fun Home(model: HomeModel, state: HomeState, actions: HomeActions) {
    val featured = model.featured
    val layout = model.layout
    val forYou = state.forYou
    val hero = !forYou && layout == HomeLayout.Moonfin && model.showHero && featured.isNotEmpty()
    val rows = if (forYou) model.picks.orEmpty() else model.rows
    val connect = !forYou && model.session == null
    /** Rows above the apps: Continue Watching, in the compact layout. */
    val (above, below) = rows.partition { !forYou && layout == HomeLayout.Compact && it.key == "continue" }
    val sections = remember(hero, rows, connect, layout, forYou) {
        buildList {
            if (hero) add(HomeState.HERO)
            above.forEach { add(it.key) }
            if (!forYou) add(HomeState.APPS)
            if (connect) add(HomeState.CONNECT)
            below.forEach { add(it.key) }
        }
    }
    val tops = remember { mutableStateMapOf<String, Float>() }
    /** Where the page starts. Empty while For You has no rows, which leaves the top bar. */
    val anchor = if (forYou) sections.firstOrNull().orEmpty() else HomeState.APPS
    val current = if (state.current in sections) state.current else anchor
    val density = LocalDensity.current
    val navbar = with(density) { (Moon.toolbarHeight - 6.dp).toPx() }

    fun step(from: String, by: Int) {
        val next = sections.indexOf(from) + by
        if (next < 0) runCatching { state.toolbar.requestFocus() }
        else sections.getOrNull(next)?.let(state::focus)
    }

    // Switched in Settings: start the new layout from its apps.
    LaunchedEffect(layout) { if (state.covered && !state.forYou) state.current = HomeState.APPS }

    // A refresh can take away the row that had focus.
    LaunchedEffect(sections, state.covered) {
        if (!state.covered && state.current !in sections) {
            state.current = anchor
            // For You opens from the top bar and fills in under it; don't pull focus down.
            if (forYou) return@LaunchedEffect
            delay(50)
            state.focus(HomeState.APPS)
        }
    }

    val top = sections.indexOf(current) <= sections.indexOf(anchor)
    LaunchedEffect(current, tops[current]) {
        state.scroll.animateScrollTo(
            if (top) 0 else ((tops[current] ?: return@LaunchedEffect) - navbar).toInt().coerceAtLeast(0),
            tween(380),
        )
    }

    if (featured.isNotEmpty()) {
        LaunchedEffect(state.slide, featured.size, top) {
            delay(10_000)
            if (top) state.slide = (state.slide + 1) % featured.size
        }
    }
    val slide = featured.getOrNull(state.slide.coerceIn(0, (featured.size - 1).coerceAtLeast(0)))
    val focusedItem = rows.firstOrNull { it.key == current }?.let { row ->
        row.items.getOrNull(state.row(row.key).index.coerceIn(0, row.items.size - 1))
    }

    BackHandler {
        if (state.moving != null) state.moving = null
        else if (forYou && current != anchor) { state.current = anchor; state.focus(anchor) }
        else if (current != HomeState.APPS || state.row(HomeState.APPS).index > 0) state.reset()
    }

    @Composable fun row(row: MediaRow) {
        Section(row.key, sections, current, tops) {
            RowTitle(row.title, model.problem.takeIf { row == rows.first() })
            LockedRow(
                state.row(row.key), row.items, { it.key }, Moon.cardHeight,
                onUp = { step(row.key, -1) }, onDown = { step(row.key, 1) },
                onFocused = { state.current = row.key },
                onLongClick = { actions.menu(it) }, onClick = { actions.open(it) },
            ) { item, focused ->
                MediaCard(item, focused, model.apps.firstOrNull { it.packageName == item.packageName }?.banner)
            }
            val big = layout == HomeLayout.Moonfin
            Spacer(Modifier.height(if (big) 14.dp else 8.dp))
            Box(Modifier.height(if (big) Moon.panelHeight else 26.dp)) {
                if (current == row.key && focusedItem != null) {
                    Crossfade(focusedItem, animationSpec = tween(200), label = "panel") { if (big) DetailsPanel(it) else DetailsLine(it) }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Moon.background)) {
        Backdrop(if (top && focusedItem == null) slide?.backdrop.takeIf { hero } else focusedItem?.backdrop, scrim = !top || focusedItem != null)

        Column(Modifier.fillMaxSize().verticalScroll(state.scroll, enabled = false)) {
            if (hero && slide != null) {
                Hero(
                    slide, state, featured.size,
                    onUp = { step(HomeState.HERO, -1) }, onDown = { step(HomeState.HERO, 1) },
                    onClick = { actions.open(slide) },
                )
            } else Spacer(Modifier.height(Moon.toolbarHeight + 8.dp))

            above.forEach { row(it) }

            if (!forYou) Section(HomeState.APPS, sections, current, tops) {
                val size = if (layout == HomeLayout.Simple) 128.dp else Moon.appSize
                RowTitle("Apps", if (state.moving != null) "Left and right to move, OK when done" else null)
                LockedRow(
                    state.row(HomeState.APPS), model.homeApps, { it.packageName }, size + 34.dp,
                    onUp = { step(HomeState.APPS, -1) }, onDown = { state.moving = null; step(HomeState.APPS, 1) },
                    onFocused = { state.current = HomeState.APPS },
                    onSideways = { by ->
                        state.moving?.let { state.row(HomeState.APPS).index = model.moveApp(it, by).coerceAtLeast(0); true } ?: false
                    },
                    onLongClick = { actions.menu(it) },
                    onClick = { if (state.moving != null) state.moving = null else actions.open(it) },
                ) { app, focused -> AppIcon(app, focused, moving = state.moving == app.packageName, size = size) }
            }

            if (connect) Section(HomeState.CONNECT, sections, current, tops) {
                RowTitle(if (rows.isEmpty()) "Continue Watching" else "Jellyfin")
                LockedRow(
                    state.row(HomeState.CONNECT), listOf(Unit), { "connect" }, 90.dp,
                    onUp = { step(HomeState.CONNECT, -1) }, onDown = { step(HomeState.CONNECT, 1) },
                    onFocused = { state.current = HomeState.CONNECT }, onClick = { actions.showConnect() },
                ) { _, focused -> ConnectCard(focused) }
            }

            below.forEach { row(it) }
            if (forYou && rows.isEmpty()) Text(
                if (model.picks == null) "Looking for something to watch…" else "Nothing yet. Connect Jellyfin in Settings, or open your streaming apps once so they can add their rows.",
                Modifier.padding(Moon.rowInset), fontSize = 16.sp, color = Color.White.copy(alpha = 0.7f),
            )
            if (rows.isEmpty() && model.problem != null) {
                Text(model.problem!!, Modifier.padding(Moon.rowInset), color = Color.White.copy(alpha = 0.7f))
            }
            Spacer(Modifier.height(220.dp))
        }

        Toolbar(model, state, actions, onDown = { state.focus(current) })
    }
}

/** One row of Home. Rows scrolled past fade out, so they don't run under the navbar. */
@Composable
private fun Section(
    key: String,
    sections: List<String>,
    current: String,
    tops: MutableMap<String, Float>,
    content: @Composable () -> Unit,
) {
    val at = sections.indexOf(current)
    // Everything down to the apps fits on one screen.
    val passed = sections.indexOf(key) < at && at > sections.indexOf(HomeState.APPS)
    val alpha by animateFloatAsState(if (passed) 0f else 1f, tween(200), label = "section")
    Column(
        Modifier.fillMaxWidth().onPlaced { tops[key] = it.positionInParent().y }.alpha(alpha).padding(bottom = 14.dp),
    ) { content() }
}

@Composable
private fun Backdrop(url: String?, scrim: Boolean) {
    // Holding a direction flies past cards; only load where it stops.
    val settled by produceState(url, url) { delay(180); value = url }
    Crossfade(settled, animationSpec = tween(600), label = "backdrop") {
        if (it != null) AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
    val dark by animateFloatAsState(if (scrim) 1f else 0f, tween(300), label = "scrim")
    Box(
        Modifier.fillMaxSize().alpha(dark)
            .background(Brush.verticalGradient(0f to Color.Black.copy(0.8f), 0.3f to Color.Black.copy(0.5f), 1f to Color.Black.copy(0.85f))),
    )
    Box(
        Modifier.fillMaxSize().alpha(1f - dark)
            .background(Brush.verticalGradient(0.55f to Color.Transparent, 0.82f to Moon.background.copy(0.9f), 1f to Moon.background)),
    )
}

@Composable
private fun ConnectCard(focused: Boolean) {
    Column(
        Modifier.widthIn(min = 420.dp).clip(cardShape).background(Moon.surfaceVariant).focusRing(focused)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text("Connect Jellyfin", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text("See what you were watching and what's new, right here.", fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
    }
}

/** Moonfin's media bar: logo top left, details in a card along the bottom. */
@Composable
private fun Hero(item: Media, state: HomeState, count: Int, onUp: () -> Unit, onDown: () -> Unit, onClick: () -> Unit) {
    val row = state.row(HomeState.HERO)
    val press = remember { PressTracker() }
    Box(
        Modifier.fillMaxWidth().height(462.dp)
            .focusRequester(row.focus)
            .onFocusChanged {
                row.focused = it.isFocused
                if (it.isFocused) state.current = HomeState.HERO else press.reset()
            }
            .onKeyEvent {
                val down = it.type == KeyEventType.KeyDown
                when {
                    it.key.isSelect -> press.handle(it.type, it.nativeKeyEvent.repeatCount, onClick, null)
                    it.key == Key.DirectionLeft -> { if (down) state.slide = (state.slide + count - 1) % count; true }
                    it.key == Key.DirectionRight -> { if (down) state.slide = (state.slide + 1) % count; true }
                    it.key == Key.DirectionUp -> { if (down) onUp(); true }
                    it.key == Key.DirectionDown -> { if (down) onDown(); true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        AnimatedContent(
            item, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) }, label = "slide",
        ) { slide ->
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.padding(start = 40.dp, top = 116.dp).size(330.dp, 120.dp), contentAlignment = Alignment.CenterStart) {
                    if (slide.logo != null) {
                        AsyncImage(slide.logo, slide.title, Modifier.fillMaxSize(), alignment = Alignment.CenterStart, contentScale = ContentScale.Fit)
                    } else Text(
                        slide.title, fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(shadow = Moon.textShadow),
                    )
                }
                val shape = RoundedCornerShape(16.dp)
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(start = 25.dp, end = 25.dp, bottom = 34.dp)
                        .fillMaxWidth().clip(shape).background(Moon.background.copy(alpha = 0.35f))
                        .background(Moon.overlay.copy(alpha = 0.375f)).focusRing(row.focused, shape)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    InfoLine(slide, 12)
                    Text(
                        slide.overview, Modifier.padding(top = 8.dp).height(60.dp), fontSize = 14.sp, lineHeight = 20.sp,
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                        color = Color.White.copy(alpha = 0.9f), style = TextStyle(shadow = Moon.textShadow),
                    )
                }
            }
        }
        if (count > 1) {
            if (row.focused) {
                Icon(Icons.Rounded.KeyboardArrowLeft, null, Modifier.align(Alignment.CenterStart).size(36.dp))
                Icon(Icons.Rounded.KeyboardArrowRight, null, Modifier.align(Alignment.CenterEnd).size(36.dp))
            }
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
                    .background(Moon.overlay.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(count) {
                    val on = it == state.slide
                    Box(Modifier.size(if (on) 10.dp else 8.dp).background(Color.White.copy(alpha = if (on) 1f else 0.5f), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun Toolbar(model: HomeModel, state: HomeState, actions: HomeActions, onDown: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(Moon.toolbarHeight).padding(horizontal = 24.dp, vertical = 20.dp)
            .onPreviewKeyEvent {
                if (it.key == Key.DirectionDown) { if (it.type == KeyEventType.KeyDown) onDown(); true }
                else it.key == Key.DirectionUp
            },
    ) {
        Avatar(model, Modifier.align(Alignment.CenterStart), actions::showSettings)

        Row(
            Modifier.align(Alignment.Center).clip(RoundedCornerShape(36.dp)).background(Moon.overlay.copy(alpha = 0.5f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavButton(Icons.Rounded.Home, "Home", Modifier.focusRequester(state.toolbar)) { state.reset() }
            NavButton(Icons.Rounded.Recommend, "For You", lit = state.forYou) { state.forYou = true; model.loadPicks() }
            NavButton(Icons.Rounded.Search, "Search") { actions.showSearch() }
            NavButton(Icons.Rounded.Apps, "Apps") { actions.showApps() }
            model.libraries.take(5).forEach { library ->
                val icon = when (library.type) {
                    "movies" -> Icons.Rounded.Movie
                    "tvshows" -> Icons.Rounded.Tv
                    else -> Icons.Rounded.VideoLibrary
                }
                NavButton(icon, library.name) { actions.open(library) }
            }
            NavButton(Icons.Rounded.Settings, "Settings") { actions.showSettings() }
        }

        val context = LocalContext.current
        val time by produceState("") {
            while (true) {
                value = DateFormat.getTimeFormat(context).format(Date())
                delay(60_000 - System.currentTimeMillis() % 60_000)
            }
        }
        Text(
            time, Modifier.align(Alignment.CenterEnd), fontSize = 22.sp, fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.9f), style = TextStyle(shadow = Moon.textShadow),
        )
    }
}

@Composable
private fun Avatar(model: HomeModel, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val session = model.session
    Box(
        modifier.size(44.dp).then(if (focused) Modifier.border(2.dp, Color.White, CircleShape) else Modifier)
            .padding(3.dp).clip(CircleShape).background(Moon.accent)
            .press({ focused = it }, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(session?.userName?.take(1)?.uppercase() ?: "?", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (session != null) {
            AsyncImage(model.jellyfin.avatar(session), "Settings", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun NavButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, lit: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fill by animateColorAsState(if (focused) Color.White else Color.Transparent, tween(150), label = "nav")
    val ink = if (focused) Color.Black else if (lit) Moon.accent else Color.White.copy(alpha = 0.7f)
    Row(
        modifier.height(48.dp).clip(RoundedCornerShape(36.dp)).background(fill)
            .press({ focused = it }, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, Modifier.size(24.dp), tint = ink)
        AnimatedVisibility(
            focused, enter = expandHorizontally(tween(150)) + fadeIn(tween(150)),
            exit = shrinkHorizontally(tween(150)) + fadeOut(tween(100)),
        ) {
            Text(label, Modifier.padding(start = 10.dp, end = 4.dp), color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
