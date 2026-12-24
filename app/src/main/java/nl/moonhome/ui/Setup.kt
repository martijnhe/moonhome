package nl.moonhome.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.moonhome.HomeLayout
import nl.moonhome.HomeModel

private const val STEPS = 4

/** The first start: layout, Jellyfin, apps and a few choices. All of it is in Settings too. */
@Composable
fun Setup(model: HomeModel, host: SettingsHost, onDone: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var connecting by remember { mutableStateOf(false) }
    BackHandler { if (step > 0) step-- }

    Box(
        Modifier.fillMaxSize().background(Moon.background)
            .background(Brush.radialGradient(listOf(Moon.accent.copy(alpha = 0.16f), Color.Transparent), radius = 900f)),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 80.dp, vertical = 48.dp)) {
            key(step) {
                val first = remember { FocusRequester() }
                if (!connecting) FocusOnce(first)
                when (step) {
                    0 -> {
                        Heading("Welcome to Moonhome", "Choose how your home screen looks.")
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                            HomeLayout.entries.forEach {
                                LayoutCard(it, it == model.layout, Modifier.weight(1f).then(if (it == model.layout) Modifier.focusRequester(first) else Modifier)) {
                                    model.chooseLayout(it)
                                    step = 1
                                }
                            }
                        }
                    }
                    1 -> {
                        val s = model.session
                        Heading("Your Jellyfin", "For Continue Watching, Next Up and what's new in your libraries.")
                        Column(Modifier.weight(1f).width(520.dp), verticalArrangement = Arrangement.Center) {
                            if (s != null) MenuItem("Continue", Modifier.focusRequester(first), detail = "Connected to ${s.serverName} as ${s.userName}") { step = 2 }
                            else {
                                MenuItem("Connect Jellyfin", Modifier.focusRequester(first), detail = "With a code on your phone, or your password") { connecting = true }
                                MenuItem("Not now") { step = 2 }
                            }
                        }
                    }
                    2 -> {
                        Heading("Your apps", "Choose which ones are on the home screen. The rest stay in All apps.")
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            model.apps.chunked(9).forEach { line ->
                                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                    line.forEach { app ->
                                        var focused by remember { mutableStateOf(false) }
                                        val shown = app.packageName !in model.hidden
                                        Box(Modifier.press({ focused = it }) { model.setHidden(app.packageName, shown) }) {
                                            Box(Modifier.alpha(if (shown) 1f else if (focused) 0.75f else 0.35f)) { AppIcon(app, focused, alwaysName = true) }
                                            if (shown) Icon(
                                                Icons.Rounded.Check, "On the home screen",
                                                Modifier.align(Alignment.TopEnd).size(24.dp).clip(CircleShape).background(Moon.accent).padding(3.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Next("Continue", first) { step = 3 }
                    }
                    else -> {
                        Heading("Last choices", "You can change all of this later in Settings.")
                        Column(Modifier.weight(1f).width(620.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                            MenuItem(
                                "Remember what I watch", value = host.rememberValue(model),
                                detail = "Puts films and series from your streaming apps in Continue Watching. Stays on this device",
                            ) { host.toggleRemember(model) }
                            MenuItem(
                                "Moonhome screensaver", value = if (host.tv.screensaverOn) "On" else "Off",
                                detail = "Pictures from your Jellyfin with a clock",
                            ) { host.toggleSaver(model) }
                            MenuItem("24-hour clock", value = if (host.tv.clock24) "On" else "Off") { host.toggleClock() }
                        }
                        Next("Open my home screen", first, onDone)
                    }
                }
            }
            Row(Modifier.align(Alignment.CenterHorizontally).padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(STEPS) { Box(Modifier.size(8.dp).background(if (it == step) Moon.accent else Color.White.copy(alpha = 0.3f), CircleShape)) }
            }
        }
        if (connecting) Connect(model, onCancel = { connecting = false }) { connecting = false; step = 2 }
    }
}

@Composable
private fun Heading(title: String, text: String) {
    Text(title, fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold)
    Text(text, Modifier.padding(top = 4.dp), fontSize = 16.sp, color = Color.White.copy(alpha = 0.7f))
}

@Composable
private fun Next(text: String, focus: FocusRequester, onClick: () -> Unit) {
    Box(Modifier.padding(top = 16.dp).width(320.dp)) { MenuItem(text, Modifier.focusRequester(focus), onClick = onClick) }
}

@Composable
private fun LayoutCard(layout: HomeLayout, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier.press({ focused = it }, onClick = onClick)) {
        val shape = RoundedCornerShape(14.dp)
        Box(
            Modifier.fillMaxWidth().height(182.dp).clip(shape).background(Color.Black)
                .border(if (focused) 3.dp else 1.dp, if (focused) Color.White else Moon.inputBorder, shape),
        ) { Sketch(layout) }
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(layout.label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (chosen) Icon(Icons.Rounded.Check, "Chosen", Modifier.size(20.dp), tint = Moon.accent)
        }
        Text(layout.detail, Modifier.padding(top = 4.dp).height(60.dp), fontSize = 14.sp, lineHeight = 19.sp, color = Color.White.copy(alpha = 0.7f))
    }
}

/** A tiny drawing of the layout. */
@Composable
private fun Sketch(layout: HomeLayout) {
    @Composable fun bar(width: Dp, height: Dp, color: Color = Color.White.copy(alpha = 0.22f)) =
        Box(Modifier.size(width, height).background(color, RoundedCornerShape(4.dp)))

    @Composable fun line(count: Int, width: Dp, height: Dp, color: Color) =
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { repeat(count) { bar(width, height, color) } }

    val apps = Moon.accent.copy(alpha = 0.75f)
    val cards = Color(0xFF8E7CC3).copy(alpha = 0.8f)
    val banner = layout == HomeLayout.Moonfin
    Box(Modifier.fillMaxSize()) {
        if (banner) Box(Modifier.fillMaxWidth().height(112.dp).background(Brush.verticalGradient(listOf(Color(0xFF35566B), Color.Black))))
        Box(Modifier.align(Alignment.TopCenter).padding(top = 9.dp)) { bar(80.dp, 9.dp) }
        Column(
            Modifier.fillMaxSize().padding(start = 14.dp, top = if (banner) 36.dp else 32.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            when (layout) {
                HomeLayout.Moonfin -> {
                    bar(76.dp, 18.dp, Color.White.copy(alpha = 0.7f)); bar(270.dp, 24.dp); line(11, 24.dp, 24.dp, apps); line(8, 38.dp, 60.dp, cards)
                }
                HomeLayout.Compact -> { line(8, 38.dp, 52.dp, cards); line(11, 24.dp, 24.dp, apps); line(8, 38.dp, 52.dp, cards) }
                HomeLayout.Simple -> { Spacer(Modifier.height(4.dp)); line(7, 42.dp, 42.dp, apps); line(8, 38.dp, 60.dp, cards) }
            }
        }
    }
}
