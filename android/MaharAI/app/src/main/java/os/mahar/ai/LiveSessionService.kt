package os.mahar.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat

/**
 * 🔴 LIVE SESSION service (v2.7) — Joyride techniques, apna code.
 * Foreground service (microphone|specialUse): mic se sunta hai, hukum
 * maujooda raste (AgentState.voiceCommandHandler -> MainActivity) ko
 * deta hai, jawab/kaam ke baad dobara sunta hai. Screen context
 * maujooda Accessibility/vision (screen_look) raste se hi jata hai —
 * screen data sirf user ke apne provider ko.
 *
 * Band karna hamesha aik tap: pill tap, notification tap/Stop, QS
 * tile, widget, ya bol kar "live band karo". Auto band: waqt poora,
 * screen off/lock. Sensitive screen par pause.
 */
class LiveSessionService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private var state: LiveState = LiveState.IDLE
    private var startAtMs = 0L
    private var durationMin = LiveSession.DEFAULT_DURATION_MIN
    private var commands = 0
    private var partial = ""
    private var cancelListen: (() -> Unit)? = null
    @Volatile private var listening = false
    private var silentStreak = 0
    private var listenStamp = 0L
    private var listenPkg = ""
    private val guard = LiveSession.GenerationGuard()
    private var workStartedAt = 0L
    private var tickCount = 0
    private var ended = false
    /** Pill action/result/fail line — user ko har step dikhe. */
    @Volatile private var actionLine = ""
    /** Guide chahiye: "mic" / "accessibility" — pill tap guide kholta hai. */
    @Volatile private var guideNeeded: String? = null
    /** Risky action confirmation ke intezaar me. */
    @Volatile private var pendingConfirm: LiveAction.Action? = null
    @Volatile private var pendingCommand = ""

    private var wm: WindowManager? = null
    private var pill: TextView? = null

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF)
                endSession(LiveEndReason.SCREEN_OFF, speak = false)
        }
    }
    private var receiverOn = false

    private val tick = object : Runnable {
        override fun run() {
            if (ended || !LiveSession.isActive(state)) return
            onTick()
            main.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int,
                                startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                val reason = try {
                    LiveEndReason.valueOf(
                        intent.getStringExtra(EXTRA_REASON) ?: "")
                } catch (e: Exception) { LiveEndReason.USER_TAP }
                if (LiveSession.isActive(state)) endSession(reason)
                else stopSelf()
            }
            else -> begin() // ACTION_START / null
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        // Timeout/double-tap race guard: chal raha session dobara nahi
        if (LiveSession.isActive(state)) { publish(); return }
        if (!FeatureToggles.isOn(this, "live_session")) {
            toast("🔴 Live Session feature OFF hai — Settings > Features " +
                "se ON karo.")
            stopSelf(); return
        }
        guideNeeded = when {
            !Perms.micOn(this) -> "mic"
            !MaharAccessibilityService.isOn() -> "accessibility"
            else -> null
        }
        ended = false
        commands = 0
        partial = ""
        silentStreak = 0
        durationMin = LiveSessionPrefs.durationMin(this)
        startAtMs = System.currentTimeMillis()
        state = LiveSession.transition(LiveState.IDLE,
            LiveSession.Event.START)
        val svc = MaharAccessibilityService.instance
        guard.reset(LiveSession.screenSignature(
            svc?.currentPackage() ?: "", svc?.screenText() ?: ""))
        startAsForeground()
        try { Voice.initTts(this) } catch (e: Exception) { }
        try {
            registerReceiver(screenOffReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF))
            receiverOn = true
        } catch (e: Exception) { }
        showPill()
        when (guideNeeded) {
            "mic" -> {
                actionLine = "🎙️ Mic permission nahi hai — pill tap " +
                    "karo, guide khulegi"
                publish(); updatePill()
                toast("🎙️ Microphone permission chahiye — laal pill " +
                    "tap karo, guide khulegi.")
            }
            "accessibility" -> {
                actionLine = "⚠️ App Control OFF hai — screen action " +
                    "ke liye pill tap karo, guide khulegi"
                publish(); updatePill()
                Voice.speak(this, "Live Session shuru, lekin App " +
                    "Control band hai. Screen par action ke liye " +
                    "laal pill tap kar ke guide se ON karo.",
                    force = true)
            }
            else -> {
                publish()
                Voice.speak(this, "Live Session shuru — $durationMin " +
                    "minute. Screen dekh kar action karoon ga. Bolo.")
            }
        }
        refreshTileAndWidget()
        main.removeCallbacks(tick)
        main.postDelayed(tick, 1000)
        // Salaam khatam ho to sunna shuru (apni awaaz echo na ho)
        main.postDelayed({ maybeListen() }, 2500)
    }

    // ---------- Har second: countdown, auto-stop, sensitive, guard ----------
    private fun onTick() {
        tickCount++
        val now = System.currentTimeMillis()
        if (LiveSession.shouldAutoStop(startAtMs, durationMin, now,
                LiveSessionPrefs.autoStop(this))) {
            endSession(LiveEndReason.AUTO_TIMEOUT)
            return
        }
        // Screen halat: package + sensitive flag. Pause me bhi sirf
        // yahi boolean check — text kahin save/bheja nahi jata.
        val svc = MaharAccessibilityService.instance
        val pkg = svc?.currentPackage() ?: ""
        val text = if (svc != null && pkg != packageName)
            svc.screenText() else ""
        guard.observe(LiveSession.screenSignature(pkg, text))
        // Guide wala masla hal ho gaya? Pill normal, sunna shuru
        if (guideNeeded == "mic" && Perms.micOn(this)) {
            guideNeeded = if (MaharAccessibilityService.isOn()) null
                else "accessibility"
            actionLine = "🎙️ Mic mil gaya — bolo, sun raha hoon"
            updatePill(); publish()
            Voice.speak(this, "Mic permission mil gayi. Bolo, " +
                "sun raha hoon.", force = true)
            main.postDelayed({ maybeListen() }, 1500)
        } else if (guideNeeded == "accessibility" &&
            MaharAccessibilityService.isOn()) {
            guideNeeded = null
            actionLine = "✅ App Control ON — screen action tayyar"
            updatePill(); publish()
            Voice.speak(this, "App Control ON ho gaya. Ab screen " +
                "dekh kar action karoon ga. Bolo.", force = true)
        }
        val sensitive = LiveSession.shouldPause(text,
            LiveSessionPrefs.sensitivePause(this), pkg, packageName)
        when {
            sensitive && state != LiveState.PAUSED_SENSITIVE -> {
                state = LiveSession.transition(state,
                    LiveSession.Event.SENSITIVE_ON)
                cancelListen?.invoke(); cancelListen = null
                listening = false
                partial = ""
                toast("🔒 Sensitive screen — Live Session ruka hua hai.")
            }
            !sensitive && state == LiveState.PAUSED_SENSITIVE -> {
                state = LiveSession.transition(state,
                    LiveSession.Event.SENSITIVE_OFF)
                toast("🔴 Live Session dobara chal raha hai.")
                main.postDelayed({ maybeListen() }, 600)
            }
            state == LiveState.WORKING && !AgentState.running &&
                actionLine.isBlank() &&
                now - workStartedAt > 2000 -> {
                state = LiveSession.transition(state,
                    LiveSession.Event.WORK_DONE)
                main.postDelayed({ maybeListen() }, 800)
            }
            state == LiveState.WORKING &&
                now - workStartedAt > 180_000 -> {
                // Kaam atak jaye to session na atke — dobara suno
                state = LiveSession.transition(state,
                    LiveSession.Event.WORK_DONE)
                main.postDelayed({ maybeListen() }, 800)
            }
            state == LiveState.LISTENING && !listening &&
                !AgentState.running && !Voice.isSpeaking() ->
                maybeListen()
        }
        updateNotification()
        updatePill()
        publish()
        if (tickCount % 3 == 0) refreshWidgetQuiet()
    }

    // ---------- Voice loop ----------
    private fun maybeListen() {
        if (ended || state != LiveState.LISTENING || listening) return
        if (guideNeeded == "mic") return // permission aye tab sunega
        if (AgentState.running || Voice.isSpeaking()) {
            main.postDelayed({ maybeListen() }, 1200)
            return
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { maybeListen() }; return
        }
        listening = true
        partial = ""
        val svc = MaharAccessibilityService.instance
        listenPkg = svc?.currentPackage() ?: ""
        listenStamp = guard.stamp()
        var resultHandled = false
        cancelListen = Voice.listenOnce(this,
            onState = { st ->
                if (st == "listening" || st == "done") return@listenOnce
                listening = false
                if (ended || state != LiveState.LISTENING) return@listenOnce
                if (st == "cancelled") return@listenOnce
                if (st.startsWith("error:")) {
                    // Suna hua partial ho to hukum mukammal samjho
                    val heard = partial.trim()
                    if (heard.length >= 3 && !resultHandled) {
                        resultHandled = true
                        handleCommand(heard)
                        return@listenOnce
                    }
                    val parts = st.removePrefix("error:")
                        .split(":", limit = 2)
                    val kind = try {
                        Voice.ErrorKind.valueOf(parts[0])
                    } catch (e: Exception) { Voice.ErrorKind.RETRY_FAST }
                    silentStreak++
                    val delay = Voice.retryDelayMs(kind, silentStreak)
                    if (delay < 0) {
                        // Fatal (permission/internet): pill par wajah,
                        // session zinda, thodi dair baad phir koshish
                        partial = parts.getOrNull(1) ?: "Voice masla"
                        updatePill(); publish()
                        main.postDelayed({ maybeListen() }, 8000)
                    } else {
                        main.postDelayed({ maybeListen() }, delay)
                    }
                }
            },
            onResult = { text ->
                listening = false
                if (resultHandled) return@listenOnce
                resultHandled = true
                silentStreak = 0
                if (ended || state != LiveState.LISTENING) return@listenOnce
                // Apni awaaz ka echo ignore
                if (Voice.isSpeaking() &&
                    Voice.isEcho(text, Voice.currentSpokenText()) &&
                    !LiveSession.isStopCommand(text)) {
                    main.postDelayed({ maybeListen() }, 600)
                    return@listenOnce
                }
                if (Voice.isSpeaking()) Voice.stopSpeaking() // barge-in
                handleCommand(text)
            },
            onPartial = { p ->
                if (state == LiveState.LISTENING) {
                    partial = p
                    updatePill(); publish()
                }
            })
    }

    private fun handleCommand(raw: String) {
        val text = raw.trim()
        partial = ""
        if (text.isEmpty()) {
            main.postDelayed({ maybeListen() }, 500); return
        }
        if (LiveSession.isStopCommand(text)) {
            endSession(LiveEndReason.USER_VOICE)
            return
        }
        // Generation guard: sunte hue app/screen badal gayi to purana
        // hukum cancel — ghalat screen par kaam nahi hoga.
        val svc = MaharAccessibilityService.instance
        val nowPkg = svc?.currentPackage() ?: ""
        val nowText = if (svc != null && nowPkg != packageName)
            svc.screenText() else ""
        guard.observe(LiveSession.screenSignature(nowPkg, nowText))
        if (!guard.accept(listenStamp) && nowPkg != listenPkg) {
            toast("Screen badal gayi — purana hukum cancel, dobara bolo.")
            publish()
            main.postDelayed({ maybeListen() }, 600)
            return
        }
        if (LiveSession.shouldPause(nowText,
                LiveSessionPrefs.sensitivePause(this), nowPkg,
                packageName)) {
            state = LiveSession.transition(state,
                LiveSession.Event.SENSITIVE_ON)
            toast("🔒 Sensitive screen — Live Session ruka hua hai.")
            updatePill(); publish()
            return
        }
        commands++
        state = LiveSession.transition(state,
            LiveSession.Event.COMMAND_SENT)
        workStartedAt = System.currentTimeMillis()
        actionLine = "🎙️ Suna: ${text.take(50)}"
        updatePill(); publish()
        // v2.8 LIVE ACTION: hukum chat ko nahi jata — yahin screen
        // parh kar asal tap/type/scroll/edit hota hai, verify ke saath.
        Thread { runLiveAction(text) }.start()
    }

    private fun setActionLine(line: String) {
        actionLine = line
        main.post { updatePill(); publish() }
        AgentState.updateStatus(line)
    }

    private fun finishWork(message: String, ok: Boolean) {
        setActionLine((if (ok) "✅ " else "❌ ") + message.take(90))
        main.post {
            if (ended) return@post
            state = LiveSession.transition(state,
                LiveSession.Event.WORK_DONE)
            updatePill(); publish()
            Voice.speak(this, message, force = true)
            main.postDelayed({ maybeListen() }, 1200)
        }
    }

    /**
     * Hukum -> screen numbered read -> direct action ya model loop
     * (max 8 steps) -> har step execute+verify -> pill+voice result.
     * Background thread.
     */
    private fun runLiveAction(command: String) {
        try {
            // Risky confirmation ka jawab?
            pendingConfirm?.let { pending ->
                val yes = Voice.parseYesNo(command)
                pendingConfirm = null
                if (yes == true) {
                    val out = LiveAction.execute(this, pending) {
                        setActionLine(it)
                    }
                    finishWork(out.message, out.ok)
                } else {
                    finishWork("Theek hai, wo kaam nahi kiya.", true)
                }
                return
            }

            val svc = MaharAccessibilityService.instance
            if (svc == null) {
                guideNeeded = "accessibility"
                if (!LiveAction.looksLikeAction(command)) {
                    // Sawal hai, action nahi — chat handler ko do
                    val handler = AgentState.voiceCommandHandler
                    if (handler != null) {
                        handler(command)
                        main.post {
                            state = LiveSession.transition(state,
                                LiveSession.Event.WORK_DONE)
                            main.postDelayed({ maybeListen() }, 1500)
                        }
                        return
                    }
                }
                finishWork("App Control (Accessibility) OFF hai, " +
                    "screen par action nahi kar sakta. Pill tap karo, " +
                    "guide khulegi — wahan se ON karo.", false)
                return
            }

            // 1) Screen numbered [1][2] parho
            setActionLine("👀 Screen parh raha hoon…")
            val elements = svc.elements()
            val pkg = svc.currentPackage()

            // 2) Saada/compound hukum foran local, LLM wait nahi
            val direct = LiveAction.parseCompound(command, elements)
                .ifEmpty {
                    listOfNotNull(
                        LiveAction.parseDirect(command, elements))
                }
            if (direct.isNotEmpty()) {
                var last: LiveAction.Outcome? = null
                for (action in direct) {
                    if (ended) return
                    if (sensitiveNow()) {
                        pauseSensitive(); return
                    }
                    if (LiveAction.needsConfirmation(action, command)) {
                        pendingConfirm = action
                        pendingCommand = command
                        val ask = LiveAction.confirmationText(action)
                        setActionLine(ask.take(90))
                        main.post {
                            state = LiveSession.transition(state,
                                LiveSession.Event.WORK_DONE)
                            Voice.speak(this, ask, force = true)
                            main.postDelayed({ maybeListen() }, 1200)
                        }
                        return
                    }
                    last = LiveAction.execute(this, action) {
                        setActionLine(it)
                    }
                    if (!last.ok) break
                }
                val out = last ?: LiveAction.Outcome(false, "Kuch nahi hua.")
                finishWork(out.message, out.ok)
                return
            }

            // 3) Mushkil hukum: model ko screen+numbered list, aik
            // tool per step, execute+verify, max 8 steps
            if (!Prefs.hasAnyKey(this) || !Offline.isOnline(this)) {
                finishWork("Ye hukum screen action mangta hai lekin " +
                    (if (!Offline.isOnline(this)) "internet band hai"
                     else "API key nahi lagi") +
                    ". Saada hukum bolo: maslan 'Send dabao' ya " +
                    "'ye likho: salaam'.", false)
                return
            }
            val history = mutableListOf<AiEngine.Turn>()
            var screenNote = screenNote(svc)
            history.add(AiEngine.Turn("user",
                "User ka hukum: \"$command\"\nCurrent app: $pkg\n" +
                    screenNote))
            var steps = 0
            while (steps < 8 && !ended) {
                if (sensitiveNow()) { pauseSensitive(); return }
                setActionLine("🧠 Screen dekh kar soch raha hoon…")
                val reply = try {
                    AiEngine.chat(this, LiveAction.modelPrompt(),
                        history, fast = true)
                } catch (e: Exception) {
                    finishWork("Dimaag se jawab nahi aya " +
                        "(${e.javaClass.simpleName}). Dobara bolo, " +
                        "ya saada hukum do: 'Send dabao'.", false)
                    return
                }
                val action = LiveAction.parseModel(reply)
                if (action == null) {
                    // Model ne JSON nahi diya: jawab hi suna do,
                    // lekin saaf ke action nahi hua
                    val clean = reply.replace(Regex("[*#`]"), "")
                        .trim().take(220)
                    finishWork(if (LiveAction.looksLikeAction(command))
                        "Action nahi ho saka — model ne step nahi " +
                            "diya. $clean"
                        else clean.ifBlank { "Samajh nahi aya, " +
                            "dobara bolo." },
                        !LiveAction.looksLikeAction(command))
                    return
                }
                when (action) {
                    is LiveAction.Action.Done -> {
                        finishWork(action.message, true); return
                    }
                    is LiveAction.Action.Fail -> {
                        finishWork(action.message, false); return
                    }
                    else -> {
                        if (LiveAction.needsConfirmation(action,
                                command)) {
                            pendingConfirm = action
                            pendingCommand = command
                            val ask = LiveAction
                                .confirmationText(action)
                            setActionLine(ask.take(90))
                            main.post {
                                state = LiveSession.transition(state,
                                    LiveSession.Event.WORK_DONE)
                                Voice.speak(this, ask, force = true)
                                main.postDelayed({ maybeListen() },
                                    1200)
                            }
                            return
                        }
                        val out = LiveAction.execute(this, action) {
                            setActionLine(it)
                        }
                        steps++
                        history.add(AiEngine.Turn("assistant", reply))
                        screenNote = screenNote(svc)
                        history.add(AiEngine.Turn("user",
                            "TOOL RESULT: ${out.message}\n" +
                                "Screen badli: ${out.changed}\n" +
                                screenNote +
                                "\nAgla aik JSON step do, ya done/fail."))
                        if (!out.ok && steps >= 3) {
                            finishWork(out.message, false); return
                        }
                    }
                }
            }
            finishWork("Kaafi steps ho gaye lekin kaam mukammal " +
                "verify nahi hua. Screen dekho, agla hukum do.", false)
        } catch (e: Exception) {
            finishWork("Live action me masla aya " +
                "(${e.javaClass.simpleName}). Dobara bolo.", false)
        }
    }

    private fun screenNote(svc: MaharAccessibilityService): String {
        val text = svc.screenText().take(1800)
        return "Screen text:\n$text\n" +
            PhoneHarness.formatElements(svc.elements()) +
            PhoneHarness.TAINTED_NOTE
    }

    private fun sensitiveNow(): Boolean {
        val svc = MaharAccessibilityService.instance ?: return false
        val pkg = svc.currentPackage()
        val text = if (pkg != packageName) svc.screenText() else ""
        return LiveSession.shouldPause(text,
            LiveSessionPrefs.sensitivePause(this), pkg, packageName)
    }

    private fun pauseSensitive() {
        main.post {
            state = LiveSession.transition(state,
                LiveSession.Event.SENSITIVE_ON)
            setActionLine("🔒 Ruka hua — sensitive screen")
            toast("🔒 Sensitive screen — Live Session ruka hua hai.")
            updatePill(); publish()
        }
    }

    // ---------- End ----------
    private fun endSession(reason: LiveEndReason, speak: Boolean = true) {
        if (ended) return
        ended = true
        val elapsed = LiveSession.elapsedMs(startAtMs,
            System.currentTimeMillis())
        state = LiveSession.transition(state, LiveSession.Event.END)
        cancelListen?.invoke(); cancelListen = null
        listening = false
        main.removeCallbacks(tick)
        if (receiverOn) {
            try { unregisterReceiver(screenOffReceiver) }
            catch (e: Exception) { }
            receiverOn = false
        }
        val sum = LiveSession.summary(commands, elapsed, reason)
        LiveSessionPrefs.setLastSummary(this, sum)
        publishEnded(reason, elapsed, sum)
        removePill()
        refreshTileAndWidget()
        toast(sum)
        try {
            Notify.show(this, 7401, "🔴 Live Session khatam", sum)
        } catch (e: Exception) { }
        if (speak) try {
            Voice.speak(this, sum, force = true)
        } catch (e: Exception) { }
        try { stopForeground(STOP_FOREGROUND_REMOVE) }
        catch (e: Exception) { }
        stopSelf()
    }

    private fun publishEnded(reason: LiveEndReason, elapsed: Long,
                             sum: String = LiveSession.summary(
                                 commands, elapsed, reason)) {
        LiveSessionStatus.publish(LiveSessionStatus.Snapshot(
            state = LiveState.ENDED, remainingMs = 0, partial = "",
            commands = commands, endSummary = sum))
    }

    private fun publish() {
        LiveSessionStatus.publish(LiveSessionStatus.Snapshot(
            state = state,
            remainingMs = LiveSession.remainingMs(startAtMs, durationMin,
                System.currentTimeMillis()),
            partial = partial, commands = commands, endSummary = "",
            actionLine = actionLine))
    }

    override fun onDestroy() {
        main.removeCallbacks(tick)
        cancelListen?.invoke(); cancelListen = null
        if (receiverOn) {
            try { unregisterReceiver(screenOffReceiver) }
            catch (e: Exception) { }
            receiverOn = false
        }
        removePill()
        if (LiveSession.isActive(state)) {
            // System ne service band ki — status jhoota LIVE na dikhaye
            state = LiveState.ENDED
            publishEnded(LiveEndReason.ERROR,
                LiveSession.elapsedMs(startAtMs,
                    System.currentTimeMillis()))
            refreshTileAndWidget()
        }
        super.onDestroy()
    }

    // ---------- Foreground notification: tap = band ----------
    private fun stopPendingIntent(): PendingIntent =
        PendingIntent.getService(this, 7402,
            Intent(this, LiveSessionService::class.java)
                .setAction(ACTION_STOP)
                .putExtra(EXTRA_REASON, LiveEndReason.USER_TAP.name),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE)

    private fun buildNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE)
            as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(
                CHANNEL, "Mahar AI Live Session",
                NotificationManager.IMPORTANCE_LOW))
        }
        val remaining = LiveSession.formatClock(
            LiveSession.remainingMs(startAtMs, durationMin,
                System.currentTimeMillis()))
        val text = when (state) {
            LiveState.PAUSED_SENSITIVE ->
                "🔒 Ruka hua — sensitive screen · $remaining bacha"
            LiveState.WORKING -> "Kaam chal raha hai · $remaining bacha"
            else -> "Sun raha hoon, bolo · $remaining bacha"
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_mascot)
            .setContentTitle("🔴 Live Session chal raha hai — tap = band karo")
            .setContentText(text)
            .setContentIntent(stopPendingIntent())
            .addAction(0, "⏹ Band karo", stopPendingIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun startAsForeground() {
        try {
            val notif = buildNotification()
            when {
                Build.VERSION.SDK_INT >= 34 && Perms.micOn(this) ->
                    startForeground(NOTIF_ID, notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                Build.VERSION.SDK_INT >= 34 ->
                    startForeground(NOTIF_ID, notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                Build.VERSION.SDK_INT >= 30 && Perms.micOn(this) ->
                    startForeground(NOTIF_ID, notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                else -> startForeground(NOTIF_ID, notif)
            }
        } catch (e: Exception) {
            // FGS na chale to bhi session chalao — pill/notification
            // indicator phir bhi update hoga
            try {
                val nm = getSystemService(NOTIFICATION_SERVICE)
                    as NotificationManager
                nm.notify(NOTIF_ID, buildNotification())
            } catch (e2: Exception) { }
        }
    }

    private fun updateNotification() {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE)
                as NotificationManager
            nm.notify(NOTIF_ID, buildNotification())
        } catch (e: Exception) { }
    }

    // ---------- Overlay pill: hamesha dikhe, aik tap band ----------
    private fun showPill() {
        if (pill != null) return
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this))
            return // overlay ijazat nahi — notification hi indicator hai
        try {
            wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val tv = TextView(this)
            tv.textSize = 15f
            tv.setTextColor(0xFFFFFFFF.toInt())
            tv.gravity = Gravity.CENTER
            tv.setPadding(Ui.dp(this, 18), Ui.dp(this, 10),
                Ui.dp(this, 18), Ui.dp(this, 10))
            tv.background = Ui.rounded(0xE6B91C1C.toInt(), 24f, this)
            tv.elevation = Ui.dp(this, 10).toFloat()
            tv.setOnClickListener {
                when (guideNeeded) {
                    "mic" -> openMicGuide()
                    "accessibility" -> openAccessibilityGuide()
                    else -> endSession(LiveEndReason.USER_TAP)
                }
            }
            val type = if (Build.VERSION.SDK_INT >= 26)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT)
            params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            params.y = Ui.dp(this, 48)
            wm?.addView(tv, params)
            pill = tv
            updatePill()
        } catch (e: Exception) { pill = null }
    }

    private fun updatePill() {
        val tv = pill ?: return
        try {
            tv.text = LiveSession.pillText(state,
                LiveSession.remainingMs(startAtMs, durationMin,
                    System.currentTimeMillis()), partial, actionLine)
            tv.background = Ui.rounded(
                if (state == LiveState.PAUSED_SENSITIVE)
                    0xE6374151.toInt() else 0xE6B91C1C.toInt(), 24f, this)
        } catch (e: Exception) { }
    }

    private fun removePill() {
        try { pill?.let { wm?.removeView(it) } } catch (e: Exception) { }
        pill = null
    }

    // ---------- Tile/widget refresh: fail ho to session na ruke ----------
    private fun refreshWidgetQuiet() {
        try { MaharWidget.updateAll(this) } catch (e: Exception) { }
    }

    private fun refreshTileAndWidget() {
        refreshWidgetQuiet()
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                TileService.requestListeningState(this,
                    ComponentName(this, LiveSessionTileService::class.java))
            }
        } catch (e: Exception) { }
    }

    private fun openMicGuide() {
        toast("🎙️ Microphone permission do — Mahar AI khul raha hai.")
        try {
            startActivity(Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("mic_guide", true))
        } catch (e: Exception) { }
    }

    private fun openAccessibilityGuide() {
        toast("⚙️ Settings khul rahi hai — Mahar AI App Control ON karo.")
        try {
            startActivity(Intent(
                android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            try {
                startActivity(Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) { }
        }
    }

    private fun toast(msg: String) {
        try {
            main.post {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) { }
    }

    companion object {
        const val ACTION_START = "os.mahar.ai.LIVE_START"
        const val ACTION_STOP = "os.mahar.ai.LIVE_STOP"
        const val EXTRA_REASON = "reason"
        private const val CHANNEL = "mahar_live_session"
        private const val NOTIF_ID = 7400

        /** Session shuru (idempotent — chal raha ho to dobara nahi). */
        fun start(ctx: Context) {
            val i = Intent(ctx, LiveSessionService::class.java)
                .setAction(ACTION_START)
            try {
                if (Build.VERSION.SDK_INT >= 26)
                    ctx.startForegroundService(i)
                else ctx.startService(i)
            } catch (e: Exception) {
                try { ctx.startService(i) } catch (e2: Exception) { }
            }
        }

        fun stop(ctx: Context,
                 reason: LiveEndReason = LiveEndReason.USER_TAP) {
            if (!LiveSessionStatus.isActive()) return
            try {
                ctx.startService(Intent(ctx, LiveSessionService::class.java)
                    .setAction(ACTION_STOP)
                    .putExtra(EXTRA_REASON, reason.name))
            } catch (e: Exception) { }
        }
    }
}

/**
 * Quick Settings tile — Live Session start/stop.
 * Inactive: "Live Session / Shuru karo" (app khol kar start, mic
 * permission ke liye). Active: subtitle me bacha waqt, click = band.
 * Locked phone: unlockAndRun guard. Double-tap race: debounce.
 */
class LiveSessionTileService : TileService() {
    private var lastClickAt = 0L

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val now = System.currentTimeMillis()
        if (now - lastClickAt < 800) return // timeout/double-tap race guard
        lastClickAt = now
        if (LiveSessionStatus.isActive()) {
            LiveSessionService.stop(applicationContext)
            // Halat badalte hi service tile refresh mangti hai; foran
            // bhi dikha do taake tile purana ACTIVE na rahe
            qsTile?.let {
                it.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= 29) it.subtitle = "Shuru karo"
                it.updateTile()
            }
            return
        }
        val open = Runnable {
            val i = Intent(applicationContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("live_start", true)
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    val pi = PendingIntent.getActivity(
                        applicationContext, 7403, i,
                        PendingIntent.FLAG_UPDATE_CURRENT or
                            PendingIntent.FLAG_IMMUTABLE)
                    startActivityAndCollapse(pi)
                } else {
                    @Suppress("DEPRECATION") startActivityAndCollapse(i)
                }
            } catch (e: Exception) { }
        }
        if (Build.VERSION.SDK_INT >= 26 && isLocked) {
            try { unlockAndRun(open) } catch (e: Exception) { }
        } else open.run()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val snap = LiveSessionStatus.snapshot()
        val active = LiveSession.isActive(snap.state)
        tile.label = "Live Session"
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when {
                snap.state == LiveState.PAUSED_SENSITIVE ->
                    "🔒 Ruka hua · " +
                        LiveSession.formatClock(snap.remainingMs)
                active -> "🔴 " + LiveSession.formatClock(snap.remainingMs) +
                    " bacha — tap band"
                else -> "Shuru karo"
            }
        }
        tile.updateTile()
    }
}
