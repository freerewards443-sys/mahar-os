package os.mahar.ai

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Pehla start: SAB SE PEHLE API key, phir permissions.
 * Key test live hota hai; save encrypted (Keystore) hoti hai.
 */
class OnboardingActivity : Activity() {
    private lateinit var p: Ui.Palette
    private var provider = "gemini"
    private lateinit var keyInput: EditText
    private lateinit var statusText: TextView
    private lateinit var testBtn: Button
    private val tabViews = HashMap<String, TextView>()
    private var step2Root: LinearLayout? = null
    private val permStatusViews = HashMap<String, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        Ui.applyWindow(this, p)
        provider = Prefs.primaryProvider(this)
        showStep1()
    }

    override fun onResume() {
        super.onResume()
        refreshPermStatus()
    }

    private fun scrollRoot(): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(p.bg)
        val root = Ui.col(this)
        root.setPadding(Ui.dp(this, 22), Ui.dp(this, 28), Ui.dp(this, 22), Ui.dp(this, 28))
        scroll.addView(root)
        return scroll to root
    }

    private fun header(root: LinearLayout, title: String, sub: String) {
        val mascot = MascotView(this)
        val mlp = LinearLayout.LayoutParams(Ui.dp(this, 120), Ui.dp(this, 120))
        mlp.gravity = Gravity.CENTER_HORIZONTAL
        root.addView(mascot, mlp)
        root.addView(Ui.space(this, 12))
        val t = Ui.text(this, title, 28f, p.text, bold = true)
        t.gravity = Gravity.CENTER
        root.addView(t)
        root.addView(Ui.space(this, 6))
        val s = Ui.text(this, sub, 15f, p.muted)
        s.gravity = Gravity.CENTER
        root.addView(s)
        root.addView(Ui.space(this, 24))
    }

    private fun showStep1() {
        val (scroll, root) = scrollRoot()
        header(root, "Assalam-o-Alaikum!\nMain Mahar AI hoon",
            "Mera dimaag online hai aur tumhari apni free API key se chalta hai. " +
            "Pehle key lagao — 1 minute lagega, card nahi chahiye.")

        // Provider tabs
        val tabs = Ui.row(this)
        tabs.background = Ui.rounded(p.surface2, 16f, this)
        tabs.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4))
        for (id in Prefs.PROVIDERS) {
            val tab = Ui.text(this, Prefs.providerName(id), 15f, p.text, bold = true)
            tab.gravity = Gravity.CENTER
            tab.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10))
            tab.setOnClickListener { selectProvider(id) }
            tabViews[id] = tab
            tabs.addView(tab, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(tabs)
        root.addView(Ui.space(this, 16))

        val getKey = Ui.ghostButton(this, p, "🔑  Free key hasil karo")
        getKey.setOnClickListener {
            startActivity(Intent(this, KeyWebActivity::class.java)
                .putExtra("provider", provider))
        }
        root.addView(getKey, Ui.lp())
        root.addView(Ui.space(this, 8))
        val hint = Ui.text(this,
            "Button dabao → login karo → Create API key → key copy kar ke neeche paste karo. " +
            "Key sirf tumhare mobile mein encrypted mehfooz rahegi, kahin bheji nahi jayegi.",
            13f, p.muted)
        root.addView(hint)
        root.addView(Ui.space(this, 16))

        keyInput = EditText(this)
        keyInput.hint = "API key yahan paste karo"
        keyInput.setHintTextColor(p.muted)
        keyInput.setTextColor(p.text)
        keyInput.textSize = 15f
        keyInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        keyInput.background = Ui.rounded(p.surface, 16f, this, p.border, 1)
        keyInput.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14))
        root.addView(keyInput, Ui.lp())
        root.addView(Ui.space(this, 14))

        testBtn = Ui.primaryButton(this, p, "Key test karo aur shuru karo  →")
        testBtn.setOnClickListener { testAndSave() }
        root.addView(testBtn, Ui.lp())
        root.addView(Ui.space(this, 10))

        statusText = Ui.text(this, "", 14f, p.muted)
        statusText.gravity = Gravity.CENTER
        root.addView(statusText)
        root.addView(Ui.space(this, 18))

        val skip = Ui.text(this, "Abhi skip karo, baad mein Settings se laga loon ga", 14f, p.muted)
        skip.gravity = Gravity.CENTER
        skip.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8))
        skip.setOnClickListener { showStep2() }
        root.addView(skip)

        setContentView(scroll)
        selectProvider(provider)
    }

    private fun selectProvider(id: String) {
        provider = id
        for ((k, v) in tabViews) {
            if (k == id) {
                v.background = Ui.rounded(p.accent, 12f, this)
                v.setTextColor(p.onAccent)
            } else {
                v.background = null
                v.setTextColor(p.muted)
            }
        }
        if (::keyInput.isInitialized) {
            val existing = Prefs.maskedKey(this, id)
            keyInput.hint = if (existing.isNotEmpty())
                "Key lagi hui hai ($existing) — nayi paste karo to badal jayegi"
            else "API key yahan paste karo"
        }
    }

    private fun testAndSave() {
        val key = keyInput.text.toString().trim()
        if (key.isEmpty() && Prefs.apiKey(this, provider).isEmpty()) {
            statusText.text = "Pehle key paste karo, ya upar se free key hasil karo."
            statusText.setTextColor(p.danger)
            return
        }
        testBtn.isEnabled = false
        testBtn.text = "Test ho raha hai…"
        statusText.text = Prefs.providerName(provider) + " se rabta kar raha hoon…"
        statusText.setTextColor(p.muted)
        val useKey = key.ifEmpty { Prefs.apiKey(this, provider) }
        val model = Prefs.model(this, provider)
        Thread {
            try {
                AiEngine.testKey(provider, useKey, model)
                runOnUiThread {
                    if (key.isNotEmpty() && !Prefs.setApiKey(this, provider, key)) {
                        testBtn.isEnabled = true
                        testBtn.text = "Key test karo aur shuru karo  →"
                        statusText.text = "Key save nahi ho saki — dobara try karo."
                        statusText.setTextColor(p.danger)
                        return@runOnUiThread
                    }
                    Prefs.setPrimaryProvider(this, provider)
                    // Key lag gayi = onboarding mukammal; app band kar ke
                    // dobara kholo to key phir nahi mangi jayegi.
                    Prefs.setOnboarded(this)
                    Toast.makeText(this, "Key theek hai! ✅", Toast.LENGTH_SHORT).show()
                    showStep2()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    testBtn.isEnabled = true
                    testBtn.text = "Key test karo aur shuru karo  →"
                    statusText.text = (e as? AiEngine.AiError)?.urdu ?: "Test fail ho gaya. Internet check kar ke dobara try karo."
                    statusText.setTextColor(p.danger)
                }
            }
        }.start()
    }

    private fun showStep2() {
        val (scroll, root) = scrollRoot()
        step2Root = root
        header(root, "Ab mujhe haath do",
            "Ye permissions do ge to main tumhari apps bhi chala sakoon ga. " +
            "Har permission tumhari marzi hai — baad mein bhi de sakte ho.")

        root.addView(permCard("accessibility", "📱  App Control (Accessibility)",
            "WhatsApp, YouTube waghera chalane ke liye. Sirf allowlist wali apps, " +
            "bhejne se pehle tum se poochhoon ga. \"Restricted setting\" aye to " +
            "dabane par steps milenge.") { Perms.showAccessibilityGuide(this) })
        root.addView(Ui.space(this, 12))
        root.addView(permCard("overlay", "🫧  Floating Bar (dusri apps ke upar)",
            "Jab main dusri app chala raha hoon, chhoti patti se tum mujhe dekh " +
            "aur rok sakte ho.") { Perms.openOverlaySettings(this) })
        root.addView(Ui.space(this, 12))
        root.addView(permCard("mic", "🎤  Microphone (voice)",
            "Bol kar hukum dene ke liye.") { Perms.requestMic(this) })
        root.addView(Ui.space(this, 12))
        root.addView(permCard("notif", "🔔  Notifications",
            "Kaam mukammal ho to khabar dene ke liye.") { Perms.requestNotif(this) })
        root.addView(Ui.space(this, 20))

        val nameLabel = Ui.text(this, "Tumhein kis naam se bulaoon? (optional)", 14f, p.muted)
        root.addView(nameLabel)
        root.addView(Ui.space(this, 6))
        val nameInput = EditText(this)
        nameInput.hint = "Tumhara naam"
        nameInput.setHintTextColor(p.muted)
        nameInput.setTextColor(p.text)
        nameInput.textSize = 16f
        nameInput.setText(Prefs.userName(this))
        nameInput.background = Ui.rounded(p.surface, 16f, this, p.border, 1)
        nameInput.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
        root.addView(nameInput, Ui.lp())
        root.addView(Ui.space(this, 22))

        val start = Ui.primaryButton(this, p, "Mahar AI shuru karo  🚀")
        start.setOnClickListener {
            Prefs.setUserName(this, nameInput.text.toString())
            Prefs.setOnboarded(this)
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
        root.addView(start, Ui.lp())
        setContentView(scroll)
        refreshPermStatus()
    }

    private fun permCard(id: String, title: String, desc: String,
                         action: () -> Unit): LinearLayout {
        val card = Ui.card(this, p)
        val row = Ui.row(this)
        val texts = Ui.col(this)
        texts.addView(Ui.text(this, title, 16f, p.text, bold = true))
        texts.addView(Ui.space(this, 4))
        texts.addView(Ui.text(this, desc, 13f, p.muted))
        row.addView(texts, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val status = Ui.text(this, "…", 13f, p.muted, bold = true)
        permStatusViews[id] = status
        row.addView(status)
        card.addView(row)
        card.setOnClickListener { action() }
        return card
    }

    private fun refreshPermStatus() {
        if (permStatusViews.isEmpty()) return
        fun set(id: String, on: Boolean) {
            permStatusViews[id]?.let {
                it.text = if (on) "ON ✅" else "OFF ›"
                it.setTextColor(if (on) p.ok else p.muted)
            }
        }
        set("accessibility", Perms.accessibilityOn())
        set("overlay", Perms.overlayOn(this))
        set("mic", Perms.micOn(this))
        set("notif", Perms.notifOn(this))
    }
}
