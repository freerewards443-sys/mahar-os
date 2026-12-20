package os.mahar.ai

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Settings: API keys/models, theme/accent, voice, memory, allowlist,
 * permissions ki khamosh status card (baar baar nag nahi), about/update.
 */
class SettingsActivity : Activity() {
    private lateinit var p: Ui.Palette
    private lateinit var root: LinearLayout
    private val permStatus = HashMap<String, TextView>()
    private var allowBox: LinearLayout? = null
    private var allowSearch: EditText? = null
    private var allApps: List<Pair<String, String>> = emptyList() // label to pkg
    // v2.6: categorized settings — aik click seedha section, lambi scroll nahi
    private var openCategory: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        Ui.applyWindow(this, p)
        openCategory = intent?.getStringExtra("category")
        build()
    }

    override fun onResume() {
        super.onResume()
        refreshPerms()
    }

    private fun build() {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(p.bg)
        root = Ui.col(this)
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 32))
        scroll.addView(root)

        val cat = openCategory?.let { SettingsCatalog.byId(it) }
        val head = Ui.row(this)
        val back = Ui.text(this, "←", 24f, p.text, bold = true)
        back.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4))
        back.setOnClickListener {
            if (cat != null) { openCategory = null; build() } else finish()
        }
        head.addView(back)
        head.addView(Ui.text(this, cat?.title ?: "Settings",
            24f, p.text, bold = true))
        root.addView(head)
        root.addView(Ui.space(this, 18))

        if (cat == null) {
            // Home: search + categories (aik click = seedha section)
            val search = EditText(this)
            search.hint = "🔎 Setting dhundo… (voice, call, apps…)"
            search.setHintTextColor(p.muted)
            search.setTextColor(p.text)
            search.textSize = 15f
            search.maxLines = 1
            search.background = Ui.rounded(p.surface, 18f, this, p.border, 1)
            search.setPadding(Ui.dp(this, 14), Ui.dp(this, 10),
                Ui.dp(this, 14), Ui.dp(this, 10))
            root.addView(search)
            root.addView(Ui.space(this, 14))
            val listBox = Ui.col(this)
            root.addView(listBox)
            fun renderCats(query: String) {
                listBox.removeAllViews()
                val cats = SettingsCatalog.search(query)
                if (cats.isEmpty()) {
                    listBox.addView(Ui.text(this,
                        "Kuch nahi mila — dusra lafz try karo " +
                            "(voice / call / apps / network).",
                        14f, p.muted))
                    return
                }
                for (c in cats) {
                    val row = Ui.card(this, p)
                    val r = Ui.row(this)
                    r.addView(Ui.text(this, c.title, 17f, p.text,
                        bold = true),
                        Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    r.addView(Ui.text(this, "›", 22f, p.muted, bold = true))
                    row.addView(r)
                    row.setOnClickListener {
                        openCategory = c.id; build()
                    }
                    listBox.addView(row)
                    listBox.addView(Ui.space(this, 10))
                }
            }
            renderCats("")
            search.addTextChangedListener(object :
                android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?,
                    a: Int, b: Int, c: Int) { }
                override fun onTextChanged(s: CharSequence?,
                    a: Int, b: Int, c: Int) {
                    renderCats(s?.toString() ?: "")
                }
                override fun afterTextChanged(
                    s: android.text.Editable?) { }
            })
        } else {
            when (cat.id) {
                "apps" -> allowlistSection()
                "network" -> seekhoDataSection()
                "voice" -> voiceSection()
                "live" -> liveSessionSection()
                "notifications" -> featuresSection()
                "call" -> callModeSection()
                "browser" -> browserSection()
                "learning" -> {
                    seekhoDataSection(); skillsSection()
                    lessonsSection(); memorySection()
                }
                "safety" -> permissionsSection()
                "brain" -> providersSection()
                "look" -> themeSection()
                "chats" -> chatsSection()
                "features" -> featuresSection()
                "update" -> {
                    updateSection(); reportSection(); aboutSection()
                }
                else -> featuresSection()
            }
        }
        setContentView(scroll)
        refreshPerms()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (openCategory != null) { openCategory = null; build() }
        else super.onBackPressed()
    }

    private fun browserSection() {
        sectionTitle("🌐 Browser / Research")
        val card = Ui.card(this, p)
        card.addView(switchRow("Research mode default ON",
            "Har sawal se pehle online search + sources parh kar jawab.",
            Prefs.researchDefault(this)) { Prefs.setResearchDefault(this, it) })
        card.addView(Ui.space(this, 12))
        card.addView(Ui.text(this,
            "Mahar Browser chat ke andar chalta hai — website kholna, " +
            "parhna, click karna sab wahi hota hai. Login expire ka " +
            "daawa main sirf live page dekh kar karta hoon, andaze se " +
            "kabhi nahi. Data Bachao Network section me hai.",
            13f, p.muted))
        root.addView(card)
    }

    /** v2.2: Aik Baar Seekho + Data Bachao + Offline queue. */
    private fun seekhoDataSection() {
        sectionTitle("🎓 Aik Baar Seekho · 📶 Data Bachao")
        val card = Ui.card(this, p)
        val skills = try { Seekho.all(this) } catch (e: Exception) { emptyList() }
        card.addView(Ui.text(this,
            "Skill file (SKILL.md/.md/.txt) chat me attach karo, ya batao " +
            "\"seekho: ...\", ya screenshot/video de kar \"ye seekh lo\" — " +
            "aik baar me seekh loon ga. PC wala backup/skills file bhi " +
            "attach karo to merge ho jayega, purana delete nahi hoga.\n" +
            "Seekhi skills: ${skills.size}" +
            if (skills.isNotEmpty()) "\n" + Seekho.summaryList(this) else "",
            13f, p.muted))
        card.addView(Ui.space(this, 12))
        card.addView(switchRow("📶 Data Bachao mode",
            "Text-only jawab, browser me tasveer/video auto-load band, " +
            "research sirf khulasa, awaaz offline, bari download sirf Wi-Fi par",
            Prefs.dataBachao(this)) { on ->
            Prefs.setDataBachao(this, on)
            Toast.makeText(this, if (on) "Data Bachao ON" else "Data Bachao OFF",
                Toast.LENGTH_SHORT).show()
        })
        card.addView(Ui.space(this, 12))
        val queue = try { OfflineQueue.list(this) } catch (e: Exception) { emptyList() }
        card.addView(Ui.text(this,
            "🕐 Offline hukum queue: ${queue.size} hukum intezaar me hain. " +
            "Net aate hi khud chalenge (risky par pehle ijazat).",
            13f, p.muted))
        if (queue.isNotEmpty()) {
            card.addView(Ui.space(this, 8))
            val clearBtn = Ui.ghostButton(this, p, "🕐 Queue saaf karo")
            clearBtn.setOnClickListener {
                OfflineQueue.clear(this)
                Toast.makeText(this, "Queue saaf ho gayi", Toast.LENGTH_SHORT).show()
                recreate()
            }
            card.addView(clearBtn, Ui.lp())
        }
        card.addView(Ui.space(this, 8))
        val exportBtn = Ui.ghostButton(this, p, "📤 Seekhi skills export karo")
        exportBtn.setOnClickListener {
            try {
                val f = java.io.File(FileBridge.inboxDir(this),
                    "mahar-learned-skills.json")
                f.writeText(Seekho.exportJson(this))
                FileBridge.shareFile(this, f, "Seekhi skills bhejo")
            } catch (e: Exception) {
                Toast.makeText(this, "Export nahi hua", Toast.LENGTH_SHORT).show()
            }
        }
        card.addView(exportBtn, Ui.lp())
        root.addView(card)
    }

    private fun updateSection() {
        sectionTitle("🔄 App update")
        val card = Ui.card(this, p)
        card.addView(Ui.text(this,
            "Naya version app ke andar hi download hoga (Chrome nahi " +
                "khulega), progress nazar ayega. Install ka tap Android " +
                "ki pabandi ki wajah se tumhein dabana parega — data " +
                "mehfooz rahega. Size takreeban 50 MB hai.",
            14f, p.muted))
        card.addView(Ui.space(this, 10))
        val btn = Ui.primaryButton(this, p, "🔄 Update check karo")
        btn.setOnClickListener { AppUpdater.check(this) }
        card.addView(btn)
        root.addView(card)
    }

    private fun reportSection() {
        sectionTitle("📧 Muse ko report")
        val card = Ui.card(this, p)
        card.addView(Ui.text(this,
            "Kaam atak jaye ya koi skill na mile to report tayyar kar " +
                "ke Gmail khol doon ga — tum sirf Send dabana. Report " +
                "me private chats, API keys ya passwords kabhi nahi jate.",
            14f, p.muted))
        card.addView(Ui.space(this, 10))
        val btn = Ui.primaryButton(this, p, "📧 Report bhejo (Gmail)")
        btn.setOnClickListener {
            val body = ClaudeReport.build(this)
            if (!ClaudeReport.openEmail(this, body))
                ClaudeReport.share(this, body)
            Toast.makeText(this, ClaudeReport.TELL_USER,
                Toast.LENGTH_LONG).show()
        }
        card.addView(btn)
        card.addView(Ui.space(this, 8))
        val copyBtn = Ui.chip(this, p, "📋 Report copy karo")
        copyBtn.setOnClickListener {
            ClaudeReport.copy(this, ClaudeReport.build(this))
        }
        card.addView(copyBtn)
        root.addView(card)
    }

    private fun sectionTitle(title: String) {
        root.addView(Ui.space(this, 20))
        root.addView(Ui.text(this, title, 18f, p.text, bold = true))
        root.addView(Ui.space(this, 10))
    }

    // ---------- Call Mode ----------

    // ---------- Feature toggle center ----------
    private fun featuresSection() {
        sectionTitle("⚙️ Features — ON/OFF")
        val card = Ui.card(this, p)
        card.addView(Ui.text(this,
            "Jo feature OFF karo ge wo bilkul band ho jayega — background " +
                "me kuch nahi chalega, battery nahi lagegi, aur home " +
                "screen se bhi chhup jayega. Kabhi bhi wapas ON kar lo.",
            13f, p.muted))
        card.addView(Ui.space(this, 10))
        val saver = Ui.primaryButton(this, p,
            "🔋 Battery bachao (bhaari features band)")
        saver.setOnClickListener {
            FeatureToggles.batterySaver(this)
            Toast.makeText(this,
                "Battery bachao ON — wake word, bubble, notification " +
                    "summary band ho gaye 🔋", Toast.LENGTH_LONG).show()
            recreate()
        }
        card.addView(saver, Ui.lp())
        var lastGroup = ""
        for (feature in FeatureToggles.ALL) {
            if (feature.group != lastGroup) {
                lastGroup = feature.group
                card.addView(Ui.space(this, 16))
                card.addView(Ui.text(this, lastGroup, 13f, p.accent,
                    bold = true))
            }
            card.addView(Ui.space(this, 10))
            val batteryLabel = when (feature.battery) {
                "zyada" -> "🔋 battery: zyada"
                "medium" -> "🔋 battery: medium"
                else -> "🔋 battery: kam"
            }
            card.addView(switchRow(feature.label,
                feature.desc + "  •  " + batteryLabel,
                FeatureToggles.isOn(this, feature.id)) { on ->
                FeatureToggles.setOn(this, feature.id, on)
                if (feature.id == "notif_summary" && on) {
                    Toast.makeText(this,
                        "Ab notification permission bhi do — Features " +
                            "screen se button milega.",
                        Toast.LENGTH_LONG).show()
                }
                if (feature.id == "wake_word" && on) {
                    Toast.makeText(this,
                        "Wake word ON — battery zyada lagegi, kabhi miss " +
                            "bhi ho sakta hai.", Toast.LENGTH_LONG).show()
                }
            })
        }
        card.addView(Ui.space(this, 14))
        val hub = Ui.ghostButton(this, p,
            "✨ Features kholo (briefing, reminders, kharcha, backup…)")
        hub.setOnClickListener {
            startActivity(Intent(this, FeaturesActivity::class.java))
        }
        card.addView(hub, Ui.lp())
        root.addView(card)
    }


    // ---------- Skills ----------
    private fun skillsSection() {
        sectionTitle("🎓 Skills — harness ki maharat")
        val card = Ui.card(this, p)
        card.addView(Ui.text(this,
            "Mahar AI = API brain + harness + skills. Brain (Gemini/Groq/" +
                "OpenRouter) badla ja sakta hai — harness aur skills hi " +
                "asal product hain: pehle screen pehchanta hai, skill " +
                "chunta hai, plan banata hai, karta hai, verify karta " +
                "hai, ghalti ho to sudhaarta hai.",
            13f, p.muted))
        for (skill in Skills.ALL) {
            card.addView(Ui.space(this, 12))
            card.addView(switchRow(skill.name, skill.whenToUse,
                Skills.isOn(this, skill.id)) { on ->
                Skills.setOn(this, skill.id, on)
            })
        }
        root.addView(card)
    }

    private fun callModeSection() {
        sectionTitle("📞 Call Mode")
        val card = Ui.card(this, p)
        card.addView(Ui.text(this,
            if (CallMode.enabled(this))
                "Call Mode ON hai — call aye to Mahar AI asal bande ki " +
                "tarah baat kar ke report dega."
            else "Call Mode OFF hai. ON karo to masroof waqt me calls " +
                "Mahar AI attend kar ke paigham le lega.",
            14f, p.text))
        val unseen = try { CallMode.unseenCount(this) } catch (e: Exception) { 0 }
        if (unseen > 0) {
            card.addView(Ui.space(this, 6))
            card.addView(Ui.text(this, "$unseen nayi call report(s) hain.",
                13f, p.accent, bold = true))
        }
        card.addView(Ui.space(this, 12))
        val btn = Ui.primaryButton(this, p, "📞 Call Mode settings")
        btn.setOnClickListener {
            startActivity(Intent(this, CallSettingsActivity::class.java))
        }
        card.addView(btn, Ui.lp())
        card.addView(Ui.space(this, 10))
        val reports = Ui.ghostButton(this, p, "Call reports dekho")
        reports.setOnClickListener {
            startActivity(Intent(this, CallReportsActivity::class.java))
        }
        card.addView(reports, Ui.lp())
        root.addView(card)
    }

    // ---------- 🔴 Live Session (v2.7) ----------
    private fun liveSessionSection() {
        sectionTitle("🔴 Live Session")
        val card = Ui.card(this, p)
        val snap = LiveSessionStatus.snapshot()
        val active = LiveSession.isActive(snap.state)
        card.addView(Ui.text(this,
            if (active)
                LiveSession.pillText(snap.state, snap.remainingMs) +
                    " — session chal raha hai, sun raha hoon."
            else "Session band hai. Shuru karo to main lagatar sunoon " +
                "ga: bolo, kaam ho jaye, phir bolo — jab tak waqt poora " +
                "na ho ya tum band na karo.",
            14f, p.text))
        val last = LiveSessionPrefs.lastSummary(this)
        if (!active && last.isNotBlank()) {
            card.addView(Ui.space(this, 6))
            card.addView(Ui.text(this, "Aakhri session: $last",
                13f, p.muted))
        }
        card.addView(Ui.space(this, 12))
        val toggle = Ui.primaryButton(this, p,
            if (active) "⏹ Live Session band karo"
            else "🔴 Live Session shuru karo")
        toggle.setOnClickListener {
            if (LiveSessionStatus.isActive()) {
                LiveSessionService.stop(this)
            } else if (!Perms.micOn(this)) {
                Perms.requestMic(this)
                Toast.makeText(this,
                    "🎙️ Pehle microphone permission do, phir dobara dabao.",
                    Toast.LENGTH_LONG).show()
            } else {
                LiveSessionService.start(this)
            }
            root.postDelayed({ build() }, 700)
        }
        card.addView(toggle, Ui.lp())
        card.addView(Ui.space(this, 14))
        card.addView(Ui.text(this, "Session kitni der chale?",
            15f, p.text, bold = true))
        card.addView(Ui.space(this, 8))
        val durRow = Ui.row(this)
        val chosen = LiveSessionPrefs.durationMin(this)
        for (min in LiveSession.DURATIONS_MIN) {
            val chip = Ui.chip(this, p, "$min min")
            if (min == chosen) {
                chip.background = Ui.rounded(p.accent, 20f, this)
                chip.setTextColor(p.onAccent)
            }
            chip.setOnClickListener {
                LiveSessionPrefs.setDurationMin(this, min)
                build()
            }
            val lp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = Ui.dp(this, 8)
            durRow.addView(chip, lp)
        }
        card.addView(durRow)
        card.addView(Ui.space(this, 8))
        card.addView(switchRow("⏱️ Waqt par khud band (auto-stop)",
            "ON ho to chuni hui der ke baad session khud band ho jata " +
                "hai aur wajah bata deta hai.",
            LiveSessionPrefs.autoStop(this)) { on ->
            LiveSessionPrefs.setAutoStop(this, on)
        })
        card.addView(Ui.space(this, 8))
        card.addView(switchRow("🔒 Sensitive screen par ruk jao",
            "Password/PIN/OTP/banking screen aye to sunna band, " +
                "screen badle to khud dobara shuru. Default ON — " +
                "band karna tumhari marzi, mashwara ON rakhna hai.",
            LiveSessionPrefs.sensitivePause(this)) { on ->
            LiveSessionPrefs.setSensitivePause(this, on)
        })
        card.addView(Ui.space(this, 14))
        card.addView(Ui.text(this, LiveSession.PRIVACY, 13f, p.muted))
        card.addView(Ui.space(this, 10))
        card.addView(Ui.text(this,
            "ℹ️ " + LiveSession.HONEST_LABEL + " " + LiveSession.CREDIT,
            13f, p.muted))
        card.addView(Ui.space(this, 10))
        card.addView(Ui.text(this,
            "⚡ Jaldi shuru karne ke tareeqay:\n" +
            "• Quick Settings tile: upar se panel kholo, ✏️ edit dabao, " +
            "\"Live Session\" tile add karo — phir aik tap shuru, " +
            "chal raha ho to tile par bacha waqt dikhega, tap = band.\n" +
            "• Home widget: home screen long-press > Widgets > Mahar AI " +
            "widget lagao — us me 🔴 Live button hai.\n" +
            "• Bol kar bhi: \"live session shuru karo\" / \"live band karo\".\n" +
            "• Band karna hamesha aik tap: screen par laal pill, " +
            "notification, tile ya widget.",
            13f, p.muted))
        root.addView(card)
    }

    // ---------- Providers ----------
    private fun providersSection() {
        root.addView(Ui.text(this, "🔑 API key change karo", 18f, p.text, bold = true))
        root.addView(Ui.space(this, 6))
        root.addView(Ui.text(this,
            "Yahan har provider ki key dekho (masked), nayi key paste kar ke " +
            "\"Key change karo + Test\" dabao, ya key delete karo. Key aik dafa " +
            "save ho jaye to app band kar ke kholne par dobara nahi mangi jayegi. " +
            "Aik se zyada key ho to limit par dusri khud chal jayegi. " +
            "⭐ Mashwara: Gemini ke saath Groq ki free key bhi lagao — " +
            "aik par 503/limit aye to dusri foran chalegi aur kaam nahi " +
            "rukega.", 13f, p.muted))
        root.addView(Ui.space(this, 12))
        for (provider in Prefs.PROVIDERS) {
            root.addView(providerCard(provider))
            root.addView(Ui.space(this, 12))
        }
    }

    private fun providerCard(provider: String): LinearLayout {
        val card = Ui.card(this, p)
        val head = Ui.row(this)
        head.addView(Ui.text(this, Prefs.providerName(provider), 17f, p.text, bold = true),
            Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val primary = RadioButton(this)
        primary.text = "Pehle ye"
        primary.setTextColor(p.muted)
        primary.isChecked = Prefs.primaryProvider(this) == provider
        primary.setOnClickListener {
            Prefs.setPrimaryProvider(this, provider)
            Toast.makeText(this, Prefs.providerName(provider) +
                " pehla provider ban gaya.", Toast.LENGTH_SHORT).show()
            recreate()
        }
        head.addView(primary)
        card.addView(head)
        card.addView(Ui.space(this, 6))
        val masked = Prefs.maskedKey(this, provider)
        card.addView(Ui.text(this,
            if (masked.isNotEmpty()) "Key lagi hai: $masked" else "Key nahi lagi",
            13f, if (masked.isNotEmpty()) p.ok else p.muted))
        card.addView(Ui.space(this, 10))

        val keyInput = EditText(this)
        keyInput.hint = "Nayi key paste karo"
        keyInput.setHintTextColor(p.muted)
        keyInput.setTextColor(p.text)
        keyInput.textSize = 14f
        keyInput.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_PASSWORD
        keyInput.background = Ui.rounded(p.surface2, 14f, this, p.border, 1)
        keyInput.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
        card.addView(keyInput, Ui.lp())
        card.addView(Ui.space(this, 8))

        val modelInput = EditText(this)
        modelInput.hint = "Model ka naam"
        modelInput.setHintTextColor(p.muted)
        modelInput.setTextColor(p.text)
        modelInput.textSize = 14f
        modelInput.setText(Prefs.model(this, provider))
        modelInput.background = Ui.rounded(p.surface2, 14f, this, p.border, 1)
        modelInput.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
        card.addView(modelInput, Ui.lp())
        card.addView(Ui.space(this, 10))

        val btnRow = Ui.row(this)
        val getKey = Ui.ghostButton(this, p, "Free key lo")
        getKey.setOnClickListener {
            startActivity(Intent(this, KeyWebActivity::class.java)
                .putExtra("provider", provider))
        }
        btnRow.addView(getKey, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val saveTest = Ui.primaryButton(this, p, "Key change karo + Test")
        val slp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        slp.leftMargin = Ui.dp(this, 10)
        saveTest.setOnClickListener {
            val newKey = keyInput.text.toString().trim()
            val model = modelInput.text.toString().trim()
                .ifEmpty { Prefs.defaultModel(provider) }
            Prefs.setModel(this, provider, model)
            val useKey = newKey.ifEmpty { Prefs.apiKey(this, provider) }
            if (useKey.isEmpty()) {
                Toast.makeText(this, "Pehle key paste karo.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            saveTest.isEnabled = false
            saveTest.text = "Test ho raha hai…"
            Thread {
                try {
                    AiEngine.testKey(provider, useKey, model)
                    runOnUiThread {
                        if (newKey.isNotEmpty() &&
                            !Prefs.setApiKey(this, provider, newKey)) {
                            saveTest.isEnabled = true
                            saveTest.text = "Key change karo + Test"
                            Toast.makeText(this, "Key save nahi ho saki — dobara try karo.",
                                Toast.LENGTH_LONG).show()
                            return@runOnUiThread
                        }
                        Prefs.setOnboarded(this)
                        Toast.makeText(this, Prefs.providerName(provider) +
                            " key save ho gayi ✅ Ab dobara nahi mangi jayegi.",
                            Toast.LENGTH_LONG).show()
                        recreate()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        saveTest.isEnabled = true
                        saveTest.text = "Key change karo + Test"
                        Toast.makeText(this, (e as? AiEngine.AiError)?.urdu ?: "Test fail ho gaya. Dobara try karo.", Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }
        btnRow.addView(saveTest, slp)
        card.addView(btnRow)
        if (masked.isNotEmpty()) {
            card.addView(Ui.space(this, 8))
            val remove = Ui.text(this, "🗑 Key delete karo", 13f, p.danger)
            remove.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6))
            remove.setOnClickListener {
                android.app.AlertDialog.Builder(this)
                    .setTitle(Prefs.providerName(provider) + " key delete karoon?")
                    .setMessage("Key delete ho jayegi. Agar koi aur key bhi na ho to " +
                        "app dobara key mangegi.")
                    .setPositiveButton("Delete karo") { _, _ ->
                        Prefs.deleteApiKey(this, provider)
                        Toast.makeText(this, "Key delete ho gayi.",
                            Toast.LENGTH_SHORT).show()
                        recreate()
                    }
                    .setNegativeButton("Nahi", null)
                    .show()
            }
            card.addView(remove)
        }
        return card
    }

    // ---------- Theme ----------
    private fun themeSection() {
        sectionTitle("🎨 Theme")
        val card = Ui.card(this, p)
        val modes = listOf("light" to "☀️ Light", "dark" to "🌙 Dark", "system" to "📱 System")
        val row = Ui.row(this)
        for ((mode, label) in modes) {
            val chip = Ui.chip(this, p, label)
            chip.gravity = Gravity.CENTER
            if (Prefs.themeMode(this) == mode) {
                chip.background = Ui.rounded(p.accent, 20f, this)
                chip.setTextColor(p.onAccent)
            }
            chip.setOnClickListener {
                Prefs.setThemeMode(this, mode)
                recreate()
            }
            val lp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.rightMargin = Ui.dp(this, 8)
            row.addView(chip, lp)
        }
        card.addView(row)
        card.addView(Ui.space(this, 16))
        card.addView(Ui.text(this, "Accent rang", 14f, p.muted, bold = true))
        card.addView(Ui.space(this, 10))
        val swatches = Ui.row(this)
        for ((name, color) in Ui.ACCENTS) {
            val dot = TextView(this)
            dot.text = if (Prefs.accent(this) == color) "✓" else ""
            dot.setTextColor(android.graphics.Color.WHITE)
            dot.gravity = Gravity.CENTER
            dot.textSize = 16f
            dot.background = Ui.circle(color)
            val lp = LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44))
            lp.rightMargin = Ui.dp(this, 10)
            dot.layoutParams = lp
            dot.setOnClickListener {
                Prefs.setAccent(this, color)
                Toast.makeText(this, name + " rang lag gaya.", Toast.LENGTH_SHORT).show()
                recreate()
            }
            swatches.addView(dot)
        }
        card.addView(swatches)
        root.addView(card)
    }

    // ---------- Voice ----------
    private fun voiceSection() {
        sectionTitle("🎙️ Voice")
        val card = Ui.card(this, p)
        card.addView(switchRow("Jawab bol kar sunao (TTS)",
            "Chat me bhi jawab awaz me ayega. Bubble mode me hamesha bolta hai.",
            Prefs.ttsOn(this)) { Prefs.setTtsOn(this, it) })
        card.addView(switchRow("📱 App ke andar awaaz",
            "OFF (default): app ke andar jawab sirf text ayega, awaaz " +
                "khud nahi chalegi. Kisi jawab par 🔊 Sunao dabao to " +
                "sun sakte ho.",
            Prefs.inAppVoice(this)) { Prefs.setInAppVoice(this, it) })
        card.addView(switchRow("💬 Bubble/popup par awaaz",
            "ON (default): dusri apps ke upar bubble se kaam ho to " +
                "jawab bol kar sunaya jayega. Call Mode ki awaaz " +
                "hamesha chalti hai.",
            Prefs.popupVoice(this)) { Prefs.setPopupVoice(this, it) })
        card.addView(Ui.space(this, 14))
        card.addView(switchRow("Research mode default ON",
            "Har sawal se pehle online search + sources parh kar jawab.",
            Prefs.researchDefault(this)) { Prefs.setResearchDefault(this, it) })
        card.addView(Ui.space(this, 14))
        card.addView(switchRow("Upload default: Public",
            "Video/post upload karte waqt bina poochhe Public rakhoon. " +
            "OFF karo to Unlisted rakhoon ga. Title/description main khud likhta hoon.",
            Prefs.defaultVisibility(this) == "Public") {
            Prefs.setDefaultVisibility(this, if (it) "Public" else "Unlisted")
        })
        card.addView(Ui.space(this, 14))
        card.addView(switchRow("Upload audience: bachon ke liye (made for kids)",
            "Aam tor par OFF rakho. ON ho to har upload par \"made for kids\" chunoonga.",
            Prefs.madeForKids(this)) { Prefs.setMadeForKids(this, it) })
        card.addView(Ui.space(this, 14))
        val micState = if (Prefs.micEnabled(this)) "ON 🎙️" else "OFF 🔇"
        card.addView(Ui.text(this, "Bubble mic toggle: $micState", 15f, p.text, bold = true))
        card.addView(Ui.space(this, 4))
        card.addView(Ui.text(this,
            "Floating bubble ke corner par 🎙️ badge dabao to mic ON hota hai " +
            "(sun raha hoon), phir dabao to OFF — phir main bilkul nahi sunta. " +
            "\"Khamosh ho jao\" kehne se bhi band ho jata hai. " +
            "Bubble kabhi na sune to phone ki battery setting me Mahar AI ko " +
            "\"Unrestricted\" kar do — kuch phones background mic band kar " +
            "dete hain. " +
            "Wake word \"Mahar\" Features me ON karo to bina dabaye " +
            "jagta hoon — sach ye hai ke ye phone ka recognizer loop " +
            "hai, dedicated wake engine nahi: kabhi miss ho sakta hai " +
            "aur battery zyada lagti hai. Neeche sensitivity chuno.", 13f, p.muted))
        card.addView(Ui.space(this, 12))
        card.addView(Ui.text(this, "🗣️ Wake word sensitivity",
            15f, p.text, bold = true))
        card.addView(Ui.space(this, 4))
        card.addView(Ui.text(this,
            "Kam = ghalat jagna kam, miss zyada. Zyada = foran jagta " +
            "hai, kabhi ghalat bhi jag sakta hai.", 13f, p.muted))
        card.addView(Ui.space(this, 8))
        val sensRow = Ui.row(this)
        val sensLabels = listOf("Kam", "Darmiyana", "Zyada")
        fun renderSens() {
            sensRow.removeAllViews()
            sensLabels.forEachIndexed { i, label ->
                val chip = Ui.chip(this, p,
                    (if (Prefs.wakeSensitivity(this) == i) "● " else "") +
                        label)
                chip.setOnClickListener {
                    Prefs.setWakeSensitivity(this, i)
                    renderSens()
                    Toast.makeText(this,
                        "Wake sensitivity: $label", Toast.LENGTH_SHORT).show()
                }
                sensRow.addView(chip)
                sensRow.addView(Ui.hspace(this, 8))
            }
        }
        renderSens()
        card.addView(sensRow)
        card.addView(Ui.space(this, 16))
        // ---- Wake word card (v2.9): state + guide buttons + test ----
        card.addView(Ui.text(this, "🗣️ Wake word \"Hello Mahar\"",
            15f, p.text, bold = true))
        card.addView(Ui.space(this, 4))
        card.addView(Ui.text(this, WakeState.statusLine(this),
            13f, p.muted))
        card.addView(Ui.space(this, 4))
        card.addView(Ui.text(this,
            "Sach: screen OFF ya phone locked ho to Android har app " +
            "ko jagane se rokta hai — wake tab kaam karega jab screen " +
            "on/unlocked ho, ya unlock karte hi. Ye phone ka recognizer " +
            "loop hai, dedicated wake engine nahi: kabhi miss ho sakta " +
            "hai, battery zyada lagti hai.",
            13f, p.muted))
        card.addView(Ui.space(this, 10))
        val wakeOn = FeatureToggles.isOn(this, "wake_word")
        val wakeToggle = Ui.primaryButton(this, p,
            if (wakeOn) "⏹ Wake word band karo"
            else "▶️ Wake word ON karo")
        wakeToggle.setOnClickListener {
            FeatureToggles.setOn(this, "wake_word", !wakeOn)
            if (!wakeOn && !Perms.micOn(this)) {
                Perms.requestMic(this)
                Toast.makeText(this,
                    "🎙️ Pehle microphone permission Allow karo, " +
                    "phir \"Hello Mahar\" sunoon ga.",
                    Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this,
                    if (!wakeOn) "Wake word ON — \"Hello Mahar\" bolo."
                    else "Wake word band.",
                    Toast.LENGTH_LONG).show()
            }
            recreate()
        }
        card.addView(wakeToggle, Ui.lp())
        card.addView(Ui.space(this, 8))
        val wakeTest = Ui.ghostButton(this, p,
            "🧪 Test: wake simulate karo (Ji Rehan + mic)")
        wakeTest.setOnClickListener {
            if (!Perms.micOn(this)) {
                Perms.requestMic(this)
                Toast.makeText(this,
                    "🎙️ Mic permission nahi hai — pehle Allow karo.",
                    Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this,
                    "Wake simulate ho raha hai…",
                    Toast.LENGTH_SHORT).show()
                WakeWordService.simulate(this)
            }
        }
        card.addView(wakeTest, Ui.lp())
        card.addView(Ui.space(this, 8))
        val batteryBtn = Ui.ghostButton(this, p,
            if (WakeWordService.batteryUnrestricted(this))
                "🔋 Battery Unrestricted hai ✅"
            else "🔋 Battery Unrestricted karo (guide)")
        batteryBtn.setOnClickListener {
            WakeWordService.openBatteryGuide(this)
        }
        card.addView(batteryBtn, Ui.lp())
        if (!Perms.micOn(this)) {
            card.addView(Ui.space(this, 8))
            val micBtn = Ui.ghostButton(this, p,
                "🎙️ Microphone permission do")
            micBtn.setOnClickListener { Perms.requestMic(this) }
            card.addView(micBtn, Ui.lp())
        }
        card.addView(Ui.space(this, 16))
        card.addView(Ui.text(this, "🌸 Online neural Urdu awaaz (sab se achi)",
            15f, p.text, bold = true))
        card.addView(Ui.space(this, 4))
        card.addView(Ui.text(this,
            "Microsoft ki Uzma (aurat) aur Asad (mard) — Pakistani Urdu, " +
            "bilkul natural, yehi ab meri default awaaz hai. Sach ye hai: " +
            "online awaaz ke liye internet chahiye aur jo bolna hai wo " +
            "text Microsoft ki service ko jata hai. Internet na ho ya " +
            "service band ho to offline awaaz (Piper/Google) khud lag " +
            "jati hai — khamoshi nahi hogi. ▶ daba kar dono suno, jo " +
            "pasand aye wahi meri awaaz banegi.",
            13f, p.muted))
        card.addView(Ui.space(this, 6))
        card.addView(Ui.text(this,
            "Quality ka sach: Uzma/Asad free ur-PK me sab se behtar " +
            "hain (online, saaf 96k awaaz). Kokoro Hindi awaaz hai, " +
            "Urdu nahi. Piper offline Urdu hai lekin online jitni " +
            "natural nahi. Google phone par munhasir hai. Gemini " +
            "Urdu awaaz ke liye nahi hai, is liye wo voice option " +
            "me nahi. Har ▶ par wahi aik jumla sunega — muqabla " +
            "khud kar lo.",
            12f, p.muted))
        card.addView(Ui.space(this, 8))
        val onlineBox = Ui.col(this)
        card.addView(onlineBox)
        fun renderOnline() {
            onlineBox.removeAllViews()
            val choice = Prefs.voiceChoice(this)
            val options = listOf(
                "uzma" to "🌸 Uzma — aurat ki online Urdu awaaz (default)",
                "asad" to "🎙️ Asad — mard ki online Urdu awaaz",
                "kokoro" to "🎧 Kokoro — Hindi awaaz offline (Urdu nahi, " +
                    KokoroTts.SIZE_LABEL + " download)",
                "piper" to "📴 Piper — offline neural awaaz (neeche download)",
                "google" to "📱 Google — phone ki apni awaaz (offline)")
            for ((id, label) in options) {
                val row = Ui.row(this)
                val mark = if (choice == id) "✅ " else ""
                row.addView(Ui.text(this, mark + label, 14f, p.text,
                    bold = choice == id),
                    Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val play = Ui.text(this, "▶ Suno", 14f, p.accent, bold = true)
                play.setPadding(Ui.dp(this, 10), Ui.dp(this, 6),
                    Ui.dp(this, 4), Ui.dp(this, 6))
                play.setOnClickListener {
                    if (id == "kokoro" && !KokoroTts.isDownloaded(this)) {
                        play.text = "⬇ 0%"
                        KokoroTts.download(this,
                            onProgress = { pct ->
                                runOnUiThread {
                                    play.text = if (pct < 0) "Khul raha…"
                                        else "⬇ $pct%" } },
                            onDone = { ok, msg ->
                                runOnUiThread {
                                    Toast.makeText(this, msg,
                                        Toast.LENGTH_LONG).show()
                                    if (ok) {
                                        Prefs.setVoiceChoice(this,
                                            "kokoro")
                                        Voice.speak(this,
                                            Voice.PREVIEW_TEXT,
                                            force = true)
                                    }
                                    renderOnline()
                                } })
                        return@setOnClickListener
                    }
                    Prefs.setVoiceChoice(this, id)
                    Voice.stopSpeaking()
                    Voice.speak(this, Voice.PREVIEW_TEXT, force = true)
                    renderOnline()
                }
                row.addView(play)
                onlineBox.addView(row)
                onlineBox.addView(Ui.space(this, 6))
            }
            val status = Prefs.voiceStatus(this)
            if (status.isNotBlank()) {
                onlineBox.addView(Ui.text(this,
                    "Aakhri dafa chali: $status", 12f, p.muted))
                onlineBox.addView(Ui.space(this, 6))
            }
        }
        renderOnline()
        card.addView(Ui.space(this, 8))
        card.addView(Ui.text(this,
            "Agar online awaaz kabhi band ho jaye to apni Azure Speech " +
            "free key (mahine ke 5 lakh harf free) yahan lagao — phir " +
            "official raste se wahi Uzma/Asad chalegi. Key phone ke " +
            "andar encrypted rehti hai.",
            12f, p.muted))
        card.addView(Ui.space(this, 6))
        val azureKeyInput = EditText(this)
        azureKeyInput.hint = if (EdgeTts.hasAzureKey(this))
            "Azure key lagi hui hai (badalne ke liye nayi likho)"
            else "Azure Speech key (optional)"
        azureKeyInput.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_PASSWORD
        card.addView(azureKeyInput, Ui.lp())
        val azureRegionInput = EditText(this)
        azureRegionInput.hint = "Region (masalan eastus)"
        azureRegionInput.setText(Prefs.azureRegion(this))
        card.addView(azureRegionInput, Ui.lp())
        val azureSave = Ui.ghostButton(this, p, "Azure key save karo")
        azureSave.setOnClickListener {
            val key = azureKeyInput.text.toString().trim()
            if (key.isNotEmpty()) Prefs.setApiKey(this, "azure", key)
            Prefs.setAzureRegion(this, azureRegionInput.text.toString())
            Toast.makeText(this,
                if (EdgeTts.hasAzureKey(this)) "Azure key save ho gayi ✅"
                else "Pehle key likho.",
                Toast.LENGTH_SHORT).show()
            renderOnline()
        }
        card.addView(azureSave, Ui.lp())
        card.addView(Ui.space(this, 16))
        card.addView(Ui.text(this, "🗣️ Google awaazein (offline backup)",
            15f, p.text, bold = true))
        card.addView(Ui.space(this, 4))
        card.addView(Ui.text(this,
            "Phone ki Google Speech Services awaazein — internet na ho " +
            "to ye backup hai. Bolte hue \"ruko\" kaho ya bubble dabao " +
            "to main foran chup ho jata hoon.",
            13f, p.muted))
        val voiceBox = Ui.col(this)
        card.addView(Ui.space(this, 8))
        card.addView(voiceBox)
        voiceBox.addView(Ui.text(this, "Awazein dhoond raha hoon…", 13f, p.muted))
        Voice.availableVoices(this) { voices ->
            voiceBox.removeAllViews()
            if (voices.isEmpty()) {
                voiceBox.addView(Ui.text(this,
                    "Is phone par Urdu/English awaz nahi mili.", 13f, p.muted))
            }
            val saved = Prefs.ttsVoiceName(this)
            for (v in voices) {
                val row = Ui.row(this)
                val mark = if (v.name == saved) "✅ " else ""
                row.addView(Ui.text(this, mark + v.label, 13f, p.text),
                    Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val play = Ui.text(this, "▶ Suno", 14f, p.accent, bold = true)
                play.setPadding(Ui.dp(this, 10), Ui.dp(this, 6),
                    Ui.dp(this, 4), Ui.dp(this, 6))
                play.setOnClickListener {
                    Voice.previewVoice(this, v.name)
                    Toast.makeText(this, "Ye awaz yaad kar li ✅",
                        Toast.LENGTH_SHORT).show()
                }
                row.addView(play)
                voiceBox.addView(row)
                voiceBox.addView(Ui.space(this, 6))
            }
            if (voices.none { it.localeTag.lowercase().startsWith("ur") }) {
                voiceBox.addView(Ui.space(this, 6))
                voiceBox.addView(Ui.text(this,
                    "Urdu awaz is phone par nahi hai. Neeche wale button se " +
                    "phone ki TTS settings kholo, wahan Urdu voice download " +
                    "karo (free hai). Tab tak Roman Urdu English awaz me " +
                    "parhoon ga.", 13f, p.muted))
                voiceBox.addView(Ui.space(this, 8))
                val dl = Ui.ghostButton(this, p, "⬇ Urdu awaz download karo")
                dl.setOnClickListener {
                    try {
                        startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                    } catch (e: Exception) {
                        try {
                            startActivity(Intent(
                                android.provider.Settings.ACTION_SETTINGS))
                        } catch (e2: Exception) {
                            Toast.makeText(this, "Settings nahi khuli.",
                                Toast.LENGTH_LONG).show()
                        }
                    }
                }
                voiceBox.addView(dl, Ui.lp())
            }
        }
        card.addView(Ui.space(this, 14))
        card.addView(Ui.text(this, "Bolne ki raftaar", 15f, p.text, bold = true))
        val rateBar = SeekBar(this)
        rateBar.max = 60
        rateBar.progress = ((Prefs.ttsRate(this) - 0.7f) * 100).toInt()
        rateBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int,
                                               fromUser: Boolean) {
                    if (fromUser) Voice.setRate(this@SettingsActivity,
                        0.7f + progress / 100f)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) { }
                override fun onStopTrackingTouch(bar: SeekBar?) {
                    // Manual preview force — in-app text-only rule
                    // auto jawabon par hai, is preview par nahi
                    Voice.speak(this@SettingsActivity,
                        Voice.PREVIEW_TEXT, force = true)
                }
            })
        card.addView(rateBar)
        card.addView(Ui.text(this, "Dheere ← → Tez (default 0.97 sab se natural hai)",
            12f, p.muted))
        card.addView(Ui.space(this, 12))
        card.addView(Ui.text(this, "Awaaz ki unchai (pitch)", 15f, p.text,
            bold = true))
        val pitchBar = SeekBar(this)
        pitchBar.max = 70
        pitchBar.progress = ((Prefs.ttsPitch(this) - 0.7f) * 100).toInt()
        pitchBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int,
                                               fromUser: Boolean) {
                    if (fromUser) Voice.setPitch(this@SettingsActivity,
                        0.7f + progress / 100f)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) { }
                override fun onStopTrackingTouch(bar: SeekBar?) {
                    Voice.speak(this@SettingsActivity,
                        Voice.PREVIEW_TEXT, force = true)
                }
            })
        card.addView(pitchBar)
        card.addView(Ui.text(this,
            "Neeche ← → Unchi (default asal awaaz; Google/online par " +
            "asar, Piper/Kokoro apni asal unchai par rehte hain)", 12f, p.muted))
        card.addView(Ui.space(this, 16))
        card.addView(Ui.text(this, "🌸 Neural awaazein (Piper, offline)",
            15f, p.text, bold = true))
        card.addView(Ui.space(this, 4))
        card.addView(Ui.text(this,
            "Insaan jaisi natural awaazein. Jo pasand aye download karo " +
            "(aik dafa, phir bina internet), ▶ se suno, ✅ wali meri " +
            "default awaaz banegi. Numbers aur waqt bhi alfaaz me " +
            "parhoon ga, jumlon me natural waqfa hoga.",
            13f, p.muted))
        card.addView(Ui.space(this, 8))
        val piperBox = Ui.col(this)
        card.addView(piperBox)
        fun renderPiper() {
            piperBox.removeAllViews()
            for (pack in PiperTts.PACKS) {
                val downloaded = PiperTts.isDownloaded(this, pack.id)
                val chosen = Prefs.piperVoice(this) == pack.id && downloaded
                val mark = if (chosen) "✅ " else ""
                piperBox.addView(Ui.text(this, mark + pack.label, 14f,
                    p.text, bold = true))
                piperBox.addView(Ui.text(this,
                    pack.desc + " Download: " + pack.sizeLabel, 12f, p.muted))
                piperBox.addView(Ui.space(this, 6))
                if (downloaded) {
                    val row = Ui.row(this)
                    val preview = Ui.ghostButton(this, p, "▶ Suno")
                    preview.setOnClickListener {
                        Prefs.setPiperVoice(this, pack.id)
                        Prefs.setPiperDefault(this, true)
                        Prefs.setVoiceChoice(this, "piper")
                        Voice.stopSpeaking()
                        Voice.speak(this, Voice.PREVIEW_TEXT,
                            force = true)
                        renderPiper()
                    }
                    row.addView(preview, Ui.lp(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    val del = Ui.ghostButton(this, p, "🗑 Delete")
                    del.setTextColor(p.danger)
                    del.setOnClickListener {
                        PiperTts.deletePack(this, pack.id)
                        Toast.makeText(this, "Awaaz delete ho gayi.",
                            Toast.LENGTH_SHORT).show()
                        renderPiper()
                    }
                    row.addView(del, Ui.lp(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    piperBox.addView(row)
                } else {
                    val dl = Ui.primaryButton(this, p,
                        "⬇ Download karo (" + pack.sizeLabel + ")")
                    dl.setOnClickListener {
                        dl.isEnabled = false
                        dl.text = "Download ho raha hai… 0%"
                        PiperTts.downloadPack(this, pack.id,
                            onProgress = { pct ->
                                runOnUiThread {
                                    dl.text = if (pct < 0)
                                        "Files tayyar ho rahi hain… sabar"
                                    else "Download ho raha hai… $pct%"
                                }
                            },
                            onDone = { ok, msg ->
                                runOnUiThread {
                                    Toast.makeText(this, msg,
                                        Toast.LENGTH_LONG).show()
                                    if (ok) Voice.speak(this,
                                        Voice.PREVIEW_TEXT,
                                        force = true)
                                    renderPiper()
                                }
                            })
                    }
                    piperBox.addView(dl, Ui.lp())
                }
                piperBox.addView(Ui.space(this, 14))
            }
        }
        renderPiper()
        root.addView(card)
    }

    private fun switchRow(title: String, desc: String, initial: Boolean,
                          onChange: (Boolean) -> Unit): LinearLayout {
        val row = Ui.row(this)
        val texts = Ui.col(this)
        texts.addView(Ui.text(this, title, 15f, p.text, bold = true))
        texts.addView(Ui.text(this, desc, 13f, p.muted))
        row.addView(texts, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(this)
        sw.isChecked = initial
        sw.setOnCheckedChangeListener { _, checked -> onChange(checked) }
        row.addView(sw)
        return row
    }

    // ---------- Memory ----------
    private fun memorySection() {
        sectionTitle("🧠 Yaad (Memory)")
        val card = Ui.card(this, p)
        val count = Prefs.memories(this).size
        card.addView(Ui.text(this,
            if (count == 0) "Abhi kuch yaad nahi hai."
            else "$count baatein yaad hain.", 15f, p.text))
        card.addView(Ui.space(this, 10))
        val btn = Ui.ghostButton(this, p, "Yaad dekho / badlo")
        btn.setOnClickListener {
            startActivity(Intent(this, MemoryActivity::class.java))
        }
        card.addView(btn, Ui.lp())
        root.addView(card)
    }

    // ---------- Seekhi hui baatein (self-learning) ----------
    private fun lessonsSection() {
        sectionTitle("🎓 Seekhi hui baatein")
        val card = Ui.card(this, p)
        card.addView(Ui.text(this,
            "Jo kaam aik dafa kamyab ho jaye, us ka tareeqa main khud seekh " +
            "leta hoon (\"seekho\" kehna nahi parta) — agli dafa wahi ya " +
            "milta-julta hukum do ge to wahi tareeqa seedha, jaldi chalega. Tum correction do (\"nahi, pehle X dabao\") to wo " +
            "bhi seekh leta hoon. Ye sab sirf is phone par rehta hai.",
            13f, p.muted))
        val learned = Lessons.learned(this)
        val lessons = Lessons.lessons(this)
        if (learned.isEmpty() && lessons.isEmpty()) {
            card.addView(Ui.space(this, 10))
            card.addView(Ui.text(this, "Abhi kuch nahi seekha. Koi kaam karwao, " +
                "phir yahan nazar ayega.", 14f, p.muted))
        }
        for (l in learned) {
            card.addView(Ui.space(this, 12))
            val row = Ui.row(this)
            row.addView(Ui.text(this, "✅ " + l.command, 14f, p.text),
                Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val del = Ui.text(this, "🗑", 16f, p.danger)
            del.setPadding(Ui.dp(this, 10), 0, 0, 0)
            del.setOnClickListener {
                Lessons.deleteLearned(this, l.key)
                Toast.makeText(this, "Seekha tareeqa delete ho gaya.",
                    Toast.LENGTH_SHORT).show()
                recreate()
            }
            row.addView(del)
            card.addView(row)
            val secs = if (l.durationMs > 0)
                " · aakhri dafa ${l.durationMs / 1000}s" else ""
            val appTxt = if (l.app.isNotBlank()) " · ${l.app}" else ""
            card.addView(Ui.text(this,
                "   v${l.version} · ${l.runs} dafa chala · " +
                "✅ ${l.successes} · ❌ ${l.failures}$secs$appTxt",
                12f, p.muted))
        }
        for (lesson in lessons) {
            card.addView(Ui.space(this, 12))
            val row = Ui.row(this)
            row.addView(Ui.text(this, "🧠 " + lesson, 14f, p.text),
                Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val del = Ui.text(this, "🗑", 16f, p.danger)
            del.setPadding(Ui.dp(this, 10), 0, 0, 0)
            del.setOnClickListener {
                Lessons.deleteLesson(this, lesson)
                Toast.makeText(this, "Lesson delete ho gaya.",
                    Toast.LENGTH_SHORT).show()
                recreate()
            }
            row.addView(del)
            card.addView(row)
        }
        card.addView(Ui.space(this, 14))
        val games = Ui.ghostButton(this, p, "🎮 Offline games khelo")
        games.setOnClickListener { Offline.openGames(this) }
        card.addView(games, Ui.lp())
        root.addView(card)
    }

    // ---------- Chats ----------
    private fun chatsSection() {
        sectionTitle("💬 Chats")
        val card = Ui.card(this, p)
        val count = Prefs.loadChats(this).size
        card.addView(Ui.text(this, "$count chats saved hain. Har chat ki apni " +
            "history hai — ☰ button se switch karo.", 14f, p.muted))
        card.addView(Ui.space(this, 12))
        val delAll = Ui.ghostButton(this, p, "🗑 Saari chats delete karo")
        delAll.setTextColor(p.danger)
        delAll.setOnClickListener {
            android.app.AlertDialog.Builder(this)
                .setTitle("Saari chats delete karoon?")
                .setMessage("Saari chats hamesha ke liye delete ho jayengi. " +
                    "Wapas nahi ayengi.")
                .setPositiveButton("Delete karo") { _, _ ->
                    Prefs.saveChats(this, emptyList())
                    Toast.makeText(this, "Saari chats delete ho gayin.",
                        Toast.LENGTH_SHORT).show()
                    recreate()
                }
                .setNegativeButton("Nahi", null)
                .show()
        }
        card.addView(delAll, Ui.lp())
        root.addView(card)
    }

    // ---------- Permissions (khamosh status card — nag nahi) ----------
    private fun permissionsSection() {
        sectionTitle("🛡️ Permissions")
        val card = Ui.card(this, p)
        card.addView(Ui.text(this,
            "Ye sirf pehli dafa mangi jati hain. Koi band ho jaye to yahan se on kar lo.",
            13f, p.muted))
        card.addView(Ui.space(this, 12))
        card.addView(Ui.text(this,
            "App Control on karte hue \"Restricted setting\" aye to neeche wali " +
            "row dabao — Roman Urdu steps aur direct buttons milenge " +
            "(App Info > ⋮ > Allow restricted settings).",
            13f, p.muted))
        card.addView(Ui.space(this, 4))
        card.addView(permRow("accessibility", "📱 App Control (Accessibility)") {
            Perms.showAccessibilityGuide(this)
        })
        card.addView(permRow("overlay", "🫧 Floating Bar (Overlay)") {
            Perms.openOverlaySettings(this)
        })
        card.addView(permRow("mic", "🎤 Microphone") { Perms.requestMic(this) })
        card.addView(permRow("notif", "🔔 Notifications") { Perms.requestNotif(this) })
        root.addView(card)
    }

    private fun permRow(id: String, title: String, action: () -> Unit): LinearLayout {
        val row = Ui.row(this)
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8))
        row.addView(Ui.text(this, title, 15f, p.text),
            Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val status = Ui.text(this, "…", 13f, p.muted, bold = true)
        permStatus[id] = status
        row.addView(status)
        row.setOnClickListener { action() }
        return row
    }

    private fun refreshPerms() {
        fun set(id: String, on: Boolean) {
            permStatus[id]?.let {
                it.text = if (on) "ON ✅" else "OFF ›"
                it.setTextColor(if (on) p.ok else p.muted)
            }
        }
        set("accessibility", Perms.accessibilityOn())
        set("overlay", Perms.overlayOn(this))
        set("mic", Perms.micOn(this))
        set("notif", Perms.notifOn(this))
    }

    // ---------- Allowlist ----------
    private fun allowlistSection() {
        sectionTitle("📱 Apps — konsi apps chala sakta hoon")
        val card = Ui.card(this, p)
        card.addView(Ui.text(this,
            "Saari apps khuli hain — hukum do ge to khud kholoon ga, " +
            "baar baar ijazat nahi mangoon ga. Jis app ko rokna hai us ka " +
            "tick hata do, sirf wahi band rahegi.", 13f, p.muted))
        card.addView(Ui.space(this, 12))
        allowSearch = EditText(this)
        allowSearch!!.hint = "App dhoondo…"
        allowSearch!!.setHintTextColor(p.muted)
        allowSearch!!.setTextColor(p.text)
        allowSearch!!.textSize = 15f
        allowSearch!!.background = Ui.rounded(p.surface2, 14f, this, p.border, 1)
        allowSearch!!.setPadding(Ui.dp(this, 14), Ui.dp(this, 10),
            Ui.dp(this, 14), Ui.dp(this, 10))
        allowSearch!!.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                renderAllowlist(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: android.text.Editable?) { }
        })
        card.addView(allowSearch, Ui.lp())
        card.addView(Ui.space(this, 10))
        allowBox = Ui.col(this)
        val skeleton = SkeletonView(this, p.surface2, p.surface)
        allowBox!!.addView(skeleton,
            Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 120)))
        card.addView(allowBox)
        root.addView(card)
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(intent, 0)
                .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
                .filter { it.second != packageName }
                .distinctBy { it.second }
                .sortedWith(compareByDescending<Pair<String, String>> {
                    Prefs.isAllowed(this, it.second)
                }.thenBy { it.first.lowercase() })
            allApps = apps
            runOnUiThread { renderAllowlist("") }
        }.start()
    }

    private fun renderAllowlist(query: String) {
        val box = allowBox ?: return
        box.removeAllViews()
        val q = query.lowercase().trim()
        val filtered = allApps.filter { q.isEmpty() || it.first.lowercase().contains(q) }
            .take(80)
        if (filtered.isEmpty()) {
            box.addView(Ui.text(this, "Koi app nahi mili.", 14f, p.muted))
            return
        }
        for ((label, pkg) in filtered) {
            val row = Ui.row(this)
            row.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5))
            row.addView(Ui.text(this, label, 15f, p.text),
                Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val check = CheckBox(this)
            check.isChecked = Prefs.isAllowed(this, pkg)
            check.setOnCheckedChangeListener { _, checked ->
                Prefs.setBlocked(this, pkg, !checked)
            }
            row.addView(check)
            box.addView(row)
        }
        if (allApps.size > filtered.size && q.isEmpty()) {
            box.addView(Ui.text(this,
                "…aur apps ke liye upar search karo (${allApps.size} apps mili).",
                12f, p.muted))
        }
    }

    // ---------- About ----------
    private fun aboutSection() {
        sectionTitle("ℹ️ About")
        val card = Ui.card(this, p)
        val head = Ui.row(this)
        head.addView(MascotView(this),
            LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)))
        val texts = Ui.col(this)
        texts.addView(Ui.text(this, "Mahar AI " + BuildConfig.VERSION_NAME, 17f, p.text, bold = true))
        texts.addView(Ui.text(this,
            "Tumhara apna Android assistant — Mahar Browser + app control + voice.",
            13f, p.muted))
        val tlp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        tlp.leftMargin = Ui.dp(this, 12)
        head.addView(texts, tlp)
        card.addView(head)
        card.addView(Ui.space(this, 14))
        val update = Ui.ghostButton(this, p, "Update check karo (GitHub)")
        update.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/freerewards443-sys/mahar-os/releases")))
            } catch (e: Exception) {
                Toast.makeText(this, "Browser nahi khula.", Toast.LENGTH_SHORT).show()
            }
        }
        card.addView(update, Ui.lp())
        card.addView(Ui.space(this, 12))
        card.addView(Ui.text(this,
            "Credits: Neural awaazein Piper (Aegis female Urdu — " +
            "mahwizzzz, Fasih male Urdu, Jenny English) + sherpa-onnx, " +
            "MIT license. OCR: ML Kit. Harness patterns in open-source " +
            "projects se seekhe gaye (code copy nahi, apna likha hai): " +
            "droidrun/mobilerun (MIT), droidrun/mobile-harness (MIT), " +
            "Aelindra/mobile-agent-harness, Tencent AppAgent (MIT), " +
            "joungminsung/OpenPhoneUse (MIT — numbered elements, " +
            "check-then-act, risk labels, tainted-text rule), " +
            "dipeshkrydv/antigem_plugins facebook-automation (MIT — " +
            "FB login gatekeeper, SEO studio, duplicate guard), " +
            "Jarvis ideas: AnaaySampat/jarvis (MIT), " +
            "patil-shubham-dev/Jarvis-Ai (MIT) — sirf ideas, code copy nahi. " +
            LiveSession.CREDIT + " " + LiveSession.HONEST_LABEL + " " +
            "Muse ki asal awaaz app me nahi hai.",
            12f, p.muted))
        root.addView(card)
    }
}
