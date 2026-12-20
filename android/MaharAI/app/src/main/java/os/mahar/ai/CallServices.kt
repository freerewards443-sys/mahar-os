package os.mahar.ai

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.InCallService
import android.telecom.TelecomManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

/**
 * Call Mode ke do raste:
 *  A) Default phone app → MaharInCallService call uthata hai, speakerphone
 *     par guftagu (device-dependent, Android call-audio pabandi).
 *  B) Warna MaharCallScreeningService → polite SMS + report.
 */

object CallRoutes {
    fun isDefaultDialer(ctx: Context): Boolean = try {
        val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        tm.defaultDialerPackage == ctx.packageName
    } catch (e: Exception) { false }

    fun isCallScreeningHeld(ctx: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = ctx.getSystemService(Context.ROLE_SERVICE) as RoleManager
            rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        } else false
    } catch (e: Exception) { false }

    fun activeRouteLabel(ctx: Context): String = when {
        isDefaultDialer(ctx) ->
            "Rasta A active hai: Mahar AI default phone app hai — call utha " +
            "kar speaker par baat karega. Note: Android call ki awaaz par " +
            "pabandi lagata hai, is liye sunna/bolna har phone par aik jaisa " +
            "kaam nahi karta. Aik test call kar ke dekho."
        isCallScreeningHeld(ctx) ->
            "Rasta B active hai: call aye to Mahar AI pehchan kar polite SMS " +
            "bhejega aur report banayega. Call par bolne ke liye Mahar AI ko " +
            "default phone app banao (neeche button)."
        else ->
            "Abhi koi rasta active nahi. Ya Mahar AI ko default phone app " +
            "banao (call utha kar baat), ya call-screening ki ijazat do " +
            "(SMS + report). Android ki pabandi ki wajah se baghair ijazat " +
            "koi app call nahi utha sakti."
    }

    fun requestDefaultDialer(ctx: Context) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = ctx.getSystemService(Context.ROLE_SERVICE) as RoleManager
                if (rm.isRoleAvailable(RoleManager.ROLE_DIALER) &&
                    !rm.isRoleHeld(RoleManager.ROLE_DIALER)) {
                    val intent = rm.createRequestRoleIntent(RoleManager.ROLE_DIALER)
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(intent)
                    return
                }
            }
            val intent = Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME,
                    ctx.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        } catch (e: Exception) { openDefaultAppsSettings(ctx) }
    }

    fun requestCallScreening(ctx: Context) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = ctx.getSystemService(Context.ROLE_SERVICE) as RoleManager
                if (rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
                    !rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                    val intent =
                        rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(intent)
                    return
                }
            }
            openDefaultAppsSettings(ctx)
        } catch (e: Exception) { openDefaultAppsSettings(ctx) }
    }

    private fun openDefaultAppsSettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) { }
        }
    }

    fun sendSms(ctx: Context, number: String, text: String): Boolean {
        if (number.isBlank()) return false
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) !=
            PackageManager.PERMISSION_GRANTED) return false
        return try {
            val sms = if (Build.VERSION.SDK_INT >= 31)
                ctx.getSystemService(SmsManager::class.java)
            else @Suppress("DEPRECATION") SmsManager.getDefault()
            val parts = sms.divideMessage(text)
            sms.sendMultipartTextMessage(number, null, parts, null, null)
            true
        } catch (e: Exception) { false }
    }
}

/** Guftagu engine — LLM turn-by-turn, fix sawal nahi. */
object CallConversation {
    @Volatile var active = false
    @Volatile var takeover = false
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun run(ctx: Context, number: String, callerLabel: String,
            speak: (String, () -> Unit) -> Unit,
            listen: ((String?) -> Unit) -> Unit,
            hangUp: () -> Unit) {
        if (active) return
        active = true
        takeover = false
        val owner = CallMode.ownerName(ctx)
        val transcript = mutableListOf<Pair<String, String>>()
        var urgent = false
        var smsFallbackSent = false
        val startedAt = System.currentTimeMillis()
        // v2.8 LIVE transcript: report abhi se save, har turn foran
        // commit — crash/process death par bhi baat cheet mehfooz,
        // call darmiyan report khule to ab tak ki baat dikhe.
        CallMode.beginLiveReport(ctx, startedAt, callerLabel, number,
            "call")
        fun record(who: String, text: String) {
            transcript.add(who to text)
            CallMode.appendLiveTurn(ctx, startedAt, who, text)
        }

        fun finish(route: String) {
            if (!active) return
            active = false
            executor.execute {
                val summary = try {
                    if (transcript.isEmpty()) throw Exception("empty")
                    AiEngine.chat(ctx, CallMode.summaryPrompt(owner),
                        listOf(AiEngine.Turn("user",
                            transcript.joinToString("\n") {
                                (if (it.first == "caller") "Caller: "
                                 else "Assistant: ") + it.second
                            })), fast = true)
                } catch (e: Exception) {
                    CallMode.fallbackSummary(callerLabel, transcript, urgent)
                }
                val report = CallMode.Report(
                    id = startedAt, time = startedAt, caller = callerLabel,
                    number = number, route = route,
                    transcript = CallMode.formatTranscript(transcript),
                    summary = summary, urgent = urgent, seen = false)
                CallMode.saveReport(ctx, report)
                CallMode.notify(ctx, "📞 Call report — $callerLabel",
                    "Aapki call ayi thi, $callerLabel se baat hui. " +
                        summary.replace("\n", " "), urgent, key = "report")
                main.post { hangUp() }
            }
        }

        fun turn(history: List<AiEngine.Turn>, turnsLeft: Int) {
            if (!active || takeover) { finish("call"); return }
            if (turnsLeft <= 0) {
                val closing = "Bohat shukriya, main ye sab $owner ko bata " +
                    "doon ga. Allah Hafiz."
                record("assistant", closing)
                speak(closing) { finish("call") }
                return
            }
            listen { heard ->
                if (!active || takeover) { finish("call"); return@listen }
                if (heard.isNullOrBlank()) {
                    // Khamoshi — aik dafa narmi se poochho, phir band karo
                    if (turnsLeft <= 12) {
                        val prompt = "Jee, main sun raha hoon. Aap apna " +
                            "paigham bata dein, main $owner ko pohncha doon ga."
                        record("assistant", prompt)
                        speak(prompt) { turn(history, turnsLeft - 6) }
                    } else finish("call")
                    return@listen
                }
                record("caller", heard)
                if (CallMode.isUrgent(heard) && !urgent) {
                    urgent = true
                    CallMode.notify(ctx, "🚨 Urgent call — $callerLabel",
                        "Caller ne urgent baat kahi: \"$heard\" — foran dekho!",
                        urgent = true, key = "urgent")
                }
                val newHistory = history + AiEngine.Turn("user", heard)
                executor.execute {
                    val reply = try {
                        AiEngine.chat(ctx,
                            CallMode.conversationPrompt(owner,
                                CallMode.instructions(ctx),
                                CallMode.allowedInfo(ctx), callerLabel),
                            newHistory, fast = true)
                    } catch (e: Exception) {
                        // Dimaag na mile to bhi guftagu na toote
                        if (CallMode.asksSensitive(heard))
                            "Maaf karein, ye maloomat main nahi bata sakta. " +
                            "Aap apna paigham bata dein, main $owner ko " +
                            "pohncha doon ga."
                        else "Jee, samajh gaya. Aur kuch kehna chahenge " +
                            "jo main $owner ko bataoon?"
                    }
                    val done = reply.contains("[CALL_KHATAM]")
                    val clean = CallMode.shortenForCall(
                        reply.replace("[CALL_KHATAM]", "").trim()
                            .ifBlank { "Shukriya, main $owner ko bata doon ga. Allah Hafiz." })
                    record("assistant", clean)
                    main.post {
                        speak(clean) {
                            if (done) finish("call")
                            else turn(newHistory +
                                AiEngine.Turn("assistant", clean),
                                turnsLeft - 1)
                        }
                    }
                }
            }
        }

        val greeting = CallMode.shortenForCall(
            CallMode.fill(CallMode.greeting(ctx), owner))
        record("assistant", greeting)
        // Audio route settle hone do, warna pehla jumla ghayab hota hai
        main.postDelayed({
            speak(greeting) {
                // Route/awaaz fail: caller ko SMS fallback (sirf EK
                // dafa, number ho to) — khamoshi par call na latke
                if (!CallTalk.lastSpeakOk && !smsFallbackSent &&
                    number.isNotBlank()) {
                    smsFallbackSent = true
                    Thread {
                        val sent = CallRoutes.sendSms(ctx, number,
                            CallMode.fill(CallMode.smsReply(ctx), owner))
                        CallTalk.setStatus(ctx, "CALL",
                            if (sent) "📩 Awaaz route fail — caller ko " +
                                "SMS fallback bhej diya."
                            else "⚠️ Awaaz route fail aur SMS bhi nahi " +
                                "gaya — khud call kar lo.")
                        record("assistant",
                            if (sent) "(SMS fallback bheja)"
                            else "(SMS fallback nahi gaya)")
                    }.start()
                }
                turn(emptyList(), 14)
            }
        }, 700)
    }

    fun stop() {
        takeover = true
        Voice.stopSpeaking()
    }
}

/** Rasta A: default phone app — call uthao, speaker par guftagu. */
class MaharInCallService : InCallService() {
    private var currentCall: Call? = null
    private val handler = Handler(Looper.getMainLooper())
    private var answered = false

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        currentCall = call
        pendingCall = call
        answered = false
        val number = call.details?.handle?.schemeSpecificPart ?: ""
        val ctx = applicationContext
        val isIncoming = call.state == Call.STATE_RINGING ||
            (Build.VERSION.SDK_INT >= 29 &&
                call.details?.callDirection ==
                    android.telecom.Call.Details.DIRECTION_INCOMING)
        if (!isIncoming) return
        CallDiag.log(ctx, "SIM",
            "Incoming call InCallService tak pohnchi (default dialer rasta).")
        showIncomingUi(ctx, number)
        call.registerCallback(object : Call.Callback() {
            override fun onStateChanged(c: Call, state: Int) {
                if (state == Call.STATE_DISCONNECTED && !answered &&
                    CallMode.enabled(ctx)) {
                    CallDiag.explainMissed(ctx, "SIM",
                        "Caller ne ring delay " +
                            "(${CallMode.ringDelaySec(ctx)}s) se pehle " +
                            "call kaat di. Ring delay kam kar do taake " +
                            "foran uthaoon.")
                }
            }
        })
        val gate = CallDiag.gateReason(ctx, number)
        if (gate != null) {
            if (CallMode.enabled(ctx))
                CallDiag.explainMissed(ctx, "SIM", gate)
            else CallDiag.log(ctx, "SIM", "Mode OFF tha: $gate")
            return
        }
        val delay = CallMode.ringDelaySec(ctx) * 1000L
        handler.postDelayed({
            if (call.state == Call.STATE_RINGING &&
                CallDiag.gateReason(ctx, number) == null) {
                try {
                    call.answer(android.telecom.VideoProfile.STATE_AUDIO_ONLY)
                    answered = true
                    CallDiag.log(ctx, "SIM", "Call utha li, guftagu shuru.")
                    startConversation(call, number)
                } catch (e: Exception) {
                    CallDiag.explainMissed(ctx, "SIM",
                        "Call uthane par error aya: " +
                            "${e.javaClass.simpleName}. Setup check dekho.")
                }
            }
        }, delay)
    }

    private fun showIncomingUi(ctx: Context, number: String) {
        // Default dialer ki zimmedari: incoming call screen dikhana.
        // v1.9 me ye screen thi hi nahi — call ringing invisible thi.
        try {
            val i = Intent(ctx, IncomingCallActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("caller", CallMode.callerLabel(ctx, number))
            ctx.startActivity(i)
        } catch (e: Exception) {
            CallMode.notify(ctx, "📞 Incoming call",
                "${CallMode.callerLabel(ctx, number)} ki call aa rahi hai" +
                    if (CallMode.enabled(ctx))
                        " — Call Mode ${CallMode.ringDelaySec(ctx)}s me " +
                            "khud uthayega." else ".",
                urgent = true, key = "incoming")
        }
    }

    companion object {
        @Volatile var pendingCall: Call? = null
        fun answerPending() {
            try {
                pendingCall?.answer(
                    android.telecom.VideoProfile.STATE_AUDIO_ONLY)
            } catch (e: Exception) { }
        }
        fun rejectPending() {
            try {
                val c = pendingCall ?: return
                if (c.state == Call.STATE_RINGING) c.reject(false, null)
                else c.disconnect()
            } catch (e: Exception) { }
        }
    }

    private fun startConversation(call: Call, number: String) {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= 26) {
            try { setAudioRoute(android.telecom.CallAudioState.ROUTE_SPEAKER) }
            catch (e: Exception) { }
        }
        // Speaker+volume+focus verify ke saath (v2.4 call-talk fix)
        Thread { CallTalk.prepare(ctx, "SIM") }.start()
        CallTalk.setStatus(ctx, "SIM",
            "📞 Call utha li — speaker tayyar kar raha hoon…")

        CallMode.notify(ctx, "📞 Call Mode baat kar raha hai",
            "${CallMode.callerLabel(ctx, number)} ki call Mahar AI ne uthai hai. " +
            "Khud baat karni ho to app kholo aur Call Mode band karo.", key = "active")

        CallConversation.run(ctx, number, CallMode.callerLabel(ctx, number),
            speak = { text, done ->
                CallTalk.speakOnCall(ctx, "SIM", text,
                    isGreeting = text.contains("assistant")) { done() }
            },
            listen = CallTalk.listenFn(ctx, "SIM"),
            hangUp = {
                try { call.disconnect() } catch (e: Exception) { }
                CallTalk.release(ctx)
            })
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        if (call == currentCall) {
            currentCall = null
            if (pendingCall == call) pendingCall = null
            CallConversation.stop()
        }
    }
}

/** Rasta B: screening — polite SMS + report. */
class MaharCallScreeningService : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        val number = callDetails.handle?.schemeSpecificPart ?: ""
        val ctx = applicationContext
        val incoming = Build.VERSION.SDK_INT < 29 ||
            callDetails.callDirection == Call.Details.DIRECTION_INCOMING
        if (incoming) CallDiag.log(ctx, "SIM",
            "Call screening tak pohnchi (dialer=" +
                "${CallRoutes.isDefaultDialer(ctx)}, mode=" +
                "${CallMode.enabled(ctx)}).")
        if (!incoming || !CallMode.shouldHandleNow(ctx, number) ||
            CallRoutes.isDefaultDialer(ctx)) {
            respondToCall(callDetails,
                CallResponse.Builder().setDisallowCall(false).build())
            return
        }
        // Call roko, SMS bhejo, report banao
        val owner = CallMode.ownerName(ctx)
        val label = CallMode.callerLabel(ctx, number)
        val sms = CallMode.fill(CallMode.smsReply(ctx), owner)
        val sent = CallRoutes.sendSms(ctx, number, sms)
        val now = System.currentTimeMillis()
        CallMode.saveReport(ctx, CallMode.Report(
            id = now, time = now, caller = label, number = number,
            route = "sms",
            transcript = if (sent) "Assistant (SMS): $sms"
                else "SMS nahi gaya (permission/number masla).",
            summary = "Caller: $label\nPaigham: call attend nahi hui, " +
                (if (sent) "polite SMS bhej diya gaya hai, jawab aye to " +
                    "paigham mil jayega."
                 else "SMS bhi nahi gaya — number par khud rabta karo.") +
                "\nUrgent: pata nahi chala",
            urgent = false, seen = false))
        CallMode.notify(ctx, "📞 Call report — $label",
            "Aapki call ayi thi, $label ki. " +
                if (sent) "Mahar AI ne polite SMS bhej diya hai."
                else "SMS nahi gaya, khud rabta karo.", key = "report")
        CallDiag.explainMissed(ctx, "SIM",
            "Call-screening rasta active hai — ye call UTHATA nahi, " +
                "reject kar ke SMS bhejta hai. Call uthwani hai to " +
                "Mahar AI ko default phone app banao (Setup check).")
        respondToCall(callDetails, CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build())
    }
}

/** Quick Settings tile — Call Mode on/off. */
class CallModeTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val turningOn = !CallMode.enabled(applicationContext)
        CallMode.setEnabled(applicationContext, turningOn)
        refresh()
        if (turningOn) {
            val i = Intent(applicationContext, CallModeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    val pi = android.app.PendingIntent.getActivity(
                        applicationContext, 7, i,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                            android.app.PendingIntent.FLAG_IMMUTABLE)
                    startActivityAndCollapse(pi)
                } else {
                    @Suppress("DEPRECATION") startActivityAndCollapse(i)
                }
            } catch (e: Exception) { }
        }
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val on = CallMode.enabled(applicationContext)
        tile.label = "Call Mode"
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = if (on) "ON — call assistant" else "OFF"
        }
        tile.updateTile()
    }
}

/** Default dialer role ke liye saada phone screen. */
class DialActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val p = Ui.palette(this)
        Ui.applyWindow(this, p)
        val root = Ui.col(this)
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 24),
            Ui.dp(this, 20), Ui.dp(this, 24))
        root.setBackgroundColor(p.bg)
        root.addView(Ui.text(this, "📞 Mahar Phone", 24f, p.text, bold = true))
        root.addView(Ui.space(this, 8))
        root.addView(Ui.text(this,
            "Number likho aur call karo. Call Mode ON ho to aane wali " +
            "calls Mahar AI attend karega.", 14f, p.muted))
        root.addView(Ui.space(this, 16))
        val input = android.widget.EditText(this)
        input.hint = "Phone number"
        input.inputType = android.text.InputType.TYPE_CLASS_PHONE
        input.setTextColor(p.text); input.setHintTextColor(p.muted)
        input.background = Ui.rounded(p.surface, 16f, this, p.border, 1)
        input.setPadding(Ui.dp(this, 16), Ui.dp(this, 14),
            Ui.dp(this, 16), Ui.dp(this, 14))
        val dialNumber = intent?.data?.schemeSpecificPart
        if (!dialNumber.isNullOrBlank()) input.setText(dialNumber)
        root.addView(input, Ui.lp())
        root.addView(Ui.space(this, 14))
        val callBtn = Ui.primaryButton(this, p, "📞 Call karo")
        callBtn.setOnClickListener {
            val num = input.text.toString().trim()
            if (num.isBlank()) return@setOnClickListener
            try {
                startActivity(Intent(Intent.ACTION_CALL,
                    Uri.parse("tel:$num")))
            } catch (e: Exception) {
                startActivity(Intent(Intent.ACTION_DIAL,
                    Uri.parse("tel:$num")))
            }
        }
        root.addView(callBtn, Ui.lp())
        root.addView(Ui.space(this, 12))
        val reports = Ui.ghostButton(this, p, "📞 Call reports")
        reports.setOnClickListener {
            startActivity(Intent(this, CallReportsActivity::class.java))
        }
        root.addView(reports, Ui.lp())
        setContentView(root)
    }
}
