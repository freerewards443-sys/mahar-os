package os.mahar.ai

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.media.AudioManager
import android.media.ToneGenerator
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.Animation
import android.view.HapticFeedbackConstants
import android.widget.EditText
import android.widget.FrameLayout
import android.view.inputmethod.InputMethodManager
import android.graphics.Rect
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Floating control bar — jab AI dusri app chala raha ho to Mahar AI
 * minimize ho kar ye patti ban jata hai. Mascot/mic dabao = bol kar
 * hukum do (push-to-talk), long-press = app kholo. Jawab TTS se
 * yahin sunai deta hai, app dobara kholna nahi parta.
 * Foreground service hai taake Android isay band na kare.
 */
class OverlayService : Service() {

    private var wm: WindowManager? = null
    private var bar: LinearLayout? = null // neeche wali slim status pill
    private var barParams: WindowManager.LayoutParams? = null
    private var closeTarget: TextView? = null // drag ke waqt neeche X target
    private val pillHideRunnable = Runnable {
        // Idle ho to pill ghayab — dusri app ke touches block nahi honge.
        try { bar?.visibility = View.GONE } catch (e: Exception) { }
    }
    private var bubbleWin: FrameLayout? = null // edge par round mascot bubble
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var pulseRing: View? = null
    private var ringAnimator: ObjectAnimator? = null
    private var statusView: TextView? = null
    private var pauseBtn: TextView? = null
    private var barBody: LinearLayout? = null
    private var typeRow: LinearLayout? = null
    private var typeInput: EditText? = null
    private var barExpanded = true
    private var barBaseY = 0
    @Volatile private var lastPartial = ""
    @Volatile private var dispatchedPartial = ""
    private var micBtn: TextView? = null // mascot ke corner par mic badge
    private var cancelListen: (() -> Unit)? = null
    @Volatile private var listening = false
    private var silentStreak = 0
    // Popup mic watchdog: recognizer atak jaye to listening hamesha
    // true reh jata tha aur mic kabhi dobara nahi sunta tha.
    private var listenWatchdog: Runnable? = null
    @Volatile private var lastPartialAt = 0L
    @Volatile private var keepPillUntil = 0L
    // Popup typing state: sirf typing ke waqt window focusable
    private var typingMode = false
    private var imeAnimating = false
    private var imePoll: Runnable? = null
    private var lastImeH = 0
    private var mascotView: MascotView? = null
    private var ring: View? = null
    @Volatile private var confirmRoot: View? = null
    private var pulse: ObjectAnimator? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startAsForeground()
        try { Voice.initTts(this) } catch (e: Exception) { }
        try { showBar() } catch (e: Exception) { }
        // Mic toggle ON chhoda tha to bubble ate hi sunna shuru
        if (Prefs.micEnabled(this) && Perms.micOn(this)) {
            main.postDelayed({ startListeningLoop() }, 700)
        }
    }

    override fun onDestroy() {
        cancelListen?.invoke(); cancelListen = null
        stopImePoll()
        listenWatchdog?.let { main.removeCallbacks(it) }
        stopPulse()
        main.removeCallbacks(pillHideRunnable)
        removeView(bar); bar = null
        removeView(closeTarget); closeTarget = null
        removeView(bubbleWin); bubbleWin = null
        removeView(ring); ring = null
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun startAsForeground() {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(
                    "mahar_ai_bar", "Mahar AI floating bar",
                    NotificationManager.IMPORTANCE_LOW))
            }
            val openIntent = PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE)
            val notif: Notification = NotificationCompat.Builder(this, "mahar_ai_bar")
                .setSmallIcon(R.drawable.ic_stat_mascot)
                .setContentTitle("Mahar AI saath hai")
                .setContentText("Bubble dabao aur bol kar hukum do")
                .setContentIntent(openIntent)
                .setOngoing(true)
                .build()
            // Android 14: manifest me declared type ki permission na ho to
            // startForeground SecurityException deta hai. Mic permission ho
            // to microphone type, warna specialUse type istemal karo.
            when {
                Build.VERSION.SDK_INT >= 34 && Perms.micOn(this) ->
                    startForeground(7, notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                Build.VERSION.SDK_INT >= 34 ->
                    startForeground(7, notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                Build.VERSION.SDK_INT >= 30 && Perms.micOn(this) ->
                    startForeground(7, notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                else -> startForeground(7, notif)
            }
        } catch (e: Exception) {
            // FGS na chale to bhi bar dikhao — kaam rukna nahi chahiye
        }
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun showBar() {
        val ctx = this
        val p = Ui.palette(ctx)

        // ---- Edge par round mascot bubble + mic badge + pulsing ring ----
        val bubbleFrame = FrameLayout(ctx)
        pulseRing = View(ctx)
        val ringBg = GradientDrawable()
        ringBg.shape = GradientDrawable.OVAL
        ringBg.setColor(0x00000000)
        ringBg.setStroke(Ui.dp(ctx, 3), 0xFF2DD4BF.toInt())
        pulseRing!!.background = ringBg
        pulseRing!!.alpha = 0f
        val ringLp = FrameLayout.LayoutParams(Ui.dp(ctx, 84), Ui.dp(ctx, 84))
        ringLp.gravity = Gravity.CENTER
        bubbleFrame.addView(pulseRing, ringLp)

        mascotView = MascotView(ctx)
        mascotView!!.elevation = Ui.dp(ctx, 8).toFloat()
        val mascotLp = FrameLayout.LayoutParams(Ui.dp(ctx, 68), Ui.dp(ctx, 68))
        mascotLp.gravity = Gravity.CENTER
        bubbleFrame.addView(mascotView, mascotLp)

        micBtn = Ui.text(ctx, "🎙️", 15f, p.onAccent)
        micBtn!!.gravity = Gravity.CENTER
        micBtn!!.elevation = Ui.dp(ctx, 10).toFloat()
        val badgeLp = FrameLayout.LayoutParams(Ui.dp(ctx, 42), Ui.dp(ctx, 42))
        badgeLp.gravity = Gravity.BOTTOM or Gravity.END
        micBtn!!.layoutParams = badgeLp
        micBtn!!.setOnClickListener { toggleMic() }
        micBtn!!.setOnLongClickListener {
            // Long-press badge = mic bilkul OFF (tap = suno/bhej do)
            Prefs.setMicEnabled(ctx, false)
            val off = ExecutionGuard.onMicOff(lastPartial,
                AgentState.running)
            cancelListen?.invoke(); cancelListen = null
            listening = false
            stopPulse(); updateMicBadge()
            lastPartial = ""
            if (off.dispatchHeard != null &&
                off.dispatchHeard != dispatchedPartial) {
                dispatchedPartial = off.dispatchHeard
                dispatchCommand(off.dispatchHeard)
            } else if (AgentState.running) {
                setStatus("Mic band hai 🔇 — kaam jaari hai: " +
                    AgentState.status)
            } else {
                setStatus("Mic band hai 🔇 — badge dabao to sunoon ga")
            }
            true
        }
        bubbleFrame.addView(micBtn)
        updateMicBadge()

        bubbleParams = WindowManager.LayoutParams(
            Ui.dp(ctx, 92), Ui.dp(ctx, 92),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        bubbleParams!!.gravity = Gravity.TOP or Gravity.START
        bubbleParams!!.x = resources.displayMetrics.widthPixels - Ui.dp(ctx, 98)
        bubbleParams!!.y = Ui.dp(ctx, 190)
        // Messenger chat-head jaisa drag: upar/neeche/dono taraf ghaseeto,
        // chhodo to kinare par snap (halka sa half-hide), drag ke waqt
        // neeche beech me X target — us par chhodo to bubble band.
        // Mic badge alag tap target hai; touch slop se tap/drag alag rehte hain.
        var downX = 0f; var downY = 0f; var startPx = 0; var startPy = 0
        var moved = false
        val slop = Ui.dp(ctx, 10)
        bubbleFrame.setOnTouchListener { _, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startPx = bubbleParams!!.x; startPy = bubbleParams!!.y
                    moved = false; true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (!moved && (kotlin.math.abs(dx) > slop ||
                            kotlin.math.abs(dy) > slop)) {
                        moved = true
                        showCloseTarget()
                    }
                    if (moved) {
                        val w = resources.displayMetrics.widthPixels
                        val h = resources.displayMetrics.heightPixels
                        bubbleParams!!.x = (startPx + dx)
                            .coerceIn(-Ui.dp(ctx, 40), w - Ui.dp(ctx, 52))
                        bubbleParams!!.y = (startPy + dy)
                            .coerceIn(0, h - Ui.dp(ctx, 110))
                        try { wm?.updateViewLayout(bubbleFrame, bubbleParams) }
                        catch (e: Exception) { }
                        highlightCloseTarget(event.rawX, event.rawY)
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> {
                    val wasMoved = moved
                    moved = false
                    hideCloseTarget()
                    if (!wasMoved) {
                        if (event.action == android.view.MotionEvent.ACTION_UP) {
                            // Bubble tap = bolna foran band (barge-in)
                            if (Voice.isSpeaking()) {
                                Voice.stopSpeaking()
                                setStatus("Ruk gaya 🤐 — bolo, sun raha hoon 🎙️")
                                if (Prefs.micEnabled(ctx)) startListeningLoop()
                            } else expandApp()
                        }
                    } else if (isOverClose(event.rawX, event.rawY,
                            resources.displayMetrics.widthPixels,
                            resources.displayMetrics.heightPixels, Ui.dp(ctx, 64))) {
                        dismissOverlay()
                    } else {
                        snapBubbleToEdge(bubbleFrame)
                    }
                    true
                }
                else -> false
            }
        }
        try {
            wm?.addView(bubbleFrame, bubbleParams)
            bubbleWin = bubbleFrame
        } catch (e: Exception) { bubbleWin = null }

        // ---- BUBBLE BAR (v1.9 redesign): chhota slider button, tap se
        // patti khulti/band hoti hai, drag se kahin bhi le jao, type
        // field se app khole baghair hukum, keyboard ke upar rehti hai.
        val container = LinearLayout(ctx)
        container.orientation = LinearLayout.VERTICAL
        container.gravity = Gravity.CENTER_HORIZONTAL

        val slider = Ui.text(ctx, "━  Mahar AI  ━", 12f,
            android.graphics.Color.WHITE, bold = true)
        slider.gravity = Gravity.CENTER
        slider.background = Ui.gradient(20f, ctx)
        slider.elevation = Ui.dp(ctx, 8).toFloat()
        slider.setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 6),
            Ui.dp(ctx, 18), Ui.dp(ctx, 6))
        container.addView(slider)

        val body = LinearLayout(ctx)
        body.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.RECTANGLE
        bg.setColor(0xF01F2937.toInt())
        bg.cornerRadius = Ui.dp(ctx, 26).toFloat()
        bg.setStroke(Ui.dp(ctx, 1), 0xFF14B8A6.toInt())
        body.background = bg
        body.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10),
            Ui.dp(ctx, 12), Ui.dp(ctx, 10))
        body.elevation = Ui.dp(ctx, 10).toFloat()
        val bodyLp = LinearLayout.LayoutParams(
            Ui.dp(ctx, 340), LinearLayout.LayoutParams.WRAP_CONTENT)
        bodyLp.topMargin = Ui.dp(ctx, 6)
        body.layoutParams = bodyLp
        barBody = body

        val statusRow = LinearLayout(ctx)
        statusRow.orientation = LinearLayout.HORIZONTAL
        statusRow.gravity = Gravity.CENTER_VERTICAL
        val pillMascot = MascotView(ctx)
        statusRow.addView(pillMascot,
            LinearLayout.LayoutParams(Ui.dp(ctx, 34), Ui.dp(ctx, 34)))
        statusView = Ui.text(ctx,
            AgentState.status.ifBlank {
                if (Prefs.micEnabled(ctx)) "Sun raha hoon 🎙️"
                else "Mic band hai — 🎙️ dabao ya type karo"
            }, 14f, android.graphics.Color.WHITE)
        statusView!!.maxLines = 2
        val slp = LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        slp.leftMargin = Ui.dp(ctx, 8); slp.rightMargin = Ui.dp(ctx, 8)
        statusRow.addView(statusView, slp)
        statusView!!.setOnLongClickListener { expandApp(); true }
        pauseBtn = pillButton(ctx, "⏸") {
            AgentState.paused = !AgentState.paused
            pauseBtn?.text = if (AgentState.paused) "▶" else "⏸"
            setStatus(if (AgentState.paused) "Ruka hua hai — ▶ dabao"
                      else "Phir se kaam shuru…")
        }
        statusRow.addView(pauseBtn)
        statusRow.addView(pillButton(ctx, "⏹ STOP") {
            AgentState.stopped = true; AgentState.paused = false
            Voice.stopSpeaking(); setStatus("Kaam rok diya gaya.")
        })
        body.addView(statusRow)

        // Function buttons — sab barabar size
        val fnRow = LinearLayout(ctx)
        fnRow.orientation = LinearLayout.HORIZONTAL
        fnRow.setPadding(0, Ui.dp(ctx, 8), 0, 0)
        fun fnBtn(label: String, action: () -> Unit): TextView {
            val b = Ui.text(ctx, label, 18f,
                android.graphics.Color.WHITE)
            b.gravity = Gravity.CENTER
            b.background = Ui.rounded(0xFF374151.toInt(), 16f, ctx)
            b.setPadding(0, Ui.dp(ctx, 9), 0, Ui.dp(ctx, 9))
            val lp = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.leftMargin = Ui.dp(ctx, 3); lp.rightMargin = Ui.dp(ctx, 3)
            b.layoutParams = lp
            Ui.pressAnim(b)
            b.setOnClickListener { action() }
            return b
        }
        fnRow.addView(fnBtn("🎙️") { toggleMic() })
        fnRow.addView(fnBtn("⌨️") { toggleTypeRow() })
        fnRow.addView(fnBtn("🌐") {
            val i = Intent(ctx, MainActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP)
            i.putExtra("open_browser", true)
            startActivity(i)
        })
        fnRow.addView(fnBtn("📞") {
            val i = Intent(ctx, CallModeActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        })
        fnRow.addView(fnBtn("⚙️") {
            val i = Intent(ctx, SettingsActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        })
        fnRow.addView(fnBtn("✕") { setBarExpanded(false) })
        body.addView(fnRow)

        // Type row: app khole baghair hukum likho + bhejo
        val tRow = LinearLayout(ctx)
        tRow.orientation = LinearLayout.HORIZONTAL
        tRow.gravity = Gravity.CENTER_VERTICAL
        tRow.setPadding(0, Ui.dp(ctx, 8), 0, 0)
        tRow.visibility = View.GONE
        val input = EditText(ctx)
        input.hint = "Hukum likho… maslan: YouTube kholo"
        input.setHintTextColor(0xFF9CA3AF.toInt())
        input.setTextColor(android.graphics.Color.WHITE)
        input.textSize = 15f
        input.maxLines = 1
        input.background = Ui.rounded(0xFF111827.toInt(), 18f, ctx,
            0xFF14B8A6.toInt(), 1)
        input.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 10),
            Ui.dp(ctx, 14), Ui.dp(ctx, 10))
        val iLp = LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        input.layoutParams = iLp
        typeInput = input
        tRow.addView(input)
        val send = Ui.text(ctx, "➤", 18f, android.graphics.Color.WHITE,
            bold = true)
        send.gravity = Gravity.CENTER
        send.background = Ui.gradientCircle()
        val sLp = LinearLayout.LayoutParams(Ui.dp(ctx, 44), Ui.dp(ctx, 44))
        sLp.leftMargin = Ui.dp(ctx, 6)
        send.layoutParams = sLp
        Ui.pressAnim(send)
        send.setOnClickListener { sendTyped() }
        tRow.addView(send)
        input.setOnEditorActionListener { _, _, _ -> sendTyped(); true }
        typeRow = tRow
        body.addView(tRow)
        container.addView(body)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        params.y = Ui.dp(ctx, 22)
        barBaseY = params.y
        // ADJUST_NOTHING: patti ki jagah hum khud smooth animate karte
        // hain. RESIZE + manual move dono saath = double jump/glitch tha.
        params.softInputMode =
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        // Slider: tap = kholo/band karo, drag = patti kahin bhi le jao
        var sDownX = 0f; var sDownY = 0f; var sStartX = 0; var sStartY = 0
        var sMoved = false
        slider.setOnTouchListener { _, ev ->
            when (ev.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    sDownX = ev.rawX; sDownY = ev.rawY
                    sStartX = params.x; sStartY = params.y
                    sMoved = false; true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (typingMode) return@setOnTouchListener true
                    val dx = (ev.rawX - sDownX).toInt()
                    val dy = (ev.rawY - sDownY).toInt()
                    if (kotlin.math.abs(dx) > Ui.dp(ctx, 10) ||
                        kotlin.math.abs(dy) > Ui.dp(ctx, 10)) sMoved = true
                    if (sMoved) {
                        params.x = sStartX + dx
                        // BOTTOM gravity: upar drag = y barhao
                        params.y = (sStartY - dy).coerceAtLeast(0)
                        barBaseY = params.y
                        try { wm?.updateViewLayout(container, params) }
                        catch (e: Exception) { }
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    if (!sMoved) setBarExpanded(!barExpanded)
                    true
                }
                else -> false
            }
        }
        // Keyboard height: WindowInsets (asal IME height). Purana
        // GlobalLayoutListener har layout par updateViewLayout karta
        // tha, jo phir layout trigger karta tha — feedback loop hi
        // glitch/atakne ki jad tha. Ab: insets + hysteresis + smooth
        // animation, aur sirf typing ke waqt.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(
            container) { _, insets ->
            val imeH = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.ime()).bottom
            onImeHeight(imeH)
            insets
        }
        // Back press: pehle keyboard band, phir patti band
        input.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK &&
                event.action == android.view.KeyEvent.ACTION_DOWN) {
                if (typingMode &&
                    ImeMath.keyboardVisible(lastImeH, Ui.dp(ctx, 120))) {
                    setTypingMode(false)
                } else {
                    setTypingMode(false)
                    setBarExpanded(false)
                }
                true
            } else false
        }
        try {
            wm?.addView(container, params)
            bar = container
            barParams = params
            schedulePillHide()
        } catch (e: Exception) { bar = null }
    }

    /** Patti kholo/band karo — slider hamesha rehta hai, chipki nahi. */
    private fun setBarExpanded(open: Boolean) {
        barExpanded = open
        val body = barBody ?: return
        if (open) {
            body.visibility = View.VISIBLE
            body.alpha = 0f; body.translationY = Ui.dp(this, 14).toFloat()
            body.animate().alpha(1f).translationY(0f)
                .setDuration(220).start()
            try { bar?.visibility = View.VISIBLE } catch (e: Exception) { }
        } else {
            if (typingMode) setTypingMode(false)
            body.animate().alpha(0f)
                .translationY(Ui.dp(this, 14).toFloat())
                .setDuration(180)
                .withEndAction { body.visibility = View.GONE }.start()
        }
    }

    private fun toggleTypeRow() {
        val row = typeRow ?: return
        if (row.visibility == View.VISIBLE && typingMode) {
            setTypingMode(false)
            row.visibility = View.GONE
        } else {
            setBarExpanded(true)
            row.visibility = View.VISIBLE
            setTypingMode(true)
        }
    }

    /**
     * Typing mode ON: FLAG_NOT_FOCUSABLE hatao (sirf ab), focus +
     * keyboard. OFF: keyboard band, flag wapas, patti asal jagah
     * smooth wapas — dusri app par focus atakna khatam.
     */
    private fun setTypingMode(on: Boolean) {
        val params = barParams ?: return
        typingMode = on
        if (on) {
            params.flags = params.flags and
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            try { wm?.updateViewLayout(bar, params) } catch (e: Exception) { }
            // Layout settle hone ke baad focus+keyboard (aik hi frame
            // me sab karne se keyboard khulte hi glitch hota tha)
            bar?.post {
                typeInput?.requestFocus()
                try {
                    val imm = getSystemService(INPUT_METHOD_SERVICE)
                        as InputMethodManager
                    imm.showSoftInput(typeInput,
                        InputMethodManager.SHOW_IMPLICIT)
                } catch (e: Exception) { }
            }
            startImePoll()
        } else {
            stopImePoll()
            hideKeyboard()
            typeInput?.clearFocus()
            params.flags = params.flags or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            lastImeH = 0
            animateBarY(barBaseY)
            try { wm?.updateViewLayout(bar, params) } catch (e: Exception) { }
        }
    }

    /** IME height aya: patti smooth keyboard ke upar / asal jagah. */
    private fun onImeHeight(imeH: Int) {
        if (!typingMode && imeH == 0) return
        lastImeH = imeH
        val threshold = Ui.dp(this, 120)
        val target = ImeMath.targetY(barBaseY, imeH, threshold)
        val params = barParams ?: return
        if (ImeMath.shouldMove(params.y, target, Ui.dp(this, 24)))
            animateBarY(target)
        // Keyboard band ho gaya (back/swipe) lekin typing mode on hai:
        // flag wapas + asal jagah, taake dusri app atak na jaye.
        if (typingMode && !ImeMath.keyboardVisible(imeH, threshold) &&
            imeH == 0) {
            main.postDelayed({
                if (typingMode && lastImeH == 0) setTypingMode(false)
            }, 350)
        }
    }

    /** Insets na milein to visible-frame poll — sirf typing me,
     *  hysteresis ke saath, loop nahi ban sakta. */
    private fun startImePoll() {
        stopImePoll()
        val r = object : Runnable {
            override fun run() {
                if (!typingMode) return
                try {
                    val rect = Rect()
                    bar?.getWindowVisibleDisplayFrame(rect)
                    val screenH = resources.displayMetrics.heightPixels
                    val imeH = (screenH - rect.bottom).coerceAtLeast(0)
                    // Sirf tab jab insets ne kuch na diya ho
                    if (imeH > Ui.dp(this@OverlayService, 120) &&
                        lastImeH == 0) onImeHeight(imeH)
                } catch (e: Exception) { }
                main.postDelayed(this, 250)
            }
        }
        imePoll = r
        main.postDelayed(r, 400)
    }

    private fun stopImePoll() {
        imePoll?.let { main.removeCallbacks(it) }
        imePoll = null
    }

    /** Patti ki y smooth badlo — jump nahi, animation ke darmiyan
     *  dobara move nahi (glitch guard). */
    private fun animateBarY(targetY: Int) {
        val params = barParams ?: return
        val container = bar ?: return
        if (imeAnimating || params.y == targetY) return
        imeAnimating = true
        val startY = params.y
        val anim = android.animation.ValueAnimator.ofInt(startY, targetY)
        anim.duration = 200
        anim.interpolator =
            android.view.animation.DecelerateInterpolator()
        anim.addUpdateListener { a ->
            params.y = a.animatedValue as Int
            try { wm?.updateViewLayout(container, params) }
            catch (e: Exception) { }
        }
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                imeAnimating = false
                params.y = targetY
                try { wm?.updateViewLayout(container, params) }
                catch (e: Exception) { }
            }
        })
        anim.start()
    }

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE)
                as InputMethodManager
            typeInput?.windowToken?.let {
                imm.hideSoftInputFromWindow(it, 0)
            }
        } catch (e: Exception) { }
    }

    /** Type kiya hukum — mic se bilkul alag, app khole baghair chalta hai. */
    private fun sendTyped() {
        val text = typeInput?.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        typeInput?.setText("")
        setTypingMode(false)
        typeRow?.visibility = View.GONE
        dispatchCommand(text)
    }

    /** Hukum chalao — mic ON/OFF se is ka koi taluq nahi. */
    private fun dispatchCommand(text: String) {
        setStatus("Samajh gaya ✓ kaam kar raha hoon: \"$text\"")
        val handler = AgentState.voiceCommandHandler
        if (handler != null) handler(text)
        else {
            val i = Intent(this, MainActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP)
            i.putExtra("voice_cmd", text)
            startActivity(i)
        }
    }

    private fun pillButton(ctx: Context, label: String, onClick: () -> Unit): TextView {
        val b = Ui.text(ctx, label, 13f, android.graphics.Color.WHITE, bold = true)
        b.gravity = Gravity.CENTER
        b.background = Ui.rounded(0xFF374151.toInt(), 18f, ctx)
        b.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 7), Ui.dp(ctx, 12), Ui.dp(ctx, 7))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = Ui.dp(ctx, 6)
        b.layoutParams = lp
        b.setOnClickListener { onClick() }
        return b
    }

    private fun expandApp() {
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(i)
    }

    /**
     * Mic badge tap = SUNO. Pehle ye toggle tha: mic pehle se ON ho to
     * tap use OFF kar deta tha — user ko lagta tha popup sun hi nahi
     * raha. Ab: sun nahi raha to suno; sun raha hai aur kuch suna hai
     * to wahi hukum bhej do; kuch nahi suna to band. Long-press = OFF.
     */
    private fun toggleMic() {
        micBtn?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (listening) {
            val heard = lastPartial.trim()
            cancelListen?.invoke(); cancelListen = null
            listening = false
            stopPulse()
            lastPartial = ""
            if (heard.length >= 3 && heard != dispatchedPartial &&
                !Voice.isStopCommand(heard)) {
                dispatchedPartial = heard
                dispatchCommand(heard)
                waitIdleThenListen()
            } else {
                setStatus("Mic band hai 🔇 — badge dabao to phir sunoon ga")
            }
            updateMicBadge()
            return
        }
        Prefs.setMicEnabled(this, true)
        updateMicBadge()
        if (!Perms.micOn(this)) {
            keepPillUntil = System.currentTimeMillis() + 30_000
            setStatus("🎙️ Microphone permission nahi hai — Mahar AI " +
                "khol kar permission do, phir badge dabao.")
            return
        }
        Voice.stopSpeaking()
        silentStreak = 0
        startListeningLoop()
    }

    private fun updateMicBadge() {
        val badge = micBtn ?: return
        val p = Ui.palette(this)
        if (Prefs.micEnabled(this)) {
            badge.text = "🎙️"
            badge.background = Ui.circle(p.accent)
            badge.alpha = 1f
        } else {
            badge.text = "🔇"
            badge.background = Ui.circle(0xFF9CA3AF.toInt())
            badge.alpha = 0.75f
        }
    }

    /** Mic ON ho to hukum suno, jawab ke baad phir suno — app kholna nahi parta. */
    /** Android 14: background mic ke liye microphone-type FGS lazmi hai. */
    private fun promoteMicForeground(): Boolean {
        if (Build.VERSION.SDK_INT < 30) return true
        if (!Perms.micOn(this)) return false
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val notif: Notification = NotificationCompat.Builder(this, "mahar_ai_bar")
                .setSmallIcon(R.drawable.ic_stat_mascot)
                .setContentTitle("Mahar AI sun raha hai 🎙️")
                .setContentText("Mic band karne ke liye bubble par 🎙️ badge dabao")
                .setOngoing(true)
                .build()
            startForeground(7, notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            return true
        } catch (e: Exception) {
            // Khamoshi se fail = mic band lekin pata nahi. Wajah saaf.
            keepPillUntil = System.currentTimeMillis() + 30_000
            setStatus("🎙️ Background mic Android ne roka hai — " +
                "Mahar AI aik dafa kholo, phir badge dabao. " +
                "Battery setting me Mahar AI ko Unrestricted bhi karo.")
            return false
        }
    }

    private fun startListeningLoop() {
        // SpeechRecognizer sirf main thread par banta/chalta hai
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { startListeningLoop() }
            return
        }
        if (!Prefs.micEnabled(this) || listening) return
        if (!Perms.micOn(this)) {
            keepPillUntil = System.currentTimeMillis() + 30_000
            setStatus("🎙️ Microphone permission nahi hai — Mahar AI " +
                "khol kar permission do, phir badge dabao.")
            return
        }
        if (!promoteMicForeground()) return
        listening = true
        lastPartialAt = System.currentTimeMillis()
        listenWatchdog?.let { main.removeCallbacks(it) }
        val wd = Runnable {
            if (!listening) return@Runnable
            // 20s se koi partial/result nahi = recognizer atak gaya.
            // Suna hua hukum bhej do, warna dobara suno — atakna nahi.
            val heard = lastPartial.trim()
            cancelListen?.invoke(); cancelListen = null
            listening = false
            stopPulse()
            lastPartial = ""
            if (heard.length >= 3 && heard != dispatchedPartial &&
                !Voice.isStopCommand(heard)) {
                dispatchedPartial = heard
                dispatchCommand(heard)
                waitIdleThenListen()
            } else if (Prefs.micEnabled(this)) {
                setStatus("🎙️ Dobara sun raha hoon… bolo")
                main.postDelayed({ startListeningLoop() }, 600)
            }
        }
        listenWatchdog = wd
        main.postDelayed(wd, 20_000)
        setStatus("Sun raha hoon 🎙️ bolo…")
        startPulse()
        beepCue()
        cancelListen = Voice.listenOnce(this,
            onState = { state ->
                if (state == "listening") return@listenOnce
                listening = false
                listenWatchdog?.let { main.removeCallbacks(it) }
                stopPulse()
                if (state == "cancelled" || !Prefs.micEnabled(this)) return@listenOnce
                if (state.startsWith("error:")) {
                    // Kuch suna tha to error par bhi hukum mukammal —
                    // suna hua hukum cancel NAHI hota.
                    val heard = lastPartial.trim()
                    if (heard.length >= 3 && heard != dispatchedPartial &&
                        !Voice.isStopCommand(heard)) {
                        lastPartial = ""
                        dispatchedPartial = heard
                        dispatchCommand(heard)
                        waitIdleThenListen()
                        return@listenOnce
                    }
                    // error:<KIND>:<msg> — kind ke hisaab se dobara suno
                    val parts = state.removePrefix("error:").split(":", limit = 2)
                    val kind = try {
                        Voice.ErrorKind.valueOf(parts[0])
                    } catch (e: Exception) { Voice.ErrorKind.RETRY_FAST }
                    val msg = parts.getOrNull(1) ?: "Nahi suna — dobara bolo 🎙️"
                    silentStreak++
                    val delay = Voice.retryDelayMs(kind, silentStreak)
                    if (delay < 0) {
                        // Error pill par saaf + dair tak dikhe + retry rasta
                        keepPillUntil = System.currentTimeMillis() + 30_000
                        setStatus("🎙️ $msg Badge dabao to dobara sunoon ga.")
                        if (Prefs.popupVoice(this))
                            Voice.speak(this, msg)
                    } else {
                        setStatus("🎙️ $msg Dobara sun raha hoon…")
                        main.postDelayed({ startListeningLoop() }, delay)
                    }
                }
            },
            onResult = { text ->
                silentStreak = 0
                // Apni hi awaz ka echo hai to ignore, sunte raho
                if (Voice.isSpeaking() &&
                    Voice.isEcho(text, Voice.currentSpokenText()) &&
                    !Voice.isStopCommand(text)) {
                    startListeningLoop()
                    return@listenOnce
                }
                // Barge-in: user bola to main foran chup
                val wasSpeaking = Voice.isSpeaking()
                if (wasSpeaking) Voice.stopSpeaking()
                if (Voice.isStopCommand(text)) {
                    setStatus("Ruk gaya 🤐 — bolo, sun raha hoon 🎙️")
                    startListeningLoop()
                    return@listenOnce
                }
                if (Voice.isMicOffCommand(text)) {
                    Prefs.setMicEnabled(this, false)
                    updateMicBadge()
                    micBtn?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    setStatus("Mic band hai 🔇 — badge dabao to phir sunoon ga")
                    return@listenOnce
                }
                lastPartial = ""
                dispatchedPartial = text
                dispatchCommand(text)
                waitIdleThenListen()
            },
            onPartial = { partial ->
                // Barge-in: bolte hue user ki awaz aye to foran chup,
                // lekin apni awaz ke echo par nahi
                if (Voice.isSpeaking() &&
                    (Voice.isStopCommand(partial) ||
                        !Voice.isEcho(partial, Voice.currentSpokenText()))) {
                    Voice.stopSpeaking()
                    setStatus("Ruk gaya 🤐 — bolo…")
                } else {
                    lastPartial = partial
                    lastPartialAt = System.currentTimeMillis()
                    silentStreak = 0
                    setStatus("Sun raha hoon 🎙️ $partial…")
                }
            })
    }

    /** Sunna shuru hone par halki beep + vibration — pata chale mic khula hai. */
    private fun beepCue() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
            main.postDelayed({ try { tone.release() } catch (e: Exception) { } }, 250)
        } catch (e: Exception) { }
        try {
            val vib = getSystemService(VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= 26) {
                vib?.vibrate(VibrationEffect.createOneShot(35,
                    VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION") vib?.vibrate(35)
            }
        } catch (e: Exception) { }
    }

    private fun waitIdleThenListen() {
        main.postDelayed({
            if (!Prefs.micEnabled(this)) return@postDelayed
            // Kaam chal raha ho to ruko; lekin main bol raha hoon to
            // SUNTE raho taake user beech me rok sake (barge-in)
            if (AgentState.running && !Voice.isSpeaking()) waitIdleThenListen()
            else startListeningLoop()
        }, 700)
    }

    private fun startPulse() {
        stopPulse()
        val target = micBtn ?: return
        pulse = ObjectAnimator.ofPropertyValuesHolder(target,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.35f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.35f)).apply {
            duration = 450
            repeatMode = ObjectAnimator.REVERSE
            repeatCount = Animation.INFINITE
            start()
        }
        mascotView?.animate()?.scaleX(1.08f)?.scaleY(1.08f)?.setDuration(300)?.start()
        ringAnimator?.cancel()
        pulseRing?.let { ring ->
            ring.alpha = 0.9f
            ringAnimator = ObjectAnimator.ofPropertyValuesHolder(ring,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.82f, 1.12f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.82f, 1.12f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0.9f, 0.15f)).apply {
                duration = 1100
                repeatMode = ObjectAnimator.RESTART
                repeatCount = Animation.INFINITE
                start()
            }
        }
    }

    private fun stopPulse() {
        pulse?.cancel(); pulse = null
        ringAnimator?.cancel(); ringAnimator = null
        pulseRing?.alpha = 0f
        micBtn?.scaleX = 1f; micBtn?.scaleY = 1f
        mascotView?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(300)?.start()
    }

    private fun barButton(ctx: Context, p: Ui.Palette, label: String,
                          onClick: () -> Unit): TextView {
        val b = Ui.text(ctx, label, 17f, p.text)
        b.gravity = Gravity.CENTER
        b.background = Ui.circle(p.surface2)
        val lp = LinearLayout.LayoutParams(Ui.dp(ctx, 42), Ui.dp(ctx, 42))
        lp.leftMargin = Ui.dp(ctx, 5)
        b.layoutParams = lp
        b.setOnClickListener { onClick() }
        return b
    }

    fun setStatus(s: String) {
        main.post {
            statusView?.text = s
            try { bar?.visibility = View.VISIBLE } catch (e: Exception) { }
            schedulePillHide()
        }
    }

    private fun schedulePillHide() {
        main.removeCallbacks(pillHideRunnable)
        // Kaam chal raha ho ya mic sun raha ho to pill dikhta rahe,
        // warna 5 second baad ghayab taake dusri app aaram se chale.
        if (!AgentState.running && !listening) {
            val keep = keepPillUntil - System.currentTimeMillis()
            main.postDelayed(pillHideRunnable,
                if (keep > 5000) keep else 5000)
        }
    }

    // ---------- Chat-head drag: X target + snap + dismiss ----------
    private fun showCloseTarget() {
        if (closeTarget != null) return
        val ctx = this
        val x = Ui.text(ctx, "✕", 26f, android.graphics.Color.WHITE, bold = true)
        x.gravity = Gravity.CENTER
        x.background = Ui.circle(0xCC374151.toInt())
        x.elevation = Ui.dp(ctx, 10).toFloat()
        val params = WindowManager.LayoutParams(
            Ui.dp(ctx, 68), Ui.dp(ctx, 68),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        params.y = Ui.dp(ctx, 36)
        try {
            wm?.addView(x, params)
            closeTarget = x
        } catch (e: Exception) { closeTarget = null }
    }

    private fun hideCloseTarget() {
        removeView(closeTarget); closeTarget = null
    }

    private fun highlightCloseTarget(rawX: Float, rawY: Float) {
        val x = closeTarget ?: return
        val over = isOverClose(rawX, rawY,
            resources.displayMetrics.widthPixels,
            resources.displayMetrics.heightPixels, Ui.dp(this, 64))
        x.background = Ui.circle(if (over) 0xFFDC2626.toInt() else 0xCC374151.toInt())
        val scale = if (over) 1.25f else 1f
        x.scaleX = scale; x.scaleY = scale
    }

    private fun snapBubbleToEdge(bubbleFrame: FrameLayout) {
        val params = bubbleParams ?: return
        val w = resources.displayMetrics.widthPixels
        val centerX = params.x + Ui.dp(this, 46)
        params.x = snapX(centerX, w, Ui.dp(this, 92), Ui.dp(this, 18))
        // Kinara badla to mic badge andar wali taraf rakho taake dab sake
        val badgeLp = micBtn?.layoutParams as? FrameLayout.LayoutParams
        if (badgeLp != null) {
            badgeLp.gravity = Gravity.BOTTOM or
                if (centerX < w / 2) Gravity.END else Gravity.START
            micBtn?.layoutParams = badgeLp
        }
        try { wm?.updateViewLayout(bubbleFrame, params) } catch (e: Exception) { }
    }

    /** X par drop: bubble band. Wapas lane ke liye notification + app. */
    private fun dismissOverlay() {
        cancelListen?.invoke(); cancelListen = null
        listening = false
        stopPulse()
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val openIntent = PendingIntent.getActivity(this, 1,
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("show_bubble", true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notif = NotificationCompat.Builder(this, "mahar_ai_bar")
                .setSmallIcon(R.drawable.ic_stat_mascot)
                .setContentTitle("Mahar AI bubble band hai")
                .setContentText("Wapas lane ke liye tap karo, ya Mahar AI app kholo")
                .setContentIntent(openIntent)
                .setAutoCancel(true)
                .build()
            nm.notify(8, notif)
        } catch (e: Exception) { }
        stopSelf()
    }

    /** Jahan AI tap karne wala hai wahan gola dikhao. */
    fun tapRing(x: Int, y: Int) {
        main.post {
            removeView(ring)
            val size = Ui.dp(this, 64)
            val v = View(this)
            val ringBg = GradientDrawable()
            ringBg.shape = GradientDrawable.OVAL
            ringBg.setColor(0x220D9488)
            ringBg.setStroke(Ui.dp(this, 3), 0xFF0D9488.toInt())
            v.background = ringBg
            val params = WindowManager.LayoutParams(
                size, size, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT)
            params.gravity = Gravity.TOP or Gravity.START
            params.x = x - size / 2
            params.y = y - size / 2
            try {
                wm?.addView(v, params)
                ring = v
                v.scaleX = 0.5f; v.scaleY = 0.5f; v.alpha = 0f
                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220).start()
                main.postDelayed({ removeView(v); if (ring === v) ring = null }, 900)
            } catch (e: Exception) { }
        }
    }

    /**
     * Confirmation patti par: Haan/Nahi button + bol kar jawab
     * ("haan bhejo" / "nahi roko"). Background thread se call hota hai.
     */
    fun askConfirm(question: String): Boolean {
        val latch = CountDownLatch(1)
        var answer = false
        var decided = false
        fun decide(value: Boolean, root: View?) {
            if (decided) return
            decided = true
            answer = value
            main.post {
                removeView(root)
                if (Prefs.micEnabled(this)) {
                    main.postDelayed({ startListeningLoop() }, 800)
                }
            }
            latch.countDown()
        }
        main.post {
            val ctx = this
            val p = Ui.palette(ctx)
            val root = LinearLayout(ctx)
            root.orientation = LinearLayout.VERTICAL
            val bg = GradientDrawable()
            bg.shape = GradientDrawable.RECTANGLE
            bg.setColor(if (p.dark) 0xFA26221E.toInt() else 0xFAFFFFFF.toInt())
            bg.cornerRadius = Ui.dp(ctx, 22).toFloat()
            bg.setStroke(Ui.dp(ctx, 1), p.border)
            root.background = bg
            root.setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 16), Ui.dp(ctx, 18), Ui.dp(ctx, 16))
            root.elevation = Ui.dp(ctx, 10).toFloat()
            val head = Ui.row(ctx)
            head.addView(MascotView(ctx),
                LinearLayout.LayoutParams(Ui.dp(ctx, 44), Ui.dp(ctx, 44)))
            val q = Ui.text(ctx, question, 16f, p.text, bold = true)
            val qlp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            qlp.leftMargin = Ui.dp(ctx, 10)
            head.addView(q, qlp)
            root.addView(head)
            val voiceHint = Ui.text(ctx,
                "Bol kar bhi jawab de sakte ho: \"haan bhejo\" ya \"nahi roko\"",
                13f, p.muted)
            val vhlp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            vhlp.topMargin = Ui.dp(ctx, 8)
            root.addView(voiceHint, vhlp)
            val row = Ui.row(ctx)
            val yes = Ui.primaryButton(ctx, p, "Haan, karo")
            val no = Ui.ghostButton(ctx, p, "Nahi")
            val yesLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            yesLp.rightMargin = Ui.dp(ctx, 10)
            row.addView(yes, yesLp)
            row.addView(no, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val rowLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            rowLp.topMargin = Ui.dp(ctx, 14)
            root.addView(row, rowLp)
            val width = (resources.displayMetrics.widthPixels * 0.92f).toInt()
            val params = WindowManager.LayoutParams(
                width, WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT)
            params.gravity = Gravity.CENTER
            yes.setOnClickListener { decide(true, root) }
            no.setOnClickListener { decide(false, root) }
            try {
                confirmRoot = root
                wm?.addView(root, params)
                // Sawal bol kar bhi sunao, phir voice jawab suno
                Voice.speak(ctx, question)
                if (Perms.micOn(ctx) && Prefs.micEnabled(ctx)) {
                    cancelListen?.invoke(); cancelListen = null; listening = false
                    main.postDelayed({
                        if (!decided) {
                            Voice.listenOnce(ctx,
                                onState = { },
                                onResult = { text ->
                                    val yn = Voice.parseYesNo(text)
                                    if (yn != null) decide(yn, root)
                                })
                        }
                    }, 1600)
                }
            } catch (e: Exception) { decide(false, null) }
        }
        val decidedInTime = latch.await(90, TimeUnit.SECONDS)
        if (!decidedInTime) {
            // Timeout: card hatao, jawab "nahi" samjho
            main.post {
                removeView(confirmRoot); confirmRoot = null
                setStatus("Jawab nahi mila — kaam rok diya.")
            }
        }
        return answer
    }

    private fun removeView(v: View?) {
        if (v == null) return
        try { wm?.removeView(v) } catch (e: Exception) { }
    }

    companion object {
        @Volatile var instance: OverlayService? = null
        @Volatile private var ownForeground = true
        fun ownAppForeground(): Boolean = ownForeground

        fun canShow(ctx: Context): Boolean =
            Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(ctx)

        fun show(ctx: Context) {
            if (!canShow(ctx) || instance != null) return
            try {
                val i = Intent(ctx, OverlayService::class.java)
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i)
                else ctx.startService(i)
            } catch (e: Exception) { }
        }

        fun hide(ctx: Context) {
            try { ctx.stopService(Intent(ctx, OverlayService::class.java)) }
            catch (e: Exception) { }
        }

        /** Bubble chhodne par qareebi kinare ka x (halka half-hide). */
        fun snapX(centerX: Int, screenW: Int, bubbleW: Int, hidePx: Int): Int =
            if (centerX < screenW / 2) -hidePx else screenW - bubbleW + hidePx

        /** Ungli neeche beech wale X target ke qareeb hai ya nahi. */
        fun isOverClose(rawX: Float, rawY: Float, screenW: Int,
                        screenH: Int, radiusPx: Int): Boolean {
            val cx = screenW / 2f
            val cy = screenH - radiusPx * 1.6f
            val dx = rawX - cx
            val dy = rawY - cy
            return dx * dx + dy * dy <= radiusPx.toFloat() * radiusPx * 2.2f
        }

        fun updateStatus(s: String) { instance?.setStatus(s) }
        /** Apni app foreground ho to bubble/pill chhupao — chat ke upar na aye. */
        fun setOwnAppForeground(foreground: Boolean) {
            ownForeground = foreground
            val svc = instance ?: return
            svc.main.post {
                val vis = if (foreground) View.GONE else View.VISIBLE
                svc.bubbleWin?.visibility = vis
                if (!foreground) svc.schedulePillHide()
                else svc.bar?.visibility = View.GONE
            }
        }
        fun showTapRing(x: Int, y: Int) { instance?.tapRing(x, y) }
        fun isShowing(): Boolean = instance != null
    }
}
