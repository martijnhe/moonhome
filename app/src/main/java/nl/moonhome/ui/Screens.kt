package nl.moonhome.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nl.moonhome.AppEntry
import nl.moonhome.Apps
import nl.moonhome.FoundServer
import nl.moonhome.HomeModel
import nl.moonhome.HttpException
import nl.moonhome.Media

/** Puts focus on [target] once it's on screen. */
@Composable
fun FocusOnce(target: FocusRequester, key: Any? = Unit) {
    LaunchedEffect(key) {
        repeat(10) {
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(30)
        }
    }
}

// ---- All apps ----

@Composable
fun AllApps(model: HomeModel, onOpen: (AppEntry) -> Unit, onMenu: (AppEntry) -> Unit, onBack: () -> Unit) {
    val first = remember { FocusRequester() }
    BackHandler(onBack = onBack)
    if (model.apps.isNotEmpty()) FocusOnce(first)
    Column(Modifier.fillMaxSize().background(Moon.background)) {
        Text("Apps", Modifier.padding(start = 40.dp, top = 32.dp, bottom = 8.dp), fontSize = 28.sp, fontWeight = FontWeight.Bold)
        LazyVerticalGrid(
            GridCells.Fixed(9),
            contentPadding = PaddingValues(horizontal = 40.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            items(model.apps, key = { it.packageName }) { app ->
                var focused by remember { mutableStateOf(false) }
                Box(
                    Modifier.then(if (app == model.apps.first()) Modifier.focusRequester(first) else Modifier)
                        .press({ focused = it }, onLongClick = { onMenu(app) }) { onOpen(app) }
                        .alpha(if (app.packageName in model.hidden) 0.45f else 1f),
                    contentAlignment = Alignment.TopCenter,
                ) { AppIcon(app, focused, alwaysName = true) }
            }
        }
    }
}

// ---- Search ----

@Composable
fun Search(
    model: HomeModel,
    onApp: (AppEntry) -> Unit,
    onItem: (Media) -> Unit,
    onItemMenu: (Media) -> Unit,
    onBack: () -> Unit,
) {
    var term by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Media>>(emptyList()) }
    var note by remember { mutableStateOf<String?>(null) }
    val field = remember { FocusRequester() }
    val appRow = remember { RowState() }
    val itemRow = remember { RowState() }
    val apps = if (term.isBlank()) emptyList() else model.apps.filter { it.label.contains(term.trim(), ignoreCase = true) }

    BackHandler(onBack = onBack)
    FocusOnce(field)
    LaunchedEffect(term) {
        results = emptyList(); note = null; itemRow.index = 0; appRow.index = 0
        val s = model.session
        if (term.isBlank() || s == null) return@LaunchedEffect
        delay(350)
        try {
            results = model.jellyfin.search(s, term.trim())
            if (results.isEmpty()) note = "Nothing in ${s.serverName} for “${term.trim()}”"
        } catch (e: CancellationException) { throw e } catch (_: Exception) { note = "Can't reach ${s.serverName}" }
    }
    val order = buildList {
        add(field)
        if (apps.isNotEmpty()) add(appRow.focus)
        if (results.isNotEmpty()) add(itemRow.focus)
    }
    fun step(from: FocusRequester, by: Int) { order.getOrNull(order.indexOf(from) + by)?.requestFocus() }

    Column(Modifier.fillMaxSize().background(Moon.background).padding(top = 32.dp)) {
        Field(
            term, { term = it }, if (model.session != null) "Search Jellyfin and your apps" else "Search your apps",
            Modifier.padding(horizontal = 40.dp).focusRequester(field), action = ImeAction.Search,
            onDown = { step(field, 1) }, onDone = { step(field, 1) },
        )
        Spacer(Modifier.height(18.dp))
        if (apps.isNotEmpty()) {
            RowTitle("Apps")
            LockedRow(
                appRow, apps, { it.packageName }, Moon.appRowHeight,
                onUp = { step(appRow.focus, -1) }, onDown = { step(appRow.focus, 1) }, onClick = onApp,
            ) { app, focused -> AppIcon(app, focused) }
        }
        if (results.isNotEmpty()) {
            RowTitle("Jellyfin")
            LockedRow(
                itemRow, results, { it.key }, Moon.cardHeight,
                onUp = { step(itemRow.focus, -1) }, onLongClick = onItemMenu, onClick = onItem,
            ) { item, focused -> MediaCard(item, focused) }
            results.getOrNull(itemRow.index)?.let {
                Text(
                    listOf(it.title, it.lead).filter(String::isNotEmpty).joinToString("  ·  "),
                    Modifier.padding(start = Moon.rowInset, top = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                )
                InfoLine(it, 13, Modifier.padding(start = Moon.rowInset, top = 4.dp))
            }
        }
        note?.let { Text(it, Modifier.padding(Moon.rowInset), color = Color.White.copy(alpha = 0.7f)) }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    type: KeyboardType = KeyboardType.Text,
    action: ImeAction = ImeAction.Next,
    onDown: (() -> Unit)? = null,
    onDone: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(8.dp)
    BasicTextField(
        value, onChange,
        modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            // A text field keeps the arrow keys for its cursor; on a remote
            // up and down have to get out.
            .onPreviewKeyEvent {
                val down = it.type == KeyEventType.KeyDown
                when {
                    it.key == Key.DirectionDown -> { if (down) onDown?.invoke() ?: focus.moveFocus(FocusDirection.Down); true }
                    it.key == Key.DirectionUp -> { if (down) focus.moveFocus(FocusDirection.Up); true }
                    it.key == Key.DirectionCenter -> { if (down) keyboard?.show(); true }
                    else -> false
                }
            },
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
        cursorBrush = SolidColor(Moon.accent),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
            keyboardType = if (password) KeyboardType.Password else type, imeAction = action,
        ),
        keyboardActions = KeyboardActions { keyboard?.hide(); onDone() },
        decorationBox = { inner ->
            Box(
                Modifier.clip(shape).background(Moon.button)
                    .border(if (focused) 2.dp else 1.dp, if (focused) Moon.accent else Moon.inputBorder, shape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (value.isEmpty()) Text(hint, fontSize = 17.sp, color = Color.White.copy(alpha = 0.45f))
                inner()
            }
        },
    )
}

// ---- Side panel: settings and sign-in ----

@Composable
fun SidePanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.fillMaxHeight().width(440.dp).background(Moon.surface)
                // Focus stays in the panel while it's open.
                .focusProperties { onExit = { cancelFocusChange() } }
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, Modifier.padding(start = 16.dp, bottom = 12.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
fun Connect(model: HomeModel, onCancel: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<List<FoundServer>?>(null) }
    var server by remember { mutableStateOf<FoundServer?>(null) }
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }

    BackHandler { if (server != null) { server = null; code = null; note = null } else onCancel() }
    LaunchedEffect(Unit) { found = model.jellyfin.discover() }

    fun attempt(block: suspend () -> Unit) {
        if (busy) return
        busy = true; note = null
        scope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: HttpException) {
                note = if (e.code == 401) "Wrong user name or password" else "Jellyfin answered with error ${e.code}"
            } catch (e: Exception) { note = e.message ?: "Can't reach the server" } finally { busy = false }
        }
    }

    val picked = server
    if (picked == null) SidePanel("Connect Jellyfin") {
        FocusOnce(first, found?.isNotEmpty())
        Text(
            when { found == null -> "Looking for servers…"; found!!.isEmpty() -> "No server found by itself. Type its address:"; else -> "Found on your network" },
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f),
        )
        found?.forEachIndexed { i, it ->
            MenuItem(it.name, if (i == 0) Modifier.focusRequester(first) else Modifier, detail = it.url) { server = it; note = null }
        }
        Spacer(Modifier.height(10.dp))
        Field(
            address, { address = it }, "192.168.1.10 or jellyfin.example.com",
            if (found.isNullOrEmpty()) Modifier.focusRequester(first) else Modifier,
            type = KeyboardType.Uri, action = ImeAction.Go,
        ) { attempt { server = model.jellyfin.resolve(address) } }
        MenuItem(if (busy) "Connecting…" else "Connect to this address") { attempt { server = model.jellyfin.resolve(address) } }
        note?.let { Text(it, Modifier.padding(16.dp), color = Moon.error, fontSize = 13.sp) }
    } else SidePanel(picked.name) {
        // Quick Connect: approve a code on a phone instead of typing a password.
        LaunchedEffect(picked) {
            try {
                val (secret, shown) = model.jellyfin.startQuickConnect(picked.url)
                code = shown
                while (true) {
                    delay(2_500)
                    if (model.jellyfin.quickConnectApproved(picked.url, secret)) {
                        model.connect(model.jellyfin.finishQuickConnect(picked, secret))
                        onDone()
                        return@LaunchedEffect
                    }
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { code = null }
        }
        code?.let {
            Text("Quick Connect", Modifier.padding(horizontal = 16.dp), fontWeight = FontWeight.SemiBold)
            Text(
                "In Jellyfin on your phone or computer, open your profile, choose Quick Connect and enter:",
                Modifier.padding(horizontal = 16.dp), fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.7f),
            )
            Text(it, Modifier.padding(16.dp), fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = 8.sp, color = Moon.accent)
            Text("Or sign in here", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontWeight = FontWeight.SemiBold)
        }
        val signIn = rememberSignInFocus()
        Field(user, { user = it }, "User name") { signIn.password.requestFocus() }
        Spacer(Modifier.height(6.dp))
        Field(password, { password = it }, "Password", Modifier.focusRequester(signIn.password), password = true, action = ImeAction.Done) {
            signIn.button.requestFocus()
        }
        MenuItem(if (busy) "Signing in…" else "Sign in", Modifier.focusRequester(signIn.button)) {
            attempt { model.connect(model.jellyfin.signIn(picked, user.trim(), password)); onDone() }
        }
        FocusOnce(signIn.button)
        note?.let { Text(it, Modifier.padding(16.dp), color = Moon.error, fontSize = 13.sp) }
    }
}

private class SignInFocus { val password = FocusRequester(); val button = FocusRequester() }

@Composable
private fun rememberSignInFocus() = remember { SignInFocus() }

// ---- Long-press menu ----

class MenuChoice(val label: String, val run: () -> Unit)

@Composable
fun ContextMenu(title: String, choices: List<MenuChoice>, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    FocusOnce(first)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(360.dp).clip(RoundedCornerShape(16.dp)).background(Moon.surface)
                .focusProperties { onExit = { cancelFocusChange() } }.padding(14.dp),
        ) {
            Text(title, Modifier.padding(start = 16.dp, top = 6.dp, bottom = 10.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            choices.forEachIndexed { i, c ->
                MenuItem(c.label, if (i == 0) Modifier.focusRequester(first) else Modifier) { onClose(); c.run() }
            }
        }
    }
}
