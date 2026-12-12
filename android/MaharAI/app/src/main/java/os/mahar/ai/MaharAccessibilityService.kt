package os.mahar.ai

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Phone ki apps chalane wali service. User khud Settings se on karta hai.
 * Screen parhna, text se button dabana, type karna, scroll — sab yahan se.
 */
class MaharAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }
    override fun onInterrupt() { }

    fun currentPackage(): String =
        rootInActiveWindow?.packageName?.toString() ?: ""

    /** Screen ka saara nazar ane wala text, line by line. */
    fun screenText(): String {
        val root = rootInActiveWindow ?: return ""
        val lines = LinkedHashSet<String>()
        collectText(root, lines, 0)
        return lines.joinToString("\n").take(3500)
    }

    private fun collectText(node: AccessibilityNodeInfo?, out: LinkedHashSet<String>, depth: Int) {
        if (node == null || depth > 40 || out.size > 220) return
        if (node.isPassword) return // password kabhi mat parho
        val t = if (node.isVisibleToUser) node.text?.toString()?.trim() else null
        if (!t.isNullOrEmpty()) out.add(t)
        val d = node.contentDescription?.toString()?.trim()
        if (!d.isNullOrEmpty() && d.length <= 80) out.add(d)
        for (i in 0 until node.childCount) collectText(node.getChild(i), out, depth + 1)
    }

    /** Visible text/content-description se node dhoondo (exact pehle, phir contains). */
    fun findByText(target: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0)
        val needle = target.trim().lowercase()
        var contains: AccessibilityNodeInfo? = null
        for (n in all) {
            if (!n.isVisibleToUser || n.isPassword) continue
            val label = (n.text?.toString() ?: n.contentDescription?.toString() ?: "")
                .trim().lowercase()
            if (label.isEmpty()) continue
            if (label == needle) return clickableAncestor(n)
            if (contains == null && label.contains(needle)) contains = clickableAncestor(n)
        }
        return contains
    }

    private fun collectNodes(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, depth: Int) {
        if (node == null || depth > 40 || out.size > 600) return
        out.add(node)
        for (i in 0 until node.childCount) collectNodes(node.getChild(i), out, depth + 1)
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var cur: AccessibilityNodeInfo? = node
        var hops = 0
        while (cur != null && hops < 6) {
            if (cur.isClickable) return cur
            cur = cur.parent; hops++
        }
        return node
    }

    /**
     * Text wala button dabao. Pehle tap-highlight ring dikhta hai,
     * phir asal click. Return: screen par jagah mili ya nahi.
     */
    fun tapText(target: String): Boolean {
        val node = findByText(target) ?: return false
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            OverlayService.showTapRing(rect.centerX(), rect.centerY())
            try { Thread.sleep(250) } catch (e: InterruptedException) { }
        }
        val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (clicked) return true
        // Click action na chale to gesture se tap karo
        if (!rect.isEmpty) return gestureTap(rect.centerX().toFloat(), rect.centerY().toFloat())
        return false
    }

    fun gestureTap(x: Float, y: Float): Boolean {
        val path = Path(); path.moveTo(x, y)
        val stroke = GestureDescription.StrokeDescription(path, 0, 90)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    /** Focused text field me likho; na mile to pehle editable field me. */
    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        var target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (target == null || !target.isEditable) {
            val all = mutableListOf<AccessibilityNodeInfo>()
            collectNodes(root, all, 0)
            target = all.firstOrNull { it.isEditable }
        }
        if (target == null) return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scroll(down: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0)
        val scrollable = all.firstOrNull { it.isScrollable } ?: return false
        return scrollable.performAction(
            if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }

    fun press(key: String): Boolean = when (key.lowercase()) {
        "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
        "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
        "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        else -> false
    }

    companion object {
        @Volatile var instance: MaharAccessibilityService? = null
        fun isOn(): Boolean = instance != null
    }
}
