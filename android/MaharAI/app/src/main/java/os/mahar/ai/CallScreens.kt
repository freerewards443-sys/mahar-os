package os.mahar.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/** 📞 Call Mode settings — hidayat/context, fix sawal nahi. */
class CallSettingsActivity : Activity() {
    private lateinit var p: Ui.Palette
    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        Ui.applyWindow(this, p)
        build()
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun field(label: String, value: String, hint: String,
                      multi: Boolean = false): EditText {
        root.addView(Ui.text(this, label, 15f, p.text, bold = true))
        root.addView(Ui.space(this, 6))
        val e = EditText(this)
        e.setText(value)
        e.hint = hint
        e.setTextColor(p.text); e.setHintTextColor(p.muted)
        e.textSize = 15f
        e.background = Ui.rounded(p.surface, 16f, this, p.border, 1)
        e.setPadding(Ui.dp(this, 14), Ui.dp(this, 12),
            Ui.dp(this, 14), Ui.dp(this, 12))
        if (multi) {
            e.minLines = 3
            e.inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        root.addView(e, Ui.lp())
        root.addView(Ui.space(this, 14))
        return e
    }

    private fun build() {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(p.bg)
        root = Ui.col(this)
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 20),
            Ui.dp(this, 20), Ui.dp(this, 32))
        scroll.addView(root)

        val head = Ui.row(this)
        val back = Ui.text(this, "←", 24f, p.text, bold = true)
        back.setPadding(Ui.dp(this, 8), Ui.dp(this, 4),
            Ui.dp(this, 12), Ui.dp(this, 4))
        back.setOnClickListener { finish() }
        head.addView(back)
        head.addView(Ui.text(this, "📞 Call Mode", 24f, p.text, bold = true))
        root.addView(head)
        root.addView(Ui.space(this, 10))
        root.addView(Ui.text(this,
            "Mode ON ho to call aane par Mahar AI asal bande ki tarah " +
            "caller se poori baat karega — fix sawal nahi, guftagu se " +
            "maloomat ikathi karega. Tum wapas aao to report milegi: " +
            "kis ki call ayi, kya baat hui, kya information mili.",
            14f, p.muted))
        root.addView(Ui.space(this, 16))

        // Mode switch
        val modeCard = Ui.card(this, p)
        val modeRow = Ui.row(this)
        val modeTexts = Ui.col(this)
        modeTexts.addView(Ui.text(this, "Call Mode", 17f, p.text, bold = true))
        modeTexts.addView(Ui.text(this,
            if (CallMode.enabled(this)) "ON hai — calls assistant attend karega"
            else "OFF hai — calls aam tarah ayengi", 13f, p.muted))
        modeRow.addView(modeTexts,
            Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(this)
        sw.isChecked = CallMode.enabled(this)
        sw.setOnCheckedChangeListener { _, checked ->
            CallMode.setEnabled(this, checked)
            if (checked) ensurePermissions()
            Toast.makeText(this,
                if (checked) "Call Mode ON — ab calls main attend karoon ga."
                else "Call Mode OFF.", Toast.LENGTH_SHORT).show()
            build()
        }
        modeRow.addView(sw)
        modeCard.addView(modeRow)
        root.addView(modeCard)
        root.addView(Ui.space(this, 16))

        // Route status + buttons
        val routeCard = Ui.card(this, p)
        routeCard.addView(Ui.text(this, "Call ka rasta", 16f, p.text, bold = true))
        routeCard.addView(Ui.space(this, 6))
        routeCard.addView(Ui.text(this, CallRoutes.activeRouteLabel(this),
            13f, p.muted))
        routeCard.addView(Ui.space(this, 12))
        val dialerBtn = Ui.primaryButton(this, p,
            "Mahar AI ko default phone app banao")
        dialerBtn.setOnClickListener { CallRoutes.requestDefaultDialer(this) }
        routeCard.addView(dialerBtn, Ui.lp())
        routeCard.addView(Ui.space(this, 10))
        val screenBtn = Ui.ghostButton(this, p,
            "Call-screening ki ijazat do (SMS wala rasta)")
        screenBtn.setOnClickListener { CallRoutes.requestCallScreening(this) }
        routeCard.addView(screenBtn, Ui.lp())
        routeCard.addView(Ui.space(this, 10))
        val setupBtn = Ui.primaryButton(this, p,
            "✅ Setup check — call kyon nahi uthti, yahan dekho")
        setupBtn.setOnClickListener {
            startActivity(Intent(this, CallDiagActivity::class.java))
        }
        routeCard.addView(setupBtn, Ui.lp())
        routeCard.addView(Ui.space(this, 10))
        val permBtn = Ui.ghostButton(this, p, "Zaroori permissions do")
        permBtn.setOnClickListener { ensurePermissions() }
        routeCard.addView(permBtn, Ui.lp())
        root.addView(routeCard)
        root.addView(Ui.space(this, 20))

        val nameField = field("Tumhara naam", CallMode.ownerName(this),
            "Maslan: Rehan")
        val greetField = field("Call uthate hi kya kahe ({name} = tumhara naam)",
            CallMode.greeting(this), "Greeting likho", multi = true)
        val instrField = field("Assistant ke liye hidayat / context",
            CallMode.instructions(this),
            "Maslan: Main meeting me hoon, shaam 6 baje free hoon ga. " +
            "Delivery wale ko gate par rakhne ko kehna.", multi = true)
        val allowedField = field("Caller ko kya bata sakta hai (is se zyada nahi)",
            CallMode.allowedInfo(this),
            "Maslan: Main shaam ko available hoon ga. Shop ka waqt 9 se 9 hai.",
            multi = true)
        val smsField = field("SMS wala jawab (call na uth sake to)",
            CallMode.smsReply(this), "SMS text", multi = true)

        // Filter + schedule + delay
        root.addView(Ui.text(this, "Kin calls par mode chale", 15f, p.text,
            bold = true))
        root.addView(Ui.space(this, 8))
        val filters = listOf("sab" to "Sab calls", "unknown" to "Sirf unknown",
            "saved" to "Sirf saved contacts")
        val filterRow = Ui.row(this)
        for ((id, label) in filters) {
            val chip = Ui.chip(this, p, label)
            if (CallMode.contactsFilter(this) == id) {
                chip.background = Ui.rounded(p.accent, 20f, this)
                chip.setTextColor(p.onAccent)
            }
            chip.setOnClickListener {
                CallMode.setContactsFilter(this, id); build()
            }
            val lp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = Ui.dp(this, 8)
            filterRow.addView(chip, lp)
        }
        root.addView(filterRow)
        root.addView(Ui.space(this, 14))

        root.addView(Ui.text(this, "Schedule", 15f, p.text, bold = true))
        root.addView(Ui.space(this, 8))
        val schedules = listOf("hamesha" to "Hamesha",
            "22-8" to "Raat 10 – subah 8", "9-17" to "Din 9 – 5")
        val schedRow = Ui.row(this)
        for ((id, label) in schedules) {
            val chip = Ui.chip(this, p, label)
            if (CallMode.schedule(this) == id) {
                chip.background = Ui.rounded(p.accent, 20f, this)
                chip.setTextColor(p.onAccent)
            }
            chip.setOnClickListener { CallMode.setSchedule(this, id); build() }
            val lp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = Ui.dp(this, 8)
            schedRow.addView(chip, lp)
        }
        root.addView(schedRow)
        root.addView(Ui.space(this, 14))

        root.addView(Ui.text(this, "Kitni ring ke baad uthaye", 15f, p.text,
            bold = true))
        root.addView(Ui.space(this, 8))
        val delayRow = Ui.row(this)
        for (sec in listOf(0, 3, 6, 10, 15)) {
            val chip = Ui.chip(this, p, if (sec == 0) "Foran" else "${sec}s")
            if (CallMode.ringDelaySec(this) == sec) {
                chip.background = Ui.rounded(p.accent, 20f, this)
                chip.setTextColor(p.onAccent)
            }
            chip.setOnClickListener { CallMode.setRingDelaySec(this, sec); build() }
            val lp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = Ui.dp(this, 8)
            delayRow.addView(chip, lp)
        }
        root.addView(delayRow)
        root.addView(Ui.space(this, 16))

        val speakRow = Ui.row(this)
        val speakTexts = Ui.col(this)
        speakTexts.addView(Ui.text(this, "Wapsi par boli hui report", 15f,
            p.text, bold = true))
        speakTexts.addView(Ui.text(this,
            "Mode band karo ya app kholo to awaaz me report sunaye",
            13f, p.muted))
        speakRow.addView(speakTexts,
            Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val speakSw = Switch(this)
        speakSw.isChecked = CallMode.speakReport(this)
        speakSw.setOnCheckedChangeListener { _, c ->
            CallMode.setSpeakReport(this, c)
        }
        speakRow.addView(speakSw)
        root.addView(speakRow)
        root.addView(Ui.space(this, 20))

        val save = Ui.primaryButton(this, p, "Save karo")
        save.setOnClickListener {
            CallMode.setOwnerName(this, nameField.text.toString())
            CallMode.setGreeting(this, greetField.text.toString())
            CallMode.setInstructions(this, instrField.text.toString())
            CallMode.setAllowedInfo(this, allowedField.text.toString())
            CallMode.setSmsReply(this, smsField.text.toString())
            Toast.makeText(this, "Call Mode settings save ho gayi.",
                Toast.LENGTH_SHORT).show()
            build()
        }
        root.addView(save, Ui.lp())
        root.addView(Ui.space(this, 12))
        val reportsBtn = Ui.ghostButton(this, p, "📞 Call reports dekho")
        reportsBtn.setOnClickListener {
            startActivity(Intent(this, CallReportsActivity::class.java))
        }
        root.addView(reportsBtn, Ui.lp())
        setContentView(scroll)
    }

    private fun ensurePermissions() {
        val wanted = mutableListOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE)
        if (Build.VERSION.SDK_INT >= 26)
            wanted.add(Manifest.permission.ANSWER_PHONE_CALLS)
        if (Build.VERSION.SDK_INT >= 33)
            wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = wanted.filter {
            ContextCompat.checkSelfPermission(this, it) !=
                PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty())
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 71)
    }
}

/** 📞 Call reports — kis ki call, kya baat, kya maloomat. */
class CallReportsActivity : Activity() {
    private lateinit var p: Ui.Palette
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            // Call chal rahi ho to transcript live taaza karo
            if (CallMode.liveReport(this@CallReportsActivity) != null) {
                build()
                handler.postDelayed(this, 2000)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        Ui.applyWindow(this, p)
        build()
        // Report dekh li — unseen khatam (live wali seen rehti hai)
        CallMode.markAllSeen(this)
    }

    override fun onResume() {
        super.onResume()
        build()
        handler.removeCallbacks(refresh)
        handler.postDelayed(refresh, 2000)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresh)
    }

    private fun build() {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(p.bg)
        val root = Ui.col(this)
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 20),
            Ui.dp(this, 20), Ui.dp(this, 32))
        scroll.addView(root)

        val head = Ui.row(this)
        val back = Ui.text(this, "←", 24f, p.text, bold = true)
        back.setPadding(Ui.dp(this, 8), Ui.dp(this, 4),
            Ui.dp(this, 12), Ui.dp(this, 4))
        back.setOnClickListener { finish() }
        head.addView(back)
        head.addView(Ui.text(this, "📞 Call reports", 24f, p.text, bold = true))
        root.addView(head)
        root.addView(Ui.space(this, 14))

        val reports = CallMode.reports(this)
        if (reports.isEmpty()) {
            root.addView(Ui.text(this,
                "Abhi koi call report nahi hai. Call Mode ON karo, call " +
                "aye to report yahan milegi.", 15f, p.muted))
        }
        for (r in reports) {
            val card = Ui.card(this, p)
            val titleRow = Ui.row(this)
            titleRow.addView(Ui.text(this,
                (if (r.urgent) "🚨 " else "📞 ") + r.caller,
                17f, p.text, bold = true),
                Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            titleRow.addView(Ui.text(this, CallMode.timeLabel(r.time),
                12f, p.muted))
            card.addView(titleRow)
            if (r.summary == CallMode.LIVE_SUMMARY) {
                card.addView(Ui.space(this, 4))
                card.addView(Ui.text(this,
                    "🔴 LIVE — call abhi chal rahi hai, baat cheet " +
                    "har turn par yahin save ho rahi hai.",
                    13f, p.accent, bold = true))
            }
            if (r.number.isNotBlank() && r.number != r.caller) {
                card.addView(Ui.space(this, 2))
                card.addView(Ui.text(this, r.number, 13f, p.muted))
            }
            card.addView(Ui.space(this, 8))
            card.addView(Ui.text(this, r.summary, 15f, p.text))
            if (r.transcript.isNotBlank()) {
                card.addView(Ui.space(this, 10))
                card.addView(Ui.text(this,
                    "Poori baat cheet (Caller / Mahar AI):", 13f, p.muted,
                    bold = true))
                card.addView(Ui.space(this, 4))
                card.addView(Ui.text(this, r.transcript, 13f, p.muted))
            }
            card.addView(Ui.space(this, 12))
            val btnRow = Ui.row(this)
            val listen = Ui.chip(this, p, "🔊 Sunao")
            listen.setOnClickListener {
                Voice.speak(this,
                    "Aapki call ayi thi, ${r.caller} se baat hui. " +
                        r.summary.replace("\n", " "), force = true)
            }
            btnRow.addView(listen)
            val share = Ui.chip(this, p, "Share")
            val slp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            slp.leftMargin = Ui.dp(this, 8)
            share.setOnClickListener {
                val text = "📞 Call report — ${r.caller} " +
                    "(${CallMode.timeLabel(r.time)})\n${r.summary}\n\n" +
                    r.transcript
                startActivity(Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text), "Report bhejo"))
            }
            btnRow.addView(share, slp)
            card.addView(btnRow)
            root.addView(card)
            root.addView(Ui.space(this, 12))
        }
        setContentView(scroll)
    }
}

/**
 * 📞 CALL MODE — ALAG MODE, alag screen (v1.7).
 * Switch ON karte hi ye dedicated full screen khulti hai, chat se mili
 * hui nahi: bara mascot, mode status, schedule, hidayat, reports,
 * aur test-call simulation.
 */
class CallModeActivity : Activity() {
    private lateinit var p: Ui.Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        Ui.applyWindow(this, p)
        build()
    }

    override fun onResume() { super.onResume(); build() }

    private fun build() {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(p.bg)
        val root = Ui.col(this)
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 20),
            Ui.dp(this, 20), Ui.dp(this, 32))
        scroll.addView(root)

        val head = Ui.row(this)
        val back = Ui.text(this, "← Chat", 16f, p.text, bold = true)
        back.setPadding(Ui.dp(this, 8), Ui.dp(this, 6),
            Ui.dp(this, 12), Ui.dp(this, 6))
        back.setOnClickListener { finish() }
        head.addView(back)
        head.addView(Ui.text(this, "📞 Call Mode", 24f, p.text, bold = true))
        root.addView(head)
        root.addView(Ui.space(this, 16))

        val mascot = MascotView(this)
        val mlp = LinearLayout.LayoutParams(Ui.dp(this, 170), Ui.dp(this, 170))
        mlp.gravity = android.view.Gravity.CENTER_HORIZONTAL
        root.addView(mascot, mlp)
        root.addView(Ui.space(this, 12))

        val on = CallMode.enabled(this)
        val status = Ui.text(this,
            if (on) "🟢 Call Mode ON hai\nCall aye to main attend kar ke " +
                "asal bande ki tarah baat karoon ga."
            else "⚪ Call Mode OFF hai\nON karo to call aane par main " +
                "tumhara assistant ban kar baat karoon ga.",
            17f, p.text, bold = true)
        status.gravity = android.view.Gravity.CENTER
        root.addView(status)
        root.addView(Ui.space(this, 16))

        val toggle = Ui.primaryButton(this, p,
            if (on) "⏹ Call Mode band karo" else "▶️ Call Mode ON karo")
        toggle.setOnClickListener {
            CallMode.setEnabled(this, !on)
            Toast.makeText(this,
                if (!on) "Call Mode ON 📞" else "Call Mode OFF",
                Toast.LENGTH_SHORT).show()
            build()
        }
        root.addView(toggle, Ui.lp())
        root.addView(Ui.space(this, 12))
        val simBlock = CallDiag.simBlockers(this).size
        val waBlock = CallDiag.waBlockers(this).size
        val setupBtn = Ui.primaryButton(this, p,
            "✅ Setup check — SIM " +
                (if (simBlock == 0) "tayyar ✅" else "$simBlock rukawat ❌") +
                " • WhatsApp " +
                (if (waBlock == 0) "tayyar ✅" else "$waBlock rukawat ❌"))
        setupBtn.setOnClickListener {
            startActivity(Intent(this, CallDiagActivity::class.java))
        }
        root.addView(setupBtn, Ui.lp())
        root.addView(Ui.space(this, 18))

        fun info(label: String, value: String) {
            root.addView(Ui.text(this, label, 13f, p.muted, bold = true))
            root.addView(Ui.text(this,
                value.ifBlank { "— set nahi hai" }, 15f, p.text))
            root.addView(Ui.space(this, 12))
        }
        info("🕐 Schedule", CallMode.schedule(this)
            .ifBlank { "Har waqt (schedule set nahi)" })
        info("👥 Kis ki call attend karoon",
            when (CallMode.contactsFilter(this)) {
                "unknown" -> "Sirf unknown numbers"
                "saved" -> "Sirf saved contacts"
                else -> "Sab ki calls"
            } + " • ${CallMode.ringDelaySec(this)} second baad uthaoon ga")
        info("📝 Tumhari hidayat", CallMode.instructions(this))
        info("👋 Greeting",
            CallMode.fill(CallMode.greeting(this), CallMode.ownerName(this)))

        val unseen = try { CallMode.unseenCount(this) } catch (e: Exception) { 0 }
        val reportsBtn = Ui.ghostButton(this, p,
            "📞 Call reports" + if (unseen > 0) " ($unseen nayi)" else "")
        reportsBtn.setOnClickListener {
            startActivity(Intent(this, CallReportsActivity::class.java))
        }
        root.addView(reportsBtn, Ui.lp())
        root.addView(Ui.space(this, 10))

        val testBtn = Ui.ghostButton(this, p,
            "🧪 Test call simulation — speaker + greeting asal raste se")
        testBtn.setOnClickListener {
            val line = CallMode.shortenForCall(
                CallMode.fill(CallMode.greeting(this),
                    CallMode.ownerName(this)))
            Toast.makeText(this, line, Toast.LENGTH_LONG).show()
            Thread {
                // Asal speaker→mic route check: speaker/mic unmute/
                // mode/volume/focus — wahi rasta jo asal call par hai
                val routeLine = CallTalk.prepare(this, "TEST")
                runOnUiThread {
                    Toast.makeText(this, routeLine,
                        Toast.LENGTH_LONG).show()
                }
                CallTalk.speakOnCall(this, "TEST", line,
                    isGreeting = true) {
                    runOnUiThread {
                        Toast.makeText(this,
                            "Test khatam — upar status dekho: " +
                            CallTalk.liveStatus, Toast.LENGTH_LONG).show()
                    }
                    CallTalk.release(this)
                }
            }.start()
        }
        root.addView(testBtn, Ui.lp())
        root.addView(Ui.space(this, 10))
        val liveStatus = Ui.text(this,
            "📞 Live call status: " +
            CallTalk.liveStatus.ifBlank { "abhi koi call nahi" },
            14f, p.muted)
        root.addView(liveStatus)
        root.addView(Ui.space(this, 10))

        val settingsBtn = Ui.ghostButton(this, p, "⚙️ Call Mode settings")
        settingsBtn.setOnClickListener {
            startActivity(Intent(this, CallSettingsActivity::class.java))
        }
        root.addView(settingsBtn, Ui.lp())
        root.addView(Ui.space(this, 16))
        root.addView(Ui.text(this,
            "Sach: Android call ki awaaz par pabandi lagata hai. " +
            "Default phone app ki ijazat ho to speaker par baat hogi, " +
            "warna polite SMS + report banegi. Har phone par test lazmi hai.",
            13f, p.muted))
        setContentView(scroll)
    }
}
