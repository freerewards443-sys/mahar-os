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
    /**
     * Screen settle ka intezaar: scroll/loading ke baad signature ruk
     * jaye tab aage barho (max ~2.4s). Loading dikhe to zyada ruko.
     */
    fun waitSettle(maxMs: Long = 2400) {
        val sigs = mutableListOf<String>()
        val deadline = System.currentTimeMillis() + maxMs
        while (System.currentTimeMillis() < deadline) {
            val text = screenText()
            sigs.add(currentPackage() + "|" + text.hashCode())
            if (TapVerify.isSettled(sigs) &&
                !TapVerify.looksLoading(text)) return
            try { Thread.sleep(300) } catch (e: InterruptedException) { return }
        }
    }

    /**
     * Text wala button dabao — DESYNC GUARD: pehle settle, phir target
     * ki pakki pehchan (ambiguous ho to tap nahi), ring ke baad tap se
     * FORAN pehle dobara parh kar verify ke wahi element wahi jagah hai;
     * hila/badla ho to abort (ghalat tap kabhi nahi).
     * Return: "ok" / "notfound" / "ambiguous" / "moved"
     */
    fun tapTextVerified(target: String): String {
        waitSettle()
        val labels = elements().map { it.label }
        when (TapVerify.matchOf(target, labels)) {
            TapVerify.Match.AMBIGUOUS -> return "ambiguous"
            TapVerify.Match.NONE -> {
                // Numbered list me nahi, lekin text screen par ho sakta hai
                if (findByText(target) == null) return "notfound"
            }
            else -> { }
        }
        val node = findByText(target) ?: return "notfound"
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            OverlayService.showTapRing(rect.centerX(), rect.centerY())
            try { Thread.sleep(250) } catch (e: InterruptedException) { }
        }
        // Tap se foran pehle re-read + verify
        val again = findByText(target) ?: return "moved"
        val rect2 = Rect()
        again.getBoundsInScreen(rect2)
        if (!rect.isEmpty && !rect2.isEmpty &&
            TapVerify.moved(rect.centerX(), rect.centerY(),
                rect2.centerX(), rect2.centerY())) return "moved"
        val clicked = again.performAction(
            AccessibilityNodeInfo.ACTION_CLICK)
        if (clicked) return "ok"
        if (!rect2.isEmpty) return if (gestureTap(
                rect2.centerX().toFloat(), rect2.centerY().toFloat()))
            "ok" else "notfound"
        return "notfound"
    }

    fun tapText(target: String): Boolean =
        tapTextVerified(target) == "ok"

    fun gestureTap(x: Float, y: Float): Boolean {
        val path = Path(); path.moveTo(x, y)
        val stroke = GestureDescription.StrokeDescription(path, 0, 90)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    fun typeText(text: String): Boolean =
        typeTextVerified(text, append = false) == "ok"

    /**
     * Likhna/edit verify ke saath (v2.8 Live Action): focused field
     * pehle; focus na ho to SIRF aik editable ho tab wahi, zyada hon
     * to ambiguous (ghalat field me kabhi nahi). Password kabhi nahi.
     * Likhne ke baad field dobara parh kar verify.
     * Return: ok / no-field / ambiguous / password / not-verified
     */
    fun typeTextVerified(text: String, append: Boolean): String {
        val root = rootInActiveWindow ?: return "no-field"
        var target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (target == null || !target.isEditable) {
            val all = mutableListOf<AccessibilityNodeInfo>()
            collectNodes(root, all, 0)
            val editables = all.filter {
                it.isEditable && it.isVisibleToUser && !it.isPassword
            }
            target = when {
                editables.size == 1 -> editables[0]
                editables.isEmpty() -> null
                else -> return "ambiguous"
            }
        }
        if (target == null) return "no-field"
        if (target.isPassword) return "password"
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val existing = target.text?.toString().orEmpty()
        val finalText = if (append && existing.isNotBlank() &&
            !existing.endsWith(" ") && !text.startsWith(" "))
            "$existing $text" else if (append) existing + text else text
        val args = Bundle()
        args.putCharSequence(
            AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
            finalText)
        if (!target.performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT, args))
            return "not-verified"
        try { Thread.sleep(350) } catch (e: InterruptedException) { }
        val now = editableText()
        return if (now.contains(text.trim().take(40))) "ok"
            else "not-verified"
    }

    /** Focused (ya wahid) editable field ka maujooda text. */
    fun editableText(): String {
        val root = rootInActiveWindow ?: return ""
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable && !focused.isPassword)
            return focused.text?.toString().orEmpty()
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0)
        return all.firstOrNull {
            it.isEditable && it.isVisibleToUser && !it.isPassword
        }?.text?.toString().orEmpty()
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
        waitSettle()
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
        // Ring ke baad FORAN pehle dobara verify: wahi label wahi jagah?
        // (findByText same-label dusra element daba sakta tha — ab nahi;
        // verified coordinates par hi tap hota hai.)
        val recheck = elements().firstOrNull {
            it.label.equals(now.label, ignoreCase = true) &&
                !TapVerify.moved(now.cx, now.cy, it.cx, it.cy)
        } ?: return "⛔ CHECK-THEN-ACT: element [$number] " +
            "\"${now.label}\" tap se pehle hil gaya (scroll/loading). " +
            "Tap abort kar diya. Nayi list se sahi number chuno:\n" +
            PhoneHarness.formatElements(elements())
        gestureTap(recheck.cx.toFloat(), recheck.cy.toFloat())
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

    /**
     * Screenshot nikalo aur gallery (Pictures/Mahar AI) me save karo.
     * API 30+ accessibility takeScreenshot; warna saaf wajah.
     * Return: kamyabi ka message ya "❌ wajah".
     */
    fun saveScreenshot(ctx: android.content.Context): String {
        if (android.os.Build.VERSION.SDK_INT < 30)
            return "❌ Screenshot is purane Android par accessibility " +
                "se nahi banta — power+volume dabao."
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
        } catch (e: Exception) {
            return "❌ Screenshot nahi bana (${e.javaClass.simpleName})."
        }
        val bmp = bitmap ?: return "❌ Screenshot nahi bana — " +
            "shayad secure screen hai (bank/password wali)."
        return try {
            val name = "MaharAI-" + System.currentTimeMillis() + ".png"
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (android.os.Build.VERSION.SDK_INT >= 29)
                    put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                        "Pictures/Mahar AI")
            }
            val uri = ctx.contentResolver.insert(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values) ?: return "❌ Gallery me save nahi hua."
            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }
            "📸 Screenshot save ho gaya gallery me (Pictures/Mahar AI/$name)"
        } catch (e: Exception) {
            "❌ Screenshot save nahi hua (${e.javaClass.simpleName})."
        }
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
