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

    /**
     * Numbered elements (OpenPhoneUse Set-of-Mark pattern): har visible
     * tappable/editable element ko number do. Model number se dabata hai,
     * andaze ke coordinates se nahi.
     */
    fun elements(): List<PhoneHarness.Element> {
        val root = rootInActiveWindow ?: return emptyList()
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0)
        val out = mutableListOf<PhoneHarness.Element>()
        val seen = HashSet<String>()
        for (n in all) {
            if (out.size >= 60) break
            if (!n.isVisibleToUser || n.isPassword) continue
            if (!n.isClickable && !n.isEditable) continue
            val label = (n.text?.toString()
                ?: n.contentDescription?.toString() ?: "").trim()
            val rect = Rect(); n.getBoundsInScreen(rect)
            if (rect.isEmpty || rect.width() < 8 || rect.height() < 8) continue
            val shown = label.ifBlank {
                if (n.isEditable) "(likhne ki jagah)" else "(button)" }
            val key = shown.lowercase() + "|" + rect.centerX() / 40 +
                "|" + rect.centerY() / 40
            if (!seen.add(key)) continue
            out.add(PhoneHarness.Element(out.size + 1, shown,
                rect.centerX(), rect.centerY(), n.isEditable,
                currentPackage()))
        }
        lastElements = out
        return out
    }

    @Volatile var lastElements: List<PhoneHarness.Element> = emptyList()

    /**
     * Check-then-act: number wala element dabane se pehle live screen
     * dobara parho. Element hila/gayab/label badla ho to ABORT —
     * purani jagah par andha tap kabhi nahi. Return: null = dab gaya,
     * warna wajah + nayi numbered list.
     */
    fun tapNumber(number: Int): String? {
        val wanted = lastElements.firstOrNull { it.number == number }
            ?: return "Element [$number] pichli list me nahi tha. " +
                "Pehle screen_read karo.\n" +
                PhoneHarness.formatElements(elements())
        if (wanted.pkg.isNotBlank() && wanted.pkg != currentPackage())
            return "⛔ CHECK-THEN-ACT: app badal gayi hai " +
                "(${wanted.pkg} → ${currentPackage()}). Tap abort. " +
                "Nayi screen parho:\n" +
                PhoneHarness.formatElements(elements())
        val fresh = elements()
        val now = fresh.firstOrNull {
            it.label.equals(wanted.label, ignoreCase = true) &&
                kotlin.math.abs(it.cx - wanted.cx) < 120 &&
                kotlin.math.abs(it.cy - wanted.cy) < 120
        } ?: return "⛔ CHECK-THEN-ACT: element [$number] " +
            "\"${wanted.label}\" ab screen par wahan nahi hai " +
            "(screen badal gayi). Tap abort kar diya. Nayi list se " +
            "sahi number chuno:\n" + PhoneHarness.formatElements(fresh)
        OverlayService.showTapRing(now.cx, now.cy)
        try { Thread.sleep(250) } catch (e: InterruptedException) { }
        val node = findByText(now.label)
        val clicked = node?.performAction(
            AccessibilityNodeInfo.ACTION_CLICK) == true
        if (!clicked) gestureTap(now.cx.toFloat(), now.cy.toFloat())
        return null
    }

    /** Focused field password hai? Password kabhi type nahi hota. */
    fun focusedIsPassword(): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused?.isPassword == true) return true
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0)
        return all.any { it.isPassword && it.isVisibleToUser }
    }

    /**
     * Set-of-Mark screenshot: screen ki tasveer par har element ke
     * gird outline + number tag. API 30+ par takeScreenshot; purane
     * phone par null (numbered list phir bhi chalti hai).
     */
    fun screenshotSoM(ctx: android.content.Context,
                      elements: List<PhoneHarness.Element>): java.io.File? {
        if (android.os.Build.VERSION.SDK_INT < 30) return null
        val latch = java.util.concurrent.CountDownLatch(1)
        var bitmap: android.graphics.Bitmap? = null
        try {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY,
                ctx.mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        try {
                            val buffer = result.hardwareBuffer
                            val bmp = android.graphics.Bitmap
                                .wrapHardwareBuffer(buffer, result.colorSpace)
                            bitmap = bmp?.copy(
                                android.graphics.Bitmap.Config.ARGB_8888, true)
                            buffer.close()
                        } catch (e: Exception) { }
                        latch.countDown()
                    }
                    override fun onFailure(errorCode: Int) {
                        latch.countDown()
                    }
                })
            latch.await(4, java.util.concurrent.TimeUnit.SECONDS)
        } catch (e: Exception) { return null }
        val bmp = bitmap ?: return null
        val canvas = android.graphics.Canvas(bmp)
        val box = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(0, 200, 180)
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 4f
        }
        val tagBg = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(124, 58, 237)
            style = android.graphics.Paint.Style.FILL
        }
        val tagText = android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 34f
            isFakeBoldText = true
        }
        for (e in elements) {
            canvas.drawRect(e.cx - 60f, e.cy - 36f, e.cx + 60f,
                e.cy + 36f, box)
            val label = e.number.toString()
            val w = tagText.measureText(label) + 16f
            canvas.drawRect(e.cx - 60f, e.cy - 76f, e.cx - 60f + w,
                e.cy - 36f, tagBg)
            canvas.drawText(label, e.cx - 52f, e.cy - 44f, tagText)
        }
        val file = java.io.File(ctx.cacheDir, "som-screen.jpg")
        return try {
            java.io.FileOutputStream(file).use {
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG,
                    80, it)
            }
            file
        } catch (e: Exception) { null }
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
