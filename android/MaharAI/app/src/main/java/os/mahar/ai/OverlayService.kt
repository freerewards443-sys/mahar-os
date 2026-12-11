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
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.Animation
import android.view.HapticFeedbackConstants
import android.widget.FrameLayout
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
    private var bubbleWin: FrameLayout? = null // edge par round mascot bubble
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var pulseRing: View? = null
    private var ringAnimator: ObjectAnimator? = null
    private var statusView: TextView? = null
    private var pauseBtn: TextView? = null
    private var micBtn: TextView? = null // mascot ke corner par mic badge
    private var cancelListen: (() -> Unit)? = null
    @Volatile private var listening = false
    private var silentStreak = 0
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
        stopPulse()
        removeView(bar); bar = null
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
        val badgeLp = FrameLayout.LayoutParams(Ui.dp(ctx, 32), Ui.dp(ctx, 32))
        badgeLp.gravity = Gravity.BOTTOM or Gravity.END
        micBtn!!.layoutParams = badgeLp
        micBtn!!.setOnClickListener { toggleMic() }
        bubbleFrame.addView(micBtn)
        updateMicBadge()

        bubbleParams = WindowManager.LayoutParams(
            Ui.dp(ctx, 92), Ui.dp(ctx, 92),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        bubbleParams!!.gravity = Gravity.TOP or Gravity.END
        bubbleParams!!.x = Ui.dp(ctx, 6)
        bubbleParams!!.y = Ui.dp(ctx, 190)
        // Bubble drag karo; tap = app kholo (mic badge alag hai)
        var downX = 0f; var downY = 0f; var startPx = 0; var startPy = 0; var moved = false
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
                    if (kotlin.math.abs(dx) > 12 || kotlin.math.abs(dy) > 12) moved = true
                    if (moved) {
                        bubbleParams!!.gravity = Gravity.TOP or Gravity.START
                        bubbleParams!!.x = (resources.displayMetrics.widthPixels -
                            Ui.dp(ctx, 98) - startPx + dx).coerceAtLeast(0)
                        bubbleParams!!.y = (startPy + dy).coerceAtLeast(0)
                        try { wm?.updateViewLayout(bubbleFrame, bubbleParams) }
                        catch (e: Exception) { }
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    if (!moved) expandApp()
                    true
                }
                else -> false
            }
        }
        try {
            wm?.addView(bubbleFrame, bubbleParams)
            bubbleWin = bubbleFrame
        } catch (e: Exception) { bubbleWin = null }

        // ---- Neeche slim dark status pill ----
        val root = LinearLayout(ctx)
        root.orientation = LinearLayout.HORIZONTAL
        root.gravity = Gravity.CENTER_VERTICAL
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.RECTANGLE
        bg.setColor(0xF01F2937.toInt())
        bg.cornerRadius = Ui.dp(ctx, 26).toFloat()
        root.background = bg
        root.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 7), Ui.dp(ctx, 10), Ui.dp(ctx, 7))
        root.elevation = Ui.dp(ctx, 8).toFloat()

        val pillMascot = MascotView(ctx)
        root.addView(pillMascot, LinearLayout.LayoutParams(Ui.dp(ctx, 34), Ui.dp(ctx, 34)))

        statusView = Ui.text(ctx,
            AgentState.status.ifBlank {
                if (Prefs.micEnabled(ctx)) "Mahar AI listening…"
                else "Mic band hai — 🎙️ badge dabao"
            },
            14f, android.graphics.Color.WHITE)
        statusView!!.maxLines = 2
        val slp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        slp.leftMargin = Ui.dp(ctx, 8); slp.rightMargin = Ui.dp(ctx, 8)
        root.addView(statusView, slp)
        statusView!!.setOnLongClickListener { expandApp(); true }

        pauseBtn = pillButton(ctx, "⏸ Pause") {
            AgentState.paused = !AgentState.paused
            pauseBtn?.text = if (AgentState.paused) "▶ Chalao" else "⏸ Pause"
            setStatus(if (AgentState.paused) "Ruka hua hai — ▶ dabao to aage barhoon"
                      else "Phir se kaam shuru…")
        }
        root.addView(pauseBtn)
        root.addView(pillButton(ctx, "⏹ Stop") {
            AgentState.stopped = true
            AgentState.paused = false
            Voice.stopSpeaking()
            setStatus("Kaam rok diya gaya.")
        })

        val width = (resources.displayMetrics.widthPixels * 0.94f).toInt()
        val params = WindowManager.LayoutParams(
            width, WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        params.y = Ui.dp(ctx, 22)
        try {
            wm?.addView(root, params)
            bar = root
        } catch (e: Exception) { bar = null }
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

    /** Mic badge toggle: ON = sunta rahe, OFF = bilkul khamosh, koi recognition nahi. */
    private fun toggleMic() {
        val nowOn = !Prefs.micEnabled(this)
        Prefs.setMicEnabled(this, nowOn)
        micBtn?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        updateMicBadge()
        if (nowOn) {
            if (!Perms.micOn(this)) {
                setStatus("Microphone permission nahi hai — Mahar AI khol kar Settings se on karo.")
                return
            }
            Voice.stopSpeaking()
            promoteMicForeground()
            setStatus("Sun raha hoon 🎙️")
            startListeningLoop()
        } else {
            cancelListen?.invoke(); cancelListen = null
            listening = false
            stopPulse()
            setStatus("Mic band hai 🔇 — badge dabao to phir sunoon ga")
        }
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
    private fun promoteMicForeground() {
        if (Build.VERSION.SDK_INT < 30 || !Perms.micOn(this)) return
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
        } catch (e: Exception) { }
    }

    private fun startListeningLoop() {
        if (!Prefs.micEnabled(this) || listening) return
        if (!Perms.micOn(this)) return
        promoteMicForeground()
        listening = true
        setStatus("Sun raha hoon 🎙️ bolo…")
        startPulse()
        cancelListen = Voice.listenOnce(this,
            onState = { state ->
                if (state == "listening") return@listenOnce
                listening = false
                stopPulse()
                if (state == "cancelled" || !Prefs.micEnabled(this)) return@listenOnce
                if (state.startsWith("error:")) {
                    val msg = state.removePrefix("error:").trim()
                    silentStreak++
                    if (msg.contains("internet") || msg.contains("permission") ||
                        msg.contains("available nahi")) {
                        setStatus(msg)
                    } else {
                        // Khamoshi par dobara suno, lekin battery ke liye waqfa barhao
                        setStatus("Sun raha hoon 🎙️")
                        val delay = if (silentStreak > 6) 6000L else 900L
                        main.postDelayed({ startListeningLoop() }, delay)
                    }
                }
            },
            onResult = { text ->
                silentStreak = 0
                if (Voice.isMicOffCommand(text)) {
                    Prefs.setMicEnabled(this, false)
                    updateMicBadge()
                    micBtn?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    setStatus("Mic band hai 🔇 — badge dabao to phir sunoon ga")
                    return@listenOnce
                }
                setStatus("Tum ne kaha: \"$text\"")
                val handler = AgentState.voiceCommandHandler
                if (handler != null) {
                    handler(text)
                } else {
                    val i = Intent(this, MainActivity::class.java)
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    i.putExtra("voice_cmd", text)
                    startActivity(i)
                }
                waitIdleThenListen()
            })
    }

    private fun waitIdleThenListen() {
        main.postDelayed({
            if (!Prefs.micEnabled(this)) return@postDelayed
            if (AgentState.running) waitIdleThenListen()
            else startListeningLoop()
        }, 1200)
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
        main.post { statusView?.text = s }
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

        fun updateStatus(s: String) { instance?.setStatus(s) }
        fun showTapRing(x: Int, y: Int) { instance?.tapRing(x, y) }
        fun isShowing(): Boolean = instance != null
    }
}
