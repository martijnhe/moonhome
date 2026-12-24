package nl.demoflix

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Esc is Back, and so is Backspace when there's no text to delete. Looks at no other key. */
class Keys : AccessibilityService() {
    override fun onKeyEvent(event: KeyEvent): Boolean {
        val back = when (event.keyCode) {
            KeyEvent.KEYCODE_ESCAPE -> true
            KeyEvent.KEYCODE_DEL -> rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isEditable != true
            else -> false
        }
        if (back && event.action == KeyEvent.ACTION_UP) {
            Log.i("PreviewKeys", "back")
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
        return back
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
