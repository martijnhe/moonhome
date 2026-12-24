package nl.moonhome.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp

/** Where a row is. Kept outside the row, so it survives leaving the screen. */
class RowState(val focus: FocusRequester = FocusRequester()) {
    var index by mutableIntStateOf(0)
    var focused by mutableStateOf(false)
    val list = LazyListState()
}

/**
 * Select and long press, for one focused thing. A press only counts if it also
 * began here: closing a menu with Select must not click what's underneath.
 */
class PressTracker {
    private var down = false
    private var long = false

    fun handle(type: KeyEventType, repeat: Int, onClick: () -> Unit, onLong: (() -> Unit)?): Boolean {
        if (type == KeyEventType.KeyDown) {
            if (repeat == 0) { down = true; long = false }
            else if (down && !long && onLong != null) { long = true; onLong() }
        } else if (type == KeyEventType.KeyUp) {
            val click = down && !long
            down = false
            if (click) onClick()
        }
        return true
    }

    fun reset() { down = false }
}

/**
 * A row that is one focus stop, like Moonfin's: the remote moves an index and
 * the row slides so that card sits at its leading edge.
 */
@Composable
fun <T> LockedRow(
    state: RowState,
    items: List<T>,
    itemKey: (T) -> Any,
    height: Dp,
    modifier: Modifier = Modifier,
    onUp: () -> Unit = {},
    onDown: () -> Unit = {},
    onFocused: () -> Unit = {},
    /** Gets left and right first; true means it dealt with them. */
    onSideways: ((Int) -> Boolean)? = null,
    onLongClick: ((T) -> Unit)? = null,
    onClick: (T) -> Unit,
    card: @Composable (item: T, focused: Boolean) -> Unit,
) {
    val press = remember { PressTracker() }
    val index = state.index.coerceIn(0, (items.size - 1).coerceAtLeast(0))

    LaunchedEffect(index, items.size) {
        if (items.isNotEmpty()) state.list.animateScrollToItem(index)
    }

    Box(
        modifier
            .fillMaxWidth()
            .focusRequester(state.focus)
            .onFocusChanged {
                state.focused = it.isFocused
                if (it.isFocused) onFocused() else press.reset()
            }
            .onKeyEvent { event ->
                val down = event.type == KeyEventType.KeyDown
                when {
                    event.key.isSelect -> items.getOrNull(index)?.let { item ->
                        press.handle(
                            event.type, event.nativeKeyEvent.repeatCount,
                            onClick = { onClick(item) },
                            onLong = onLongClick?.let { { it(item) } },
                        )
                    } ?: true
                    event.key == Key.Menu -> {
                        if (down) items.getOrNull(index)?.let { onLongClick?.invoke(it) }
                        true
                    }
                    event.key == Key.DirectionLeft || event.key == Key.DirectionRight -> {
                        if (down) {
                            val by = if (event.key == Key.DirectionLeft) -1 else 1
                            if (onSideways?.invoke(by) != true) {
                                state.index = (index + by).coerceIn(0, (items.size - 1).coerceAtLeast(0))
                            }
                        }
                        true
                    }
                    event.key == Key.DirectionUp -> { if (down) onUp(); true }
                    event.key == Key.DirectionDown -> { if (down) onDown(); true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        LazyRow(
            state = state.list,
            userScrollEnabled = false,
            contentPadding = PaddingValues(horizontal = Moon.rowInset),
            horizontalArrangement = Arrangement.spacedBy(Moon.cardSpacing),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().then(Modifier.heightOf(height)),
        ) {
            items(items.size, key = { itemKey(items[it]) }) { i ->
                Box(Modifier.animateItem()) { card(items[i], state.focused && i == index) }
            }
        }
    }
}
