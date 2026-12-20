package os.mahar.ai

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Mahar AI ki main screen: Muse jaisi chat + Mahar Browser live preview
 * (upar browser, neeche chat/steps) + agent tool loop + voice.
 */
class MainActivity : Activity() {
    private lateinit var p: Ui.Palette
    private val main = Handler(Looper.getMainLooper())
    private var chats = mutableListOf<Prefs.Chat>()
    private var current: Prefs.Chat? = null
    private lateinit var chatBox: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var input: EditText
    private lateinit var sendBtn: TextView
    private lateinit var micBtn: TextView
    private lateinit var speakerBtn: TextView
    private lateinit var researchChip: TextView
    private lateinit var offlineChip: TextView
    private lateinit var dataChip: TextView
    private lateinit var queueChip: TextView
    private var executingQueuedId: Long = -1L
    private var netCallback: android.net.ConnectivityManager.NetworkCallback? = null
    // v2.6: net callback debounce/guard + queue prompt aik hi dafa
    private val netGuard = NetGuard()
    private var netRunnable: Runnable? = null
    private val promptedQueueIds = mutableSetOf<Long>()
    @Volatile private var drainingQueue = false
    // v2.6 voice flow: suna hua partial + box ka pehla text
    private var voiceState = VoiceFlow.State.IDLE
    private var heardPartial = ""
    private var voiceBaseText = ""
    private var lastSharedFileKey = ""
    private var agentListener: ((AgentState.Snapshot) -> Unit)? = null
    private var researchOn = false
    @Volatile private var busy = false
    private var typingRow: View? = null
    private var lastUserText = ""
    // Tainted rule: pichla tool result bahar ki text tha (web/screen)
    private var lastResultTainted = false
    // Seekha tareeqa replay ho raha hai: waits chhote (kaam jaldi ho)
    private var replayingLearned = false
    // Duplicate guard ke liye aakhri likha caption
    private var lastTypedText = ""
    private var lastErrorText = ""
    private var lastErrorAt = 0L
    private var themeSnapshot = ""

    // Browser panel
    private lateinit var browserPanel: LinearLayout
    private lateinit var web: WebView
    private lateinit var addrInput: EditText
    private lateinit var stepText: TextView
    private lateinit var browserProgress: ProgressBar
    @Volatile private var pageLatch: CountDownLatch? = null
    // v1.3: drawer + framed browser
    private lateinit var rootFrame: FrameLayout
    private lateinit var contentCol: LinearLayout
    private lateinit var headerView: LinearLayout
    private lateinit var chipRowView: LinearLayout
    private lateinit var composerWrapView: FrameLayout
    private lateinit var browserStrip: TextView
    private lateinit var browserDivider: View
    private var drawerOverlay: FrameLayout? = null
    private var browserFullscreen = false
    private var browserHeightDp = 360
    // v1.6 full-window browser
    private var desktopMode = false
    private var takeoverMode = false
    private val browserTabs = mutableListOf<String>()
    private var currentTab = 0
    private lateinit var tabBtn: TextView
    private lateinit var clickRing: View
    private lateinit var webFrame: FrameLayout
    private lateinit var callChip: TextView
    private lateinit var liveChip: TextView
    private var liveListener: ((LiveSessionStatus.Snapshot) -> Unit)? = null
    // v1.7: slim status line (steps jawab ko nahi dabate)
    private lateinit var statusLine: TextView
    private lateinit var accBanner: TextView
    private lateinit var chipScrollView: android.widget.HorizontalScrollView
    private val stepHistory = mutableListOf<String>()
    // v1.6 attachments + features
    private val pendingAtts = mutableListOf<Attachments.Att>()
    private lateinit var attachRow: LinearLayout
    private lateinit var attachBtn: TextView
    private var cameraUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        Ui.applyWindow(this, p)
        themeSnapshot = Prefs.themeMode(this) + Prefs.accent(this)
        researchOn = try { Prefs.researchDefault(this) } catch (e: Exception) { false }
        try { Voice.initTts(this) } catch (e: Exception) { }
        buildUi()
        try { loadChatsWithSkeleton() } catch (e: Exception) { }
        registerHandlers()
        intent?.getStringExtra("voice_cmd")?.let { cmd ->
            main.postDelayed({ sendMessage(cmd) }, 700)
        }
        if (intent?.getBooleanExtra("live_start", false) == true)
            main.postDelayed({ startLiveSession() }, 700)
        if (intent?.getBooleanExtra("mic_guide", false) == true)
            main.postDelayed({ micGuide() }, 700)
        if (intent?.getBooleanExtra("wake_listen", false) == true)
            main.postDelayed({ wakeListen() }, 900)
        handleAttach(intent)
        handleIncomingIntent(intent)
        if (intent?.getBooleanExtra("show_bubble", false) == true) {
            OverlayService.show(this)
        }
        // v2.2: net aate hi offline queue khud chale
        registerNetCallback()
        main.postDelayed({ drainQueue() }, 2000)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent?.getStringExtra("voice_cmd")?.let { sendMessage(it) }
        if (intent?.getBooleanExtra("live_start", false) == true)
            startLiveSession()
        if (intent?.getBooleanExtra("mic_guide", false) == true)
            micGuide()
        if (intent?.getBooleanExtra("wake_listen", false) == true)
            main.postDelayed({ wakeListen() }, 600)
        if (intent?.getBooleanExtra("open_browser", false) == true)
            showBrowserPanel(true)
        handleAttach(intent)
        handleIncomingIntent(intent)
        if (intent?.getBooleanExtra("show_bubble", false) == true) {
            OverlayService.show(this)
        }
    }

    override fun onResume() {
        super.onResume()
        OverlayService.setOwnAppForeground(true)
        // Single source se sync: background me jo badla, UI taaza karo
        val snap = AgentState.snapshot()
        if (::stepText.isInitialized && snap.status.isNotBlank())
            stepText.text = snap.status
        if (::sendBtn.isInitialized)
            sendBtn.text = if (snap.running) "■" else "➤"
        val listener: (AgentState.Snapshot) -> Unit = { s ->
            runOnUiThread {
                if (!isFinishing && ::stepText.isInitialized &&
                    s.status.isNotBlank()) stepText.text = s.status
            }
        }
        agentListener = listener
        AgentState.addListener(listener)
        if (::micBtn.isInitialized) updateMicIcon()
        updateOfflineChip()
        if (::accBanner.isInitialized) updateAccBanner()
        updateSpeakerIcon()
        if (::callChip.isInitialized) updateCallChip()
        updateLiveChip()
        val ll: (LiveSessionStatus.Snapshot) -> Unit = {
            runOnUiThread { if (!isFinishing) updateLiveChip() }
        }
        liveListener = ll
        LiveSessionStatus.addListener(ll)
        updateDataChip(); updateQueueChip()
        main.postDelayed({ drainQueue() }, 800)
        // Wapsi par call report (boli + notification)
        try { CallMode.announcePendingReports(this) } catch (e: Exception) { }
        // Wake word state sync: toggle ON ho to service zinda rakho
        try { WakeWordService.sync(this) } catch (e: Exception) { }
        // Mic ON chhoda tha aur bubble nahi hai to chat me hi sunna jaari rakho
        if (Prefs.micEnabled(this) && Perms.micOn(this) && !busy &&
            !OverlayService.isShowing()) {
            main.postDelayed({ if (!busy) listenChat() }, 600)
        }
        val now = Prefs.themeMode(this) + Prefs.accent(this)
        if (themeSnapshot.isNotEmpty() && now != themeSnapshot) {
            themeSnapshot = now
            recreate()
        }
    }

    override fun onPause() {
        super.onPause()
        OverlayService.setOwnAppForeground(false)
        agentListener?.let { AgentState.removeListener(it) }
        agentListener = null
        liveListener?.let { LiveSessionStatus.removeListener(it) }
        liveListener = null
    }

    override fun onDestroy() {
        try { cancelChatListen?.invoke() } catch (e: Exception) { }
        if (::web.isInitialized) {
            try { web.stopLoading(); web.destroy() } catch (e: Exception) { }
        }
        if (AgentState.voiceCommandHandler != null) AgentState.voiceCommandHandler = null
        AgentState.confirmHandler = null
        AgentState.statusListener = null
        agentListener?.let { AgentState.removeListener(it) }
        netRunnable?.let { main.removeCallbacks(it) }
        try {
            val cm = getSystemService(android.content.Context
                .CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            netCallback?.let { cm.unregisterNetworkCallback(it) }
        } catch (e: Exception) { }
        netCallback = null
        super.onDestroy()
    }

    private fun registerHandlers() {
        AgentState.voiceCommandHandler = { text ->
            runOnUiThread {
                if (busy) {
                    // Busy ho to popup hukum ghayab nahi — queue me
                    // mehfooz, kaam khatam hote hi khud chalega.
                    OfflineQueue.enqueue(this, text)
                    updateQueueChip()
                    addStep("🕐 Kaam chal raha hai — hukum queue me " +
                        "mehfooz hai, khatam hote hi chala doon ga: " +
                        "\"$text\"")
                } else sendMessage(text)
            }
        }
        AgentState.confirmHandler = { question -> confirmBlocking(question) }
        AgentState.statusListener = { s ->
            runOnUiThread { if (::stepText.isInitialized) stepText.text = s }
        }
    }

    // ================= UI =================
    @SuppressLint("SetJavaScriptEnabled")
    private fun buildUi() {
        rootFrame = FrameLayout(this)
        rootFrame.setBackgroundColor(p.bg)
        val root = Ui.col(this)
        contentCol = root
        root.setBackgroundColor(p.bg)

        // Header
        val header = Ui.row(this)
        header.background = Ui.gradient(24f, this)
        header.elevation = Ui.dp(this, 4).toFloat()
        header.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8))
        val headerLp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        headerLp.setMargins(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 6))
        header.layoutParams = headerLp
        val avatar = MascotView(this)
        header.addView(avatar, LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)))
        val titleCol = Ui.col(this)
        val titleText = Ui.text(this, "Mahar AI", 19f,
            android.graphics.Color.WHITE, bold = true)
        titleText.maxLines = 1
        titleText.ellipsize = android.text.TextUtils.TruncateAt.END
        titleCol.addView(titleText)
        val subtitle = Ui.text(this, "Tumhara mobile assistant", 11f,
            0xE6FFFFFF.toInt())
        subtitle.maxLines = 1
        subtitle.ellipsize = android.text.TextUtils.TruncateAt.END
        titleCol.addView(subtitle)
        val tlp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        tlp.leftMargin = Ui.dp(this, 10)
        header.addView(titleCol, tlp)
        headerView = header
        header.addView(headerBtn("🌐") { toggleBrowser() })
        header.addView(headerBtn("☰") { openDrawer() })
        header.addView(headerBtn("＋") { newChat() })
        header.addView(headerBtn("⚙") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        root.addView(header)

        // App Control (Accessibility) status — prominent banner.
        // OFF ho to saaf nazar aye + guide button, silent fail nahi.
        accBanner = Ui.text(this, "", 13f, p.text, bold = true)
        accBanner.gravity = Gravity.CENTER
        accBanner.setPadding(Ui.dp(this, 12), Ui.dp(this, 8),
            Ui.dp(this, 12), Ui.dp(this, 8))
        val accLp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        accLp.setMargins(Ui.dp(this, 12), Ui.dp(this, 2),
            Ui.dp(this, 12), Ui.dp(this, 2))
        accBanner.layoutParams = accLp
        accBanner.setOnClickListener {
            if (!MaharAccessibilityService.isOn())
                Perms.showAccessibilityGuide(this)
        }
        root.addView(accBanner)
        updateAccBanner()

        // Browser live preview — frame wali khirki (chhupi hui shuru me)
        browserPanel = buildBrowserPanel()
        browserPanel.visibility = View.GONE
        val bpLp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, browserHeightDp))
        bpLp.setMargins(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), 0)
        root.addView(browserPanel, bpLp)
        // Divider — ghaseet kar browser bada/chhota karo
        browserDivider = View(this)
        browserDivider.background = Ui.rounded(p.border, 3f, this)
        browserDivider.visibility = View.GONE
        val divLp = Ui.lp(Ui.dp(this, 64), Ui.dp(this, 6))
        divLp.gravity = Gravity.CENTER_HORIZONTAL
        divLp.topMargin = Ui.dp(this, 6); divLp.bottomMargin = Ui.dp(this, 2)
        root.addView(browserDivider, divLp)
        attachDividerDrag()
        // Band browser ki patli patti
        browserStrip = Ui.text(this, "🌐  Live Browser — kholne ke liye dabao", 13f, p.muted, bold = true)
        browserStrip.gravity = Gravity.CENTER
        browserStrip.background = Ui.rounded(p.surface, 16f, this, p.border, 1)
        browserStrip.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8))
        browserStrip.visibility = View.GONE
        browserStrip.setOnClickListener { showBrowserPanel(true) }
        val stripLp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        stripLp.setMargins(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), 0)
        root.addView(browserStrip, stripLp)

        // Chat
        chatScroll = ScrollView(this)
        chatScroll.isFillViewport = true
        chatBox = Ui.col(this)
        chatBox.gravity = Gravity.BOTTOM
        chatBox.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
        chatScroll.addView(chatBox)
        root.addView(chatScroll, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // v1.7 slim live status line — steps yahan, jawab ke upar nahi
        statusLine = Ui.text(this, "", 12f, p.muted)
        statusLine.maxLines = 1
        statusLine.ellipsize = android.text.TextUtils.TruncateAt.END
        statusLine.setPadding(Ui.dp(this, 16), Ui.dp(this, 3),
            Ui.dp(this, 16), Ui.dp(this, 3))
        statusLine.visibility = View.GONE
        statusLine.setOnClickListener {
            if (stepHistory.isNotEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle("⚙️ Kaam ke steps")
                    .setMessage(stepHistory.takeLast(30).joinToString("\n"))
                    .setPositiveButton("Band karo", null).show()
            }
        }
        root.addView(statusLine)

        // Research chip + key banner — horizontal scroll, composer ke
        // bilkul upar fixed (beech screen me nahi latkegi)
        val chipScroll = android.widget.HorizontalScrollView(this)
        chipScrollView = chipScroll
        chipScroll.isHorizontalScrollBarEnabled = false
        val chipRow = Ui.row(this)
        chipRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4))
        researchChip = Ui.chip(this, p, "")
        researchChip.setOnClickListener {
            researchOn = !researchOn
            updateResearchChip()
            Toast.makeText(this,
                if (researchOn) "Research mode ON — pehle search, phir jawab links ke saath"
                else "Research mode OFF", Toast.LENGTH_SHORT).show()
        }
        chipRowView = chipRow
        chipRow.addView(researchChip)
        val filesChip = Ui.chip(this, p, "📁 Files")
        val flp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        flp.leftMargin = Ui.dp(this, 8)
        filesChip.setOnClickListener {
            startActivity(Intent(this, FilesActivity::class.java))
        }
        chipRow.addView(filesChip, flp)
        offlineChip = Ui.chip(this, p, "📴 Offline")
        val olp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        olp.leftMargin = Ui.dp(this, 8)
        offlineChip.setOnClickListener { sendMessage("offline me kya kar sakte ho") }
        chipRow.addView(offlineChip, olp)
        val gamesChip = Ui.chip(this, p, "🎮 Games")
        val glp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        glp.leftMargin = Ui.dp(this, 8)
        gamesChip.setOnClickListener { Offline.openGames(this) }
        chipRow.addView(gamesChip, glp)
        callChip = Ui.chip(this, p, "📞 Call Mode")
        val clp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        clp.leftMargin = Ui.dp(this, 8)
        callChip.setOnClickListener {
            startActivity(Intent(this, CallModeActivity::class.java))
        }
        callChip.setOnLongClickListener {
            CallMode.setEnabled(this, !CallMode.enabled(this))
            updateCallChip()
            Toast.makeText(this,
                if (CallMode.enabled(this)) "Call Mode ON"
                else "Call Mode OFF", Toast.LENGTH_SHORT).show()
            true
        }
        chipRow.addView(callChip, clp)
        // 🔴 Live Session chip: tap shuru/band, halat single-source se
        liveChip = Ui.chip(this, p, "🔴 Live")
        val llp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        llp.leftMargin = Ui.dp(this, 8)
        liveChip.setOnClickListener { toggleLiveSession() }
        liveChip.setOnLongClickListener {
            startActivity(Intent(this, SettingsActivity::class.java)
                .putExtra("category", "live"))
            true
        }
        chipRow.addView(liveChip, llp)
        if (!FeatureToggles.isOn(this, "live_session"))
            liveChip.visibility = View.GONE
        updateLiveChip()
        val featuresChip = Ui.chip(this, p, "✨ Features")
        val fclp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        fclp.leftMargin = Ui.dp(this, 8)
        featuresChip.setOnClickListener {
            startActivity(Intent(this, FeaturesActivity::class.java))
        }
        chipRow.addView(featuresChip, fclp)
        // v2.2: Seekho / Data Bachao / Offline queue chips
        val seekhoChip = Ui.chip(this, p, "🎓 Seekho")
        val sklp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        sklp.leftMargin = Ui.dp(this, 8)
        seekhoChip.setOnClickListener { showSeekhoDialog() }
        chipRow.addView(seekhoChip, sklp)
        dataChip = Ui.chip(this, p, "")
        val dclp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        dclp.leftMargin = Ui.dp(this, 8)
        dataChip.setOnClickListener {
            Prefs.setDataBachao(this, !Prefs.dataBachao(this))
            updateDataChip()
            if (::web.isInitialized) applyWebSettings()
            Toast.makeText(this, if (Prefs.dataBachao(this))
                "📶 Data Bachao ON — text-only, tasveer/video auto-load band, " +
                "bari download sirf Wi-Fi par"
            else "Data Bachao OFF", Toast.LENGTH_LONG).show()
        }
        chipRow.addView(dataChip, dclp)
        queueChip = Ui.chip(this, p, "")
        val qclp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        qclp.leftMargin = Ui.dp(this, 8)
        queueChip.setOnClickListener { showQueueDialog() }
        chipRow.addView(queueChip, qclp)
        updateDataChip(); updateQueueChip()
        // Feature toggles: OFF feature home se chhup jata hai
        if (!FeatureToggles.isOn(this, "games"))
            gamesChip.visibility = View.GONE
        if (!FeatureToggles.isOn(this, "call_mode"))
            callChip.visibility = View.GONE
        if (!FeatureToggles.isOn(this, "research"))
            researchChip.visibility = View.GONE
        updateCallChip()
        updateOfflineChip()
        updateSpeakerIcon()
        if (::callChip.isInitialized) updateCallChip()
        // Wapsi par call report (boli + notification)
        try { CallMode.announcePendingReports(this) } catch (e: Exception) { }
        if (!Prefs.hasAnyKey(this)) {
            val banner = Ui.chip(this, p, "🔑 API key lagao")
            val blp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            blp.leftMargin = Ui.dp(this, 8)
            banner.setOnClickListener {
                startActivity(Intent(this, OnboardingActivity::class.java))
            }
            chipRow.addView(banner, blp)
        }
        chipScroll.addView(chipRow)
        root.addView(chipScroll)
        updateResearchChip()

        // Attachment preview chips (composer ke upar)
        attachRow = Ui.row(this)
        attachRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 2),
            Ui.dp(this, 14), Ui.dp(this, 2))
        attachRow.visibility = View.GONE
        root.addView(attachRow)

        // Composer — gol, Muse jaisa
        val composerWrap = FrameLayout(this)
        composerWrap.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 12))
        val composer = Ui.row(this)
        composer.background = Ui.rounded(p.surface, 28f, this, p.border, 1)
        composer.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6))
        composer.elevation = Ui.dp(this, 3).toFloat()

        attachBtn = Ui.text(this, "📎", 19f, p.text)
        attachBtn.gravity = Gravity.CENTER
        attachBtn.layoutParams = LinearLayout.LayoutParams(
            Ui.dp(this, 40), Ui.dp(this, 44))
        attachBtn.setOnClickListener { showAttachMenu() }
        if (!FeatureToggles.isOn(this, "attachments"))
            attachBtn.visibility = View.GONE
        composer.addView(attachBtn)
        micBtn = Ui.text(this, "🔇", 20f, p.text)
        micBtn.gravity = Gravity.CENTER
        micBtn.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44))
        micBtn.setOnClickListener { voiceInput() }
        composer.addView(micBtn)
        speakerBtn = Ui.text(this, "🔊", 19f, p.text)
        speakerBtn.gravity = Gravity.CENTER
        speakerBtn.layoutParams = LinearLayout.LayoutParams(
            Ui.dp(this, 42), Ui.dp(this, 44))
        speakerBtn.setOnClickListener {
            val nowOn = !Prefs.ttsOn(this)
            Prefs.setTtsOn(this, nowOn)
            if (!nowOn) Voice.stopSpeaking()
            updateSpeakerIcon()
            Toast.makeText(this,
                if (nowOn) "Speaker ON 🔊 — jawab bol kar doon ga"
                else "Speaker OFF 🔇 — sirf text jawab",
                Toast.LENGTH_SHORT).show()
            if (nowOn) Voice.speak(this, "Speaker on hai.")
        }
        speakerBtn.setOnLongClickListener {
            Voice.speak(this, "Assalam-o-Alaikum, main Mahar AI hoon.")
            true
        }
        composer.addView(speakerBtn)
        updateSpeakerIcon()

        input = EditText(this)
        input.hint = "Mahar AI ko hukum do…"
        input.setHintTextColor(p.muted)
        input.setTextColor(p.text)
        input.textSize = 16f
        input.background = null
        input.maxLines = 5
        input.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        // Enter = SEND (pehle Enter sirf nayi line tha, hukum jata hi
        // nahi tha). Shift+Enter = nayi line.
        input.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
        input.setOnEditorActionListener { _, actionId, event ->
            val isEnter = actionId ==
                android.view.inputmethod.EditorInfo.IME_ACTION_SEND ||
                (event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                    event.action == android.view.KeyEvent.ACTION_DOWN)
            if (isEnter) {
                sendComposer(shiftPressed = event?.isShiftPressed == true)
                true
            } else false
        }
        input.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                event.action == android.view.KeyEvent.ACTION_DOWN &&
                !event.isShiftPressed) {
                sendComposer(shiftPressed = false)
                true
            } else false
        }
        composer.addView(input, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        sendBtn = Ui.text(this, "➤", 20f, p.onAccent, bold = true)
        sendBtn.gravity = Gravity.CENTER
        sendBtn.background = Ui.gradientCircle()
        sendBtn.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46))
        sendBtn.setOnClickListener {
            if (busy && input.text.toString().trim().isEmpty()) {
                AgentState.stopped = true
                AgentState.paused = false
                addStep("⏹ Tum ne kaam rok diya.")
            } else sendComposer(shiftPressed = false)
        }
        micBtn.setOnLongClickListener {
            // Long-press mic = mic bilkul OFF (tap = suno/bhej do)
            Prefs.setMicEnabled(this, false)
            val off = ExecutionGuard.onMicOff(heardPartial, busy)
            cancelChatListen?.invoke(); cancelChatListen = null
            chatListening = false
            voiceState = VoiceFlow.State.IDLE
            updateMicIcon()
            if (off.dispatchHeard != null) {
                input.setText(off.dispatchHeard)
                heardPartial = ""
                sendComposer(shiftPressed = false)
            } else Toast.makeText(this,
                if (busy) "Mic band hai 🔇 — kaam jaari hai"
                else "Mic band hai 🔇 (tap = suno)",
                Toast.LENGTH_SHORT).show()
            true
        }
        composer.addView(sendBtn)
        composerWrap.addView(composer)
        composerWrapView = composerWrap
        root.addView(composerWrap)
        rootFrame.addView(root, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(rootFrame)
        // v1.7 keyboard fix: composer keyboard ke bilkul upar rahe,
        // chat upar scroll ho, chips keyboard khulne par chhup jayein.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { v, insets ->
            val ime = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.ime()).bottom
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars()).bottom
            v.setPadding(0, 0, 0, maxOf(ime, bars))
            val kbOpen = ime > Ui.dp(this, 80)
            if (::chipScrollView.isInitialized)
                chipScrollView.visibility = if (kbOpen) View.GONE else View.VISIBLE
            if (kbOpen) scrollToBottom()
            insets
        }
    }

    private fun headerBtn(label: String, onClick: () -> Unit): TextView {
        val b = Ui.text(this, label, 19f, android.graphics.Color.WHITE)
        b.gravity = Gravity.CENTER
        b.background = Ui.circle(0x33FFFFFF)
        val lp = LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38))
        lp.leftMargin = Ui.dp(this, 4)
        b.layoutParams = lp
        b.setOnClickListener { popAnimate(b); onClick() }
        return b
    }

    private fun popAnimate(v: View) {
        v.animate().scaleX(0.82f).scaleY(0.82f).setDuration(90)
            .withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(160)
                    .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
            }.start()
    }

    private fun updateAccBanner() {
        if (!::accBanner.isInitialized) return
        if (MaharAccessibilityService.isOn()) {
            accBanner.text = "✅ App Control ON hai — apps chala sakta hoon"
            accBanner.background = Ui.rounded(p.surface, 14f, this, p.border, 1)
            accBanner.setTextColor(p.muted)
        } else {
            accBanner.text = "⚠️ App Control (Accessibility) OFF hai — " +
                "apps nahi chala sakta. ON karne ke liye yahan dabao 👆"
            accBanner.background = Ui.rounded(0xFFFFE3E3.toInt(), 14f, this)
            accBanner.setTextColor(0xFF8B1A1A.toInt())
        }
    }

    private fun updateOfflineChip() {
        if (!::offlineChip.isInitialized) return
        val online = Offline.isOnline(this)
        offlineChip.visibility = if (online) View.GONE else View.VISIBLE
    }

    private fun updateResearchChip() {
        researchChip.text = if (researchOn) "🔎 Research: ON" else "🔎 Research: OFF"
        researchChip.background = if (researchOn) Ui.rounded(p.accent, 20f, this)
            else Ui.rounded(p.surface, 20f, this, p.border, 1)
        researchChip.setTextColor(if (researchOn) p.onAccent else p.text)
    }

    private fun updateDataChip() {
        if (!::dataChip.isInitialized) return
        val on = Prefs.dataBachao(this)
        dataChip.text = "📶 Data Bachao: " + if (on) "ON" else "OFF"
        dataChip.background = if (on) Ui.rounded(p.accent, 20f, this)
            else Ui.rounded(p.surface, 20f, this, p.border, 1)
        dataChip.setTextColor(if (on) p.onAccent else p.text)
    }

    private fun updateQueueChip() {
        if (!::queueChip.isInitialized) return
        val n = try { OfflineQueue.list(this).size } catch (e: Exception) { 0 }
        queueChip.visibility = if (n > 0) View.VISIBLE else View.GONE
        queueChip.text = "🕐 Queue ($n)"
    }

    /** 🎓 Seekho: seekhi skills + tareeqa + export. */
    private fun showSeekhoDialog() {
        val skills = try { Seekho.all(this) } catch (e: Exception) { emptyList() }
        val msg = StringBuilder()
        msg.append("Aik Baar Seekho — teen tareeqay:\n")
        msg.append("1) Skill file (SKILL.md/.md/.txt) 📎 attach karo\n")
        msg.append("2) Chat me batao: \"seekho: chai banana: paani ubalo -> " +
            "patti dalo -> doodh dalo\"\n")
        msg.append("3) Screenshot/video attach kar ke likho \"ye seekh lo\"\n\n")
        msg.append(if (skills.isEmpty()) "Abhi koi skill nahi seekhi."
            else Seekho.summaryList(this))
        android.app.AlertDialog.Builder(this)
            .setTitle("🎓 Seekhi hui skills (${skills.size})")
            .setMessage(msg.toString())
            .setPositiveButton("📤 Skills export karo") { _, _ ->
                try {
                    val f = java.io.File(FileBridge.inboxDir(this),
                        "mahar-learned-skills.json")
                    f.writeText(Seekho.exportJson(this))
                    FileBridge.shareFile(this, f,
                        "Seekhi skills bhejo (PC me bhi chalegi)")
                } catch (e: Exception) {
                    Toast.makeText(this, "Export nahi hua", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Band karo", null)
            .show()
    }

    /** 🕐 Offline queue: dekho / chalao / cancel. */
    private fun showQueueDialog() {
        val items = OfflineQueue.list(this)
        if (items.isEmpty()) {
            Toast.makeText(this, "Queue khaali hai", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = items.map {
            (if (it.risky) "⚠️ " else "🕐 ") + it.text.take(60)
        }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("🕐 Offline hukum queue (${items.size})")
            .setMessage("Net aate hi ye khud chalenge. Kisi par dabao to " +
                "abhi chalao ya cancel karo.")
            .setItems(labels) { _, which ->
                val item = items[which]
                android.app.AlertDialog.Builder(this)
                    .setTitle(item.text.take(80))
                    .setMessage(if (item.risky)
                        "Ye risky kaam hai — chalane se pehle tumhari ijazat chahiye."
                    else "Ye hukum queue me hai.")
                    .setPositiveButton("▶ Abhi chalao") { _, _ ->
                        OfflineQueue.remove(this, item.id)
                        updateQueueChip()
                        executingQueuedId = item.id
                        sendMessage(item.text)
                    }
                    .setNegativeButton("✕ Cancel karo") { _, _ ->
                        OfflineQueue.remove(this, item.id)
                        updateQueueChip()
                        Toast.makeText(this, "Queue se hata diya",
                            Toast.LENGTH_SHORT).show()
                    }
                    .setNeutralButton("Rehne do", null)
                    .show()
            }
            .setNegativeButton("Band karo", null)
            .show()
    }

    /**
     * Net aa gaya: queue ka pehla hukum khud chalao.
     * Risky hukum par pehle ijazat — notification + chat me sawal.
     */
    private fun drainQueue() {
        if (drainingQueue || busy || !Offline.isOnline(this)) return
        drainingQueue = true
        try { drainQueueInner() } finally { drainingQueue = false }
    }

    private fun drainQueueInner() {
        if (busy || !Offline.isOnline(this)) return
        val items = try { OfflineQueue.list(this) } catch (e: Exception) { return }
        if (items.isEmpty()) { updateQueueChip(); return }
        val item = items.first()
        if (item.risky) {
            // Aik hi risky hukum ka prompt baar baar nahi (loop guard)
            if (!promptedQueueIds.add(item.id)) return
            OfflineQueue.notify(this, "🕐 Queue wala hukum ijazat mangta hai",
                item.text.take(90))
            runOnUiThread {
                addBubble("ai", "🕐 Net aa gaya. Queue wala hukum risky hai, " +
                    "is liye pehle tumhari ijazat chahiye:\n\"" + item.text +
                    "\"\nChalaun?", animate = true)
                val yes = actionBtn("▶ Haan chalao") {
                    promptedQueueIds.remove(item.id)
                    OfflineQueue.remove(this, item.id)
                    updateQueueChip()
                    executingQueuedId = item.id
                    sendMessage(item.text)
                }
                chatBox.addView(yes)
                val no = actionBtn("✕ Cancel karo") {
                    promptedQueueIds.remove(item.id)
                    OfflineQueue.remove(this, item.id)
                    updateQueueChip()
                    addBubble("ai", "Queue wala hukum cancel kar diya.",
                        animate = true)
                }
                chatBox.addView(no)
                scrollToBottom()
            }
            return
        }
        OfflineQueue.remove(this, item.id)
        updateQueueChip()
        executingQueuedId = item.id
        OfflineQueue.notify(this, "🕐 Queue wala hukum chal raha hai",
            item.text.take(90))
        runOnUiThread { sendMessage(item.text) }
    }

    private fun registerNetCallback() {
        if (netCallback != null) return
        try {
            val cm = getSystemService(android.content.Context
                .CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val cb = object : android.net.ConnectivityManager
                .NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    onNetChanged(true)
                }
                override fun onLost(network: android.net.Network) {
                    onNetChanged(false)
                }
                override fun onCapabilitiesChanged(
                    network: android.net.Network,
                    caps: android.net.NetworkCapabilities) {
                    onNetChanged(caps.hasCapability(
                        android.net.NetworkCapabilities
                            .NET_CAPABILITY_INTERNET))
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            netCallback = cb
        } catch (e: Exception) { }
    }

    /**
     * Net tabdeeli debounce: callback baar baar fire ho to aik hi
     * action; queue sirf offline->online par drain (NetGuard).
     */
    private fun onNetChanged(online: Boolean) {
        netRunnable?.let { main.removeCallbacks(it) }
        val r = Runnable {
            runOnUiThread { updateOfflineChip() }
            if (netGuard.onState(online, System.currentTimeMillis()))
                drainQueue()
        }
        netRunnable = r
        main.postDelayed(r, 900)
    }

    private fun updateCallChip() {
        if (!::callChip.isInitialized) return
        val on = CallMode.enabled(this)
        val unseen = try { CallMode.unseenCount(this) } catch (e: Exception) { 0 }
        callChip.text = "📞 Call Mode: " + if (on) "ON" else "OFF" +
            if (unseen > 0) " ($unseen report)" else ""
        callChip.background = if (on) Ui.rounded(p.accent, 20f, this)
            else Ui.rounded(p.surface, 20f, this, p.border, 1)
        callChip.setTextColor(if (on) p.onAccent else p.text)
    }

    // ---------- 🔴 Live Session ----------
    private fun updateLiveChip() {
        if (!::liveChip.isInitialized) return
        val snap = LiveSessionStatus.snapshot()
        val active = LiveSession.isActive(snap.state)
        liveChip.text = when {
            snap.state == LiveState.PAUSED_SENSITIVE -> "🔒 Live ruka"
            active -> "🔴 LIVE " +
                LiveSession.formatClock(snap.remainingMs) + " ⏹"
            else -> "🔴 Live"
        }
        liveChip.background = if (active)
            Ui.rounded(0xFFB91C1C.toInt(), 20f, this)
        else Ui.rounded(p.surface, 20f, this, p.border, 1)
        liveChip.setTextColor(if (active) 0xFFFFFFFF.toInt() else p.text)
    }

    /** Chip/tile/widget/voice — sab ka aik hi start/stop rasta. */
    /** Wake word se jaga: "Ji Rehan" ke baad mic sunna foran shuru. */
    private fun wakeListen() {
        if (!Perms.micOn(this)) { micGuide(); return }
        if (!busy && !chatListening) listenChat()
    }

    /** Live Session pill se aya: mic permission guide + button. */
    private fun micGuide() {
        if (Perms.micOn(this)) {
            android.widget.Toast.makeText(this,
                "🎙️ Mic permission pehle se ON hai — Live Session " +
                "sun raha hai.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        Perms.requestMic(this)
        android.widget.Toast.makeText(this,
            "🎙️ Microphone permission Allow karo — Live Session " +
            "khud sunna shuru kar dega.",
            android.widget.Toast.LENGTH_LONG).show()
    }

    private fun toggleLiveSession() {
        if (LiveSessionStatus.isActive()) {
            LiveSessionService.stop(this)
            Toast.makeText(this, "⏹ Live Session band kar raha hoon…",
                Toast.LENGTH_SHORT).show()
        } else startLiveSession()
        main.postDelayed({ updateLiveChip() }, 600)
    }

    private fun startLiveSession(): Boolean {
        if (!FeatureToggles.isOn(this, "live_session")) {
            Toast.makeText(this,
                "🔴 Live Session feature OFF hai — Settings > Features " +
                    "se ON karo.", Toast.LENGTH_LONG).show()
            return false
        }
        if (!Perms.micOn(this)) {
            Perms.requestMic(this)
            Toast.makeText(this,
                "🎙️ Pehle microphone permission do, phir 🔴 Live dabao.",
                Toast.LENGTH_LONG).show()
            return false
        }
        LiveSessionService.start(this)
        main.postDelayed({ updateLiveChip() }, 600)
        return true
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildBrowserPanel(): LinearLayout {
        // v1.6: FULL-WINDOW browser (Muse takeover jaisa) — poori screen
        // page, upar patli toolbar, neeche patli step patti.
        val panel = Ui.col(this)
        panel.setBackgroundColor(p.surface)
        panel.clipToOutline = true
        // Slim toolbar: back/forward/reload + address + tabs + desktop + chat
        val bar = Ui.row(this)
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 2))
        bar.addView(smallBtn("←") { if (::web.isInitialized && web.canGoBack()) web.goBack() })
        bar.addView(smallBtn("→") { if (::web.isInitialized && web.canGoForward()) web.goForward() })
        bar.addView(smallBtn("⟳") { if (::web.isInitialized) web.reload() })
        addrInput = EditText(this)
        addrInput.hint = "Website ya search likho"
        addrInput.setHintTextColor(p.muted)
        addrInput.setTextColor(p.text)
        addrInput.textSize = 14f
        addrInput.maxLines = 1
        addrInput.background = Ui.rounded(p.surface2, 18f, this)
        addrInput.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8))
        addrInput.setOnEditorActionListener { _, _, _ ->
            val q = addrInput.text.toString().trim()
            if (q.isNotEmpty() && ::web.isInitialized) web.loadUrl(normalizeUrl(q))
            true
        }
        val alp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        alp.leftMargin = Ui.dp(this, 2); alp.rightMargin = Ui.dp(this, 2)
        bar.addView(addrInput, alp)
        tabBtn = smallBtn("▣1") { showTabsMenu() }
        bar.addView(tabBtn)
        bar.addView(smallBtn("🖥") { toggleDesktopMode() })
        // ✕ hamesha nazar ane wala close — tap = chat par wapas
        val closeX = smallBtn("✕") { showBrowserPanel(false) }
        closeX.setTextColor(android.graphics.Color.WHITE)
        closeX.textSize = 15f
        closeX.background = Ui.circle(0xFFDC2626.toInt())
        val cxLp = LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34))
        cxLp.leftMargin = Ui.dp(this, 4); cxLp.rightMargin = Ui.dp(this, 2)
        closeX.layoutParams = cxLp
        bar.addView(closeX)
        panel.addView(bar)
        // Slim step strip: step + Pause/Stop/Takeover (tap se chhota/bada)
        val nav = Ui.row(this)
        nav.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 4))
        stepText = Ui.text(this, "● Live Browser — tayyar hai", 12f, p.muted, bold = true)
        stepText.maxLines = 1
        val stLp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        stLp.rightMargin = Ui.dp(this, 6)
        nav.addView(stepText, stLp)
        val pause = Ui.chip(this, p, "⏸")
        pause.setOnClickListener {
            AgentState.paused = !AgentState.paused
            pause.text = if (AgentState.paused) "▶" else "⏸"
        }
        nav.addView(pause)
        val stop = Ui.chip(this, p, "⏹")
        val slp2 = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        slp2.leftMargin = Ui.dp(this, 6)
        stop.setOnClickListener { AgentState.stopped = true; AgentState.paused = false }
        nav.addView(stop, slp2)
        val takeover = Ui.chip(this, p, "🖐 Main khud chalata hoon")
        val tlp2 = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        tlp2.leftMargin = Ui.dp(this, 6)
        takeover.setOnClickListener {
            takeoverMode = !takeoverMode
            AgentState.paused = takeoverMode
            pause.text = if (AgentState.paused) "▶" else "⏸"
            takeover.text = if (takeoverMode) "🤖 AI ko wapas do"
                else "🖐 Main khud chalata hoon"
            Toast.makeText(this,
                if (takeoverMode) "Browser tumhare haath mein hai — page par " +
                    "tap/type karo, login/OTP khud karo. Ho jaye to " +
                    "\"AI ko wapas do\" dabao."
                else "Browser AI ke paas wapas hai.",
                Toast.LENGTH_LONG).show()
        }
        nav.addView(takeover, tlp2)
        panel.addView(nav)

        browserProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        browserProgress.max = 100
        panel.addView(browserProgress, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)))

        try {
            web = WebView(this)
        } catch (t: Throwable) {
            panel.addView(Ui.text(this,
                "⚠️ Is phone par browser engine (WebView) available nahi hai. " +
                "Play Store se Android System WebView update karo.",
                14f, p.danger))
            return panel
        }
        applyWebSettings()
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?,
                                       favicon: android.graphics.Bitmap?) {
                if (url != null && url != "about:blank" &&
                    !addrInput.hasFocus()) addrInput.setText(url)
            }
            override fun doUpdateVisitedHistory(view: WebView?,
                    url: String?, isReload: Boolean) {
                if (url != null && url != "about:blank" &&
                    !addrInput.hasFocus()) addrInput.setText(url)
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null && url != "about:blank" &&
                    !addrInput.hasFocus()) addrInput.setText(url)
                if (url != null) rememberTabUrl(url)
                pageLatch?.countDown()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                browserProgress.progress = newProgress
                browserProgress.visibility =
                    if (newProgress >= 100) View.GONE else View.VISIBLE
            }
        }
        // Page + AI click ring overlay
        webFrame = FrameLayout(this)
        webFrame.addView(web, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT))
        clickRing = View(this)
        clickRing.background = Ui.rounded(0x00000000, 24f, this, p.accent, 3)
        clickRing.visibility = View.GONE
        webFrame.addView(clickRing, FrameLayout.LayoutParams(
            Ui.dp(this, 48), Ui.dp(this, 48)))
        panel.addView(webFrame, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        if (browserTabs.isEmpty()) browserTabs.add("")
        updateTabBtn()
        return panel
    }

    /** Viewport theek karo — page daba/kharab na dikhe, width me fit ho. */
    private fun applyWebSettings() {
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = false
        s.allowContentAccess = false
        @Suppress("DEPRECATION")
        s.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        s.allowUniversalAccessFromFileURLs = false
        if (android.os.Build.VERSION.SDK_INT >= 26)
            s.safeBrowsingEnabled = true
        // Asal fix: wide viewport ON (meta viewport respect ho) lekin
        // overview zoom-out OFF — warna poora desktop page chhota/daba
        // dikhta tha. Page apni mobile width par fit hoga.
        s.useWideViewPort = true
        s.loadWithOverviewMode = false
        s.textZoom = 100
        s.layoutAlgorithm = android.webkit.WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.mediaPlaybackRequiresUserGesture = false
        // Data Bachao: tasveer/video auto-load band, sirf text
        val dataBachao = try { Prefs.dataBachao(this) } catch (e: Exception) { false }
        s.loadsImagesAutomatically = !dataBachao
        s.blockNetworkImage = dataBachao
        if (dataBachao) s.mediaPlaybackRequiresUserGesture = true
        if (desktopMode) {
            s.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/120.0 Safari/537.36"
            s.loadWithOverviewMode = true
        } else {
            s.userAgentString = null
        }
        web.isVerticalScrollBarEnabled = true
        web.setInitialScale(0)
    }

    private fun toggleDesktopMode() {
        desktopMode = !desktopMode
        if (::web.isInitialized) {
            applyWebSettings()
            web.reload()
        }
        Toast.makeText(this,
            if (desktopMode) "Desktop site mode" else "Mobile site mode",
            Toast.LENGTH_SHORT).show()
    }

    private fun rememberTabUrl(url: String) {
        if (browserTabs.isEmpty()) browserTabs.add(url)
        else if (currentTab in browserTabs.indices) browserTabs[currentTab] = url
        updateTabBtn()
    }

    private fun updateTabBtn() {
        if (::tabBtn.isInitialized)
            tabBtn.text = "▣" + maxOf(1, browserTabs.size)
    }

    private fun showTabsMenu() {
        val labels = browserTabs.mapIndexed { i, url ->
            (if (i == currentTab) "● " else "○ ") +
                url.ifBlank { "Naya tab" }.take(48)
        }.toMutableList()
        labels.add("＋ Naya tab")
        android.app.AlertDialog.Builder(this)
            .setTitle("Tabs (${browserTabs.size})")
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == labels.lastIndex) {
                    browserTabs.add("")
                    currentTab = browserTabs.lastIndex
                    if (::web.isInitialized)
                        web.loadUrl("https://duckduckgo.com/")
                } else if (which != currentTab) {
                    currentTab = which
                    val url = browserTabs[which]
                    if (::web.isInitialized)
                        web.loadUrl(url.ifBlank { "https://duckduckgo.com/" })
                }
                updateTabBtn()
            }
            .show()
    }

    /** AI jahan click kare wahan ring chamke — user ko dikhe kya ho raha hai. */
    fun showClickRing(xCss: Float, yCss: Float) {
        runOnUiThread {
            if (!::clickRing.isInitialized || !::web.isInitialized)
                return@runOnUiThread
            val scale = web.scale
            val size = Ui.dp(this, 48)
            val lp = clickRing.layoutParams as FrameLayout.LayoutParams
            lp.leftMargin = (xCss * scale).toInt() - size / 2
            lp.topMargin = (yCss * scale).toInt() - size / 2
            clickRing.layoutParams = lp
            clickRing.visibility = View.VISIBLE
            clickRing.alpha = 1f
            clickRing.scaleX = 0.5f; clickRing.scaleY = 0.5f
            clickRing.animate().scaleX(1.4f).scaleY(1.4f).alpha(0f)
                .setDuration(650).withEndAction {
                    clickRing.visibility = View.GONE
                }.start()
        }
    }

    /** Frame kholo/band karo — band ho to patli patti reh jati hai. */
    private fun showBrowserPanel(show: Boolean) {
        runOnUiThread {
            if (show) {
                browserStrip.visibility = View.GONE
                if (!browserFullscreen) setBrowserFullscreen(true)
                if (browserPanel.visibility != View.VISIBLE) {
                    browserPanel.visibility = View.VISIBLE
                    browserDivider.visibility =
                        if (browserFullscreen) View.GONE else View.VISIBLE
                    browserPanel.alpha = 0f
                    browserPanel.translationY = -Ui.dp(this, 16).toFloat()
                    browserPanel.animate().alpha(1f).translationY(0f)
                        .setDuration(260).start()
                }
                if (::web.isInitialized && web.url.isNullOrBlank()) {
                    web.loadUrl("https://duckduckgo.com/")
                }
            } else {
                if (browserFullscreen) setBrowserFullscreen(false)
                browserPanel.visibility = View.GONE
                browserDivider.visibility = View.GONE
                browserStrip.visibility = View.VISIBLE
            }
        }
    }

    private fun setBrowserFullscreen(full: Boolean) {
        browserFullscreen = full
        val lp = browserPanel.layoutParams as LinearLayout.LayoutParams
        if (full) {
            headerView.visibility = View.GONE
            chatScroll.visibility = View.GONE
            chipRowView.visibility = View.GONE
            composerWrapView.visibility = View.GONE
            browserDivider.visibility = View.GONE
            lp.height = 0; lp.weight = 1f
            lp.setMargins(0, 0, 0, 0)
        } else {
            headerView.visibility = View.VISIBLE
            chatScroll.visibility = View.VISIBLE
            chipRowView.visibility = View.VISIBLE
            composerWrapView.visibility = View.VISIBLE
            browserDivider.visibility =
                if (browserPanel.visibility == View.VISIBLE) View.VISIBLE else View.GONE
            lp.height = Ui.dp(this, browserHeightDp); lp.weight = 0f
            lp.setMargins(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), 0)
        }
        browserPanel.layoutParams = lp
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDividerDrag() {
        var startY = 0f
        var startH = 0
        browserDivider.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startY = ev.rawY
                    startH = browserPanel.height
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val maxH = (resources.displayMetrics.heightPixels * 0.72f).toInt()
                    val newH = (startH + (ev.rawY - startY)).toInt()
                        .coerceIn(Ui.dp(this, 200), maxH)
                    val lp = browserPanel.layoutParams as LinearLayout.LayoutParams
                    lp.height = newH
                    browserPanel.layoutParams = lp
                    browserHeightDp = newH * 160 / resources.displayMetrics.densityDpi
                    true
                }
                else -> true
            }
        }
    }

    private fun smallBtn(label: String, onClick: () -> Unit): TextView {
        val b = Ui.text(this, label, 17f, p.text)
        b.gravity = Gravity.CENTER
        b.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun toggleBrowser() {
        showBrowserPanel(browserPanel.visibility != View.VISIBLE)
    }

    private fun normalizeUrl(q: String): String {
        return when {
            q.startsWith("http://") || q.startsWith("https://") -> q
            q.contains(".") && !q.contains(" ") -> "https://$q"
            else -> "https://html.duckduckgo.com/html/?q=" +
                URLEncoder.encode(q, "UTF-8")
        }
    }

    // ================= Chats =================
    private fun loadChatsWithSkeleton() {
        // Lazy-loading skeleton shimmer
        val skeleton = SkeletonView(this, p.surface2, p.surface)
        chatBox.addView(skeleton, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 150)))
        main.postDelayed({
            chats = Prefs.loadChats(this)
            current = chats.firstOrNull() ?: newChatInternal()
            renderChat()
        }, 550)
    }

    private fun newChatInternal(): Prefs.Chat {
        val c = Prefs.Chat(System.currentTimeMillis().toString(), "Nayi chat",
            mutableListOf(), System.currentTimeMillis())
        chats.add(0, c)
        return c
    }

    private fun newChat() {
        current = newChatInternal()
        Prefs.saveChats(this, chats)
        renderChat()
    }

    private fun saveCurrent() {
        current?.updated = System.currentTimeMillis()
        Prefs.saveChats(this, chats)
    }

    private fun renderChat() {
        chatBox.removeAllViews()
        val c = current ?: return
        if (c.msgs.isEmpty()) {
            showEmptyState()
            return
        }
        stepHistory.clear()
        for (m in c.msgs) {
            when (m.role) {
                "user" -> addBubble("user", m.text, animate = false)
                "ai" -> addBubble("ai", m.text, animate = false)
                "step" -> stepHistory.add(m.text)
            }
        }
        if (stepHistory.isNotEmpty()) showStatus(stepHistory.last())
        scrollToBottom()
    }

    private fun showEmptyState() {
        val wrap = Ui.col(this)
        wrap.gravity = Gravity.CENTER_HORIZONTAL
        wrap.setPadding(Ui.dp(this, 10), Ui.dp(this, 36), Ui.dp(this, 10), Ui.dp(this, 10))
        val mascot = MascotView(this)
        val mlp = LinearLayout.LayoutParams(Ui.dp(this, 150), Ui.dp(this, 150))
        mlp.gravity = Gravity.CENTER_HORIZONTAL
        wrap.addView(mascot, mlp)
        wrap.addView(Ui.space(this, 14))
        val name = Prefs.userName(this)
        val hello = Ui.text(this,
            if (name.isNotBlank()) "Assalam-o-Alaikum, $name!" else "Assalam-o-Alaikum!",
            24f, p.text, bold = true)
        hello.gravity = Gravity.CENTER
        wrap.addView(hello)
        wrap.addView(Ui.space(this, 6))
        val sub = Ui.text(this,
            "Main Mahar AI hoon — research, browser aur tumhari apps, sab chala sakta hoon. " +
            "Bolo ya likho, kya karoon?", 15f, p.muted)
        sub.gravity = Gravity.CENTER
        wrap.addView(sub)
        wrap.addView(Ui.space(this, 22))
        val suggestions = listOf(
            "🔎 Aaj ki taaza khabrein research kar ke batao",
            "📱 WhatsApp kholo",
            "✍️ Mere liye aik chhota sa business plan banao",
            "💡 Mujhe English seekhne ka asaan plan do"
        )
        for (s in suggestions) {
            val chip = Ui.chip(this, p, s)
            chip.gravity = Gravity.CENTER
            val clp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            clp.gravity = Gravity.CENTER_HORIZONTAL
            clp.topMargin = Ui.dp(this, 8)
            chip.setOnClickListener { sendMessage(s.substringAfter(" ").trim()) }
            wrap.addView(chip, clp)
        }
        chatBox.addView(wrap)
    }

    // ================= Drawer (patli, Muse jaisi) =================
    private fun openDrawer() {
        if (drawerOverlay != null) return
        val overlay = FrameLayout(this)
        overlay.setBackgroundColor(0x66000000)
        overlay.setOnClickListener { closeDrawer() }
        val screenW = resources.displayMetrics.widthPixels
        val panelW = minOf((screenW * 0.78f).toInt(), Ui.dp(this, 320))
        val panel = Ui.col(this)
        panel.background = Ui.rounded(p.surface, 0f, this, p.border, 1)
        panel.elevation = Ui.dp(this, 12).toFloat()
        panel.isClickable = true
        panel.setPadding(Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 16))
        // Chhota mascot header
        val head = Ui.row(this)
        head.addView(MascotView(this),
            LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)))
        val headCol = Ui.col(this)
        headCol.addView(Ui.text(this, "Mahar AI", 18f, p.text, bold = true))
        headCol.addView(Ui.text(this, "Tumhari chats", 12f, p.muted))
        val hlp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        hlp.leftMargin = Ui.dp(this, 10)
        head.addView(headCol, hlp)
        panel.addView(head)
        panel.addView(Ui.space(this, 16))
        // New chat — saaf gradient button
        val newBtn = Ui.text(this, "＋  Nayi chat", 16f, p.onAccent, bold = true)
        newBtn.gravity = Gravity.CENTER
        newBtn.background = Ui.gradient(18f, this)
        newBtn.setPadding(0, Ui.dp(this, 13), 0, Ui.dp(this, 13))
        newBtn.setOnClickListener { closeDrawer(); newChat() }
        panel.addView(newBtn, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT))
        panel.addView(Ui.space(this, 14))
        // Chat list — compact rows, long-press = rename/delete
        val scroll = ScrollView(this)
        val list = Ui.col(this)
        val dateFmt = java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH)
        for (chat in chats) {
            val row = Ui.col(this)
            val isCurrent = chat === current
            row.background = if (isCurrent) Ui.rounded(p.surface2, 14f, this, p.border, 1)
                else null
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9))
            val title = Ui.text(this, chat.title, 15f, p.text, bold = isCurrent)
            title.maxLines = 1
            title.ellipsize = android.text.TextUtils.TruncateAt.END
            row.addView(title)
            row.addView(Ui.text(this,
                dateFmt.format(java.util.Date(chat.updated)) + " • " +
                    chat.msgs.count { it.role == "user" || it.role == "ai" } + " messages",
                12f, p.muted))
            row.setOnClickListener {
                current = chat
                renderChat()
                closeDrawer()
            }
            row.setOnLongClickListener { showChatMenu(chat); true }
            val rlp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            rlp.bottomMargin = Ui.dp(this, 4)
            list.addView(row, rlp)
        }
        scroll.addView(list)
        panel.addView(scroll, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        panel.addView(Ui.space(this, 10))
        // Neeche: Files / Muse ko bhejo / Settings
        fun drawerAction(label: String, action: () -> Unit) {
            val b = Ui.text(this, label, 15f, p.text)
            b.setPadding(Ui.dp(this, 12), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11))
            b.background = Ui.rounded(p.surface2, 14f, this)
            b.setOnClickListener { action() }
            val blp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            blp.bottomMargin = Ui.dp(this, 8)
            panel.addView(b, blp)
        }
        drawerAction("📁  Files inbox") {
            closeDrawer()
            startActivity(Intent(this, FilesActivity::class.java))
        }
        drawerAction("📞  Call Mode") {
            closeDrawer()
            startActivity(Intent(this, CallModeActivity::class.java))
        }
        drawerAction("📞  Call reports") {
            closeDrawer()
            startActivity(Intent(this, CallReportsActivity::class.java))
        }
        drawerAction("✨  Features (briefing, reminders, kharcha…)") {
            closeDrawer()
            startActivity(Intent(this, FeaturesActivity::class.java))
        }
        if (FeatureToggles.isOn(this, "games"))
        drawerAction("🎮  Offline games") {
            closeDrawer()
            Offline.openGames(this)
        }
        drawerAction("📤  Muse ko bhejo (ye chat)") { exportCurrentChat() }
        drawerAction("⚙  Settings") {
            closeDrawer()
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        val panelLp = FrameLayout.LayoutParams(panelW,
            FrameLayout.LayoutParams.MATCH_PARENT)
        panelLp.gravity = Gravity.START
        overlay.addView(panel, panelLp)
        rootFrame.addView(overlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT))
        drawerOverlay = overlay
        panel.translationX = -panelW.toFloat()
        panel.animate().translationX(0f).setDuration(240)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        overlay.alpha = 0f
        overlay.animate().alpha(1f).setDuration(200).start()
    }

    private fun closeDrawer() {
        val overlay = drawerOverlay ?: return
        drawerOverlay = null
        val panel = overlay.getChildAt(0)
        panel.animate().translationX(-panel.width.toFloat()).setDuration(200)
            .withEndAction { rootFrame.removeView(overlay) }.start()
        overlay.animate().alpha(0f).setDuration(200).start()
    }

    private fun showChatMenu(chat: Prefs.Chat) {
        AlertDialog.Builder(this)
            .setTitle(chat.title)
            .setItems(arrayOf("✏️ Naam badlo", "📤 Muse ko bhejo", "🗑 Delete karo")) { _, action ->
                when (action) {
                    0 -> {
                        val edit = EditText(this)
                        edit.setText(chat.title)
                        AlertDialog.Builder(this)
                            .setTitle("Naya naam")
                            .setView(edit)
                            .setPositiveButton("Save") { _, _ ->
                                chat.title = edit.text.toString().ifBlank { chat.title }
                                saveCurrent()
                                closeDrawer()
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                    1 -> {
                        val file = FileBridge.exportChat(this, chat)
                        if (file != null) FileBridge.shareFile(this, file,
                            "Chat kis ko bhejoon?")
                    }
                    else -> AlertDialog.Builder(this)
                        .setTitle("Chat delete karoon?")
                        .setMessage("\"" + chat.title + "\" hamesha ke liye " +
                            "delete ho jayegi. Wapas nahi ayegi.")
                        .setPositiveButton("Delete karo") { _, _ ->
                            chats.remove(chat)
                            if (current === chat) current = chats.firstOrNull()
                                ?: newChatInternal()
                            Prefs.saveChats(this, chats)
                            renderChat()
                            closeDrawer()
                            Toast.makeText(this, "Chat delete ho gayi.",
                                Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Nahi", null)
                        .show()
                }
            }
            .show()
    }

    private fun exportCurrentChat() {
        val chat = current
        if (chat == null || chat.msgs.isEmpty()) {
            Toast.makeText(this, "Ye chat khaali hai — pehle kuch baat karo.",
                Toast.LENGTH_LONG).show()
            return
        }
        val file = FileBridge.exportChat(this, chat)
        if (file == null) {
            Toast.makeText(this, "Chat file nahi ban saki.", Toast.LENGTH_LONG).show()
            return
        }
        FileBridge.shareFile(this, file, "Chat Muse ko bhejo")
    }

    // ================= File bridge: import =================
    private fun handleAttach(intent: Intent?) {
        val name = intent?.getStringExtra("attach_name") ?: return
        val text = intent.getStringExtra("attach_text") ?: return
        intent.removeExtra("attach_name"); intent.removeExtra("attach_text")
        main.postDelayed({
            if (::input.isInitialized) {
                input.setText("File \"" + name + "\" parh kar batao:\n\n" + text)
                input.setSelection(input.text.length)
                Toast.makeText(this, "📄 $name chat me lag gayi — sawal likh kar bhejo.",
                    Toast.LENGTH_LONG).show()
            }
        }, 400)
    }

    /** Share-sheet / maharai://import se ayi file inbox me lao. */
    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        try {
            when (intent.action) {
                Intent.ACTION_SEND -> {
                    val uri: Uri? = if (android.os.Build.VERSION.SDK_INT >= 33)
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    else @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_STREAM)
                    val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                    when {
                        uri != null -> importUris(listOf(uri))
                        !text.isNullOrBlank() -> {
                            val file = FileBridge.importText(this, text, subject)
                            toastImported(file?.name)
                        }
                    }
                }
                Intent.ACTION_SEND_MULTIPLE -> {
                    val uris: ArrayList<Uri>? =
                        if (android.os.Build.VERSION.SDK_INT >= 33)
                            intent.getParcelableArrayListExtra(
                                Intent.EXTRA_STREAM, Uri::class.java)
                        else @Suppress("DEPRECATION")
                            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                    if (!uris.isNullOrEmpty()) importUris(uris)
                }
                Intent.ACTION_VIEW -> {
                    val data = intent.data ?: return
                    if (data.scheme == "maharai" && data.host == "import") {
                        val url = data.getQueryParameter("url") ?: return
                        confirmDownload(url)
                    }
                }
            }
        } catch (e: Exception) { }
    }

    private fun toastImported(name: String?) {
        main.post {
            Toast.makeText(this,
                if (name != null) "📁 $name Files inbox me aa gayi."
                else "File nahi aa saki — dobara try karo.",
                Toast.LENGTH_LONG).show()
        }
    }

    private fun importUris(uris: List<Uri>) {
        Toast.makeText(this, "📥 File la raha hoon…", Toast.LENGTH_SHORT).show()
        Thread {
            var last: String? = null
            for (uri in uris) {
                FileBridge.importUri(this, uri)?.let { last = it.name }
            }
            toastImported(last)
        }.start()
    }

    private fun confirmDownload(url: String) {
        if (!url.startsWith("https://")) {
            Toast.makeText(this, "Sirf https link se file aati hai.",
                Toast.LENGTH_LONG).show()
            return
        }
        val host = try { Uri.parse(url).host ?: url } catch (e: Exception) { url }
        val fileName = url.substringBefore('?').substringAfterLast('/')
        AlertDialog.Builder(this)
            .setTitle("📥 File Mahar AI me lao?")
            .setMessage("File: " + fileName.ifBlank { "(naam nahi)" } +
                "\nWebsite: " + host +
                "\n\nDownload kar ke Files inbox me rakh doon?")
            .setPositiveButton("Download karo") { _, _ ->
                Toast.makeText(this, "📥 Download ho raha hai…",
                    Toast.LENGTH_SHORT).show()
                Thread {
                    val file = FileBridge.downloadToInbox(this, url)
                    toastImported(file?.name)
                }.start()
            }
            .setNegativeButton("Nahi", null)
            .show()
    }

    // ================= Bubbles =================
    private fun addBubble(role: String, text: String, animate: Boolean): TextView {
        // Empty state hatao
        if (current?.msgs?.isEmpty() == true && chatBox.childCount > 0 &&
            chatBox.getChildAt(0) !is SkeletonView) {
            // pehla message ate hi empty state saaf (render ke waqt nahi)
        }
        val row = Ui.row(this)
        row.gravity = if (role == "user") Gravity.END else Gravity.START
        val bubbleCol = Ui.col(this)
        val bubble = TextView(this)
        bubble.textSize = 16f
        bubble.setLineSpacing(0f, 1.2f)
        // Long-press = text select (handles ke saath), hissa copy karo
        bubble.setTextIsSelectable(true)
        bubble.tag = text // poora asal text (links/code/line-breaks)
        bubble.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
        if (role == "user") {
            bubble.setTextColor(p.onAccent)
            bubble.background = Ui.gradient(22f, this)
            bubble.text = text
        } else {
            bubble.setTextColor(p.text)
            bubble.background = Ui.rounded(p.aiBubble, 22f, this, p.border, 1)
            bubble.text = Markdown.render(text, p.surface2)
            bubble.movementMethod = android.text.method.LinkMovementMethod.getInstance()
        }
        bubbleCol.addView(bubble)
        if (role == "ai") {
            val actions = Ui.row(this)
            actions.addView(actionBtn("⧉ Copy") {
                // Hamesha POORA jawab copy ho — label ya aadha text nahi
                val full = (bubble.tag as? String)
                    ?.takeIf { it.isNotBlank() } ?: text
                val cm = getSystemService(Context.CLIPBOARD_SERVICE)
                    as ClipboardManager
                cm.setPrimaryClip(
                    ClipData.newPlainText("Mahar AI", full))
                Toast.makeText(this, "Copy ho gaya ✓",
                    Toast.LENGTH_SHORT).show()
            })
            actions.addView(actionBtn("🔊 Sunao") {
                Voice.speak(this, text, force = true) })
            actions.addView(actionBtn("↻ Dobara") {
                if (lastUserText.isNotBlank() && !busy) sendMessage(lastUserText)
            })
            bubbleCol.addView(actions)
        }
        val maxW = (resources.displayMetrics.widthPixels * 0.82f).toInt()
        bubble.maxWidth = maxW
        if (role == "ai") {
            val avatar = MascotView(this)
            val alp = LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34))
            alp.rightMargin = Ui.dp(this, 8)
            alp.gravity = Gravity.TOP
            row.addView(avatar, alp)
        }
        row.addView(bubbleCol)
        val rlp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        rlp.topMargin = Ui.dp(this, 6)
        rlp.bottomMargin = Ui.dp(this, 2)
        chatBox.addView(row, rlp)
        if (animate) {
            row.alpha = 0f
            row.translationY = Ui.dp(this, 14).toFloat()
            row.animate().alpha(1f).translationY(0f).setDuration(280).start()
        }
        scrollToBottom()
        return bubble
    }

    private fun actionBtn(label: String, onClick: () -> Unit): TextView {
        val b = Ui.text(this, label, 12f, p.muted)
        b.setPadding(Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun showStatus(text: String) {
        if (!::statusLine.isInitialized) return
        statusLine.text = "⚙️ $text  (tap = saare steps)"
        statusLine.visibility = View.VISIBLE
    }

    private fun addStepView(text: String) {
        stepHistory.add(text)
        showStatus(text)
    }

    private fun addStep(text: String) {
        runOnUiThread {
            addStepView(text)
            current?.msgs?.add(Prefs.Msg("step", text, System.currentTimeMillis()))
            saveCurrent()
        }
        AgentState.updateStatus(text)
    }

    private fun showTyping() {
        hideTyping()
        val row = Ui.row(this)
        val avatar = MascotView(this)
        val alp = LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34))
        alp.rightMargin = Ui.dp(this, 8)
        row.addView(avatar, alp)
        val bubble = Ui.row(this)
        bubble.background = Ui.rounded(p.aiBubble, 22f, this, p.border, 1)
        bubble.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8))
        bubble.addView(TypingDotsView(this, p.accent))
        row.addView(bubble)
        val lp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = Ui.dp(this, 6)
        chatBox.addView(row, lp)
        typingRow = row
        scrollToBottom()
    }

    private fun hideTyping() {
        typingRow?.let { chatBox.removeView(it) }
        typingRow = null
    }

    private fun scrollToBottom() {
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        runOnUiThread {
            sendBtn.text = if (value) "■" else "➤"
            if (value) {
                sendBtn.animate().rotationBy(360f).setDuration(600).start()
            } else {
                sendBtn.rotation = 0f
            }
        }
    }

    /**
     * Box ka hukum bhejo — Enter, send button aur voice final teeno
     * yahin se. Busy ho to text box me MEHFOOZ rehta hai (ghayab nahi),
     * wajah saaf milti hai.
     */
    private fun sendComposer(shiftPressed: Boolean) {
        val text = input.text.toString().trim()
        if (text.isEmpty() && pendingAtts.isEmpty()) return
        val r = VoiceFlow.onEnter(text, busy, shiftPressed)
        when (r.action) {
            VoiceFlow.Action.SEND_NOW -> {
                input.setText("")
                heardPartial = ""
                voiceState = VoiceFlow.State.IDLE
                popAnimate(sendBtn)
                sendMessage(r.text)
            }
            VoiceFlow.Action.KEEP_IN_BOX ->
                Toast.makeText(this, r.message, Toast.LENGTH_LONG).show()
            else -> { }
        }
    }

    // ================= Voice input (composer) =================
    // Wahi mic toggle jo bubble badge par hai — dono sync rehte hain.
    private var cancelChatListen: (() -> Unit)? = null
    private var chatListening = false
    private var micTimeout: Runnable? = null

    private fun updateSpeakerIcon() {
        if (!::speakerBtn.isInitialized) return
        val on = Prefs.ttsOn(this)
        speakerBtn.text = if (on) "🔊" else "🔇"
        speakerBtn.alpha = if (on) 1f else 0.5f
        speakerBtn.background =
            if (on) Ui.circle(p.surface2) else null
    }

    private fun updateMicIcon() {
        val on = Prefs.micEnabled(this)
        micBtn.text = if (on) "🎙️" else "🔇"
        micBtn.alpha = if (on) 1f else 0.55f
        micBtn.background = if (on) Ui.gradientCircle() else null
        micBtn.setTextColor(if (on) p.onAccent else p.text)
    }

    /**
     * Mic tap = SUNO (toggle ka purana jhanjhat khatam: pehle mic pehle
     * se ON ho to tap use OFF kar deta tha, user samajhta tha sun nahi
     * raha). Sunte hue tap = "bas, bhej do". Long-press = mic OFF.
     */
    private fun voiceInput() {
        micBtn.performHapticFeedback(
            android.view.HapticFeedbackConstants.KEYBOARD_TAP)
        val r = VoiceFlow.onMicTap(voiceState, heardPartial)
        when (r.action) {
            VoiceFlow.Action.SEND_NOW -> {
                // Suna hua hukum box me daal kar foran bhejo
                cancelChatListen?.invoke(); cancelChatListen = null
                chatListening = false
                input.setText(r.text)
                input.setSelection(input.text.length)
                voiceState = VoiceFlow.State.HEARD
                sendComposer(shiftPressed = false)
            }
            VoiceFlow.Action.STOP_LISTEN -> {
                cancelChatListen?.invoke(); cancelChatListen = null
                chatListening = false
                voiceState = VoiceFlow.State.IDLE
                micBtn.animate().scaleX(1f).scaleY(1f)
                    .setDuration(300).start()
                input.hint = "Mahar AI ko hukum do… (mic dabao to sunoon ga)"
            }
            else -> {
                if (!Perms.micOn(this)) {
                    Prefs.setMicEnabled(this, true)
                    Perms.requestMic(this)
                    showVoiceError("Microphone ki permission nahi hai — " +
                        "permission do, phir mic dabao, main sunoon ga 🎙️")
                    return
                }
                Prefs.setMicEnabled(this, true)
                updateMicIcon()
                listenChat()
            }
        }
    }

    /** Voice error: wajah saaf Roman Urdu + retry button chat me. */
    private fun showVoiceError(msg: String) {
        voiceState = VoiceFlow.State.ERROR
        input.hint = msg
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        runOnUiThread {
            addBubble("ai", "🎙️ $msg", animate = true)
            val retry = actionBtn("🔄 Dobara suno") { voiceInput() }
            chatBox.addView(retry)
            scrollToBottom()
        }
    }

    private fun listenChat() {
        if (chatListening) return
        if (busy) {
            Toast.makeText(this, "Kaam chal raha hai — khatam hote hi " +
                "mic dabao, ya hukum likh kar Enter dabao (box me " +
                "mehfooz rahega).", Toast.LENGTH_LONG).show()
            return
        }
        Voice.stopSpeaking()
        chatListening = true
        voiceState = VoiceFlow.State.LISTENING
        heardPartial = ""
        voiceBaseText = input.text.toString().trim()
        // Listening state FORAN saaf dikhe: mic bara + hint + status
        micBtn.text = "🎙️"
        micBtn.background = Ui.gradientCircle()
        micBtn.setTextColor(p.onAccent)
        micBtn.animate().scaleX(1.3f).scaleY(1.3f).setDuration(300).start()
        input.hint = "🎙️ Sun raha hoon… bolo (tap = bhej do)"
        showStatus("🎙️ Sun raha hoon… bolo")
        micTimeout?.let { main.removeCallbacks(it) }
        micTimeout = Runnable {
            if (!chatListening) return@Runnable
            // Timeout par suna hua hukum CANCEL nahi — mukammal karo
            val heard = heardPartial.trim()
            cancelChatListen?.invoke(); cancelChatListen = null
            chatListening = false
            val r = VoiceFlow.onTimeoutOrError(heard, busy,
                "Kuch suna nahi — mic dabao aur dobara bolo 🎙️")
            handleVoiceResult(r)
        }
        main.postDelayed(micTimeout!!, 20000)
        cancelChatListen = Voice.listenOnce(this,
            onState = { state ->
                if (state == "listening") return@listenOnce
                micTimeout?.let { main.removeCallbacks(it) }
                chatListening = false
                micBtn.animate().scaleX(1f).scaleY(1f)
                    .setDuration(300).start()
                updateMicIcon()
                if (state.startsWith("error:")) {
                    val parts = state.removePrefix("error:")
                        .split(":", limit = 2)
                    val msg = if (parts.size == 2) parts[1] else parts[0]
                    // Kuch suna tha to error par bhi hukum mukammal
                    val r = VoiceFlow.onTimeoutOrError(
                        heardPartial, busy, msg)
                    handleVoiceResult(r)
                }
            },
            onResult = { text ->
                if (Voice.isSpeaking() &&
                    Voice.isEcho(text, Voice.currentSpokenText()) &&
                    !Voice.isStopCommand(text)) {
                    voiceState = VoiceFlow.State.IDLE
                    main.postDelayed({ listenChat() }, 500)
                    return@listenOnce
                }
                if (Voice.isSpeaking()) Voice.stopSpeaking()
                if (Voice.isStopCommand(text)) {
                    voiceState = VoiceFlow.State.IDLE
                    input.hint = "Ruk gaya 🤐 — bolo…"
                    main.postDelayed({ listenChat() }, 500)
                    return@listenOnce
                }
                if (Voice.isMicOffCommand(text)) {
                    Prefs.setMicEnabled(this, false)
                    voiceState = VoiceFlow.State.IDLE
                    updateMicIcon()
                    input.hint = "Mic band hai — 🎙️ dabao to sunoon ga"
                    Toast.makeText(this, "Mic band hai 🔇",
                        Toast.LENGTH_SHORT).show()
                    return@listenOnce
                }
                val full = listOf(voiceBaseText, text)
                    .filter { it.isNotBlank() }.joinToString(" ")
                handleVoiceResult(VoiceFlow.onFinal(full, busy))
                // Jawab ke baad mic ON ho to phir suno
                main.postDelayed({
                    fun check() {
                        if (!Prefs.micEnabled(this) ||
                            voiceState == VoiceFlow.State.LISTENING) return
                        if (busy) main.postDelayed({ check() }, 1200)
                        else listenChat()
                    }
                    check()
                }, 1500)
            },
            onPartial = { partial ->
                if (Voice.isSpeaking() &&
                    (Voice.isStopCommand(partial) ||
                        !Voice.isEcho(partial, Voice.currentSpokenText()))) {
                    Voice.stopSpeaking()
                    input.hint = "Ruk gaya 🤐 — bolo…"
                } else {
                    // Live partial alfaaz seedha TYPE BOX me
                    heardPartial = partial
                    val shown = listOf(voiceBaseText, partial)
                        .filter { it.isNotBlank() }.joinToString(" ")
                    input.setText(shown)
                    input.setSelection(input.text.length)
                    input.hint = "🎙️ Sun raha hoon… (tap = bhej do)"
                }
            })
    }

    /** VoiceFlow ka faisla UI par lagao. */
    private fun handleVoiceResult(r: VoiceFlow.Result) {
        voiceState = r.state
        when (r.action) {
            VoiceFlow.Action.SEND_NOW -> {
                input.setText(r.text)
                input.setSelection(input.text.length)
                heardPartial = ""
                sendComposer(shiftPressed = false)
            }
            VoiceFlow.Action.KEEP_IN_BOX -> {
                input.setText(r.text)
                input.setSelection(input.text.length)
                Toast.makeText(this, r.message, Toast.LENGTH_LONG).show()
            }
            VoiceFlow.Action.SHOW_ERROR -> showVoiceError(r.message)
            else -> { }
        }
        if (r.action != VoiceFlow.Action.SHOW_ERROR)
            input.hint = "Mahar AI ko hukum do…"
    }

    // ================= Agent loop =================

    // ================= Attachments (📎) =================
    private fun showAttachMenu() {
        // Premium attach dialog — har option saaf nazar aye, Cancel +
        // bahir tap se band. (setMessage+setItems items chhupa deta
        // tha, wahi purana bug tha.)
        val box = Ui.col(this)
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 18),
            Ui.dp(this, 20), Ui.dp(this, 12))
        box.addView(Ui.text(this, "📎 Kya bhejna hai?", 19f, p.text,
            bold = true))
        box.addView(Ui.space(this, 4))
        box.addView(Ui.text(this,
            "File sirf tumhare apne AI provider ko jayegi. Tasveer/" +
                "video samajhne ke liye Gemini sab se best hai.",
            13f, p.muted))
        box.addView(Ui.space(this, 12))
        val dialog = AlertDialog.Builder(this).setView(box).create()
        val options = listOf(
            "📷  Camera se tasveer" to { openCamera() },
            "🖼️  Gallery photo / screenshot" to
                { pickAttachment("image/*") },
            "🎬  Video" to { pickAttachment("video/*") },
            "📄  Document (PDF/DOC/TXT)" to { pickAttachment("*/*") },
            "🎧  Audio / voice note" to { pickAttachment("audio/*") })
        for ((label, action) in options) {
            val row = Ui.text(this, label, 16f, p.text)
            row.background = Ui.rounded(p.surface2, 16f, this, p.border, 1)
            row.setPadding(Ui.dp(this, 16), Ui.dp(this, 14),
                Ui.dp(this, 16), Ui.dp(this, 14))
            Ui.pressAnim(row)
            row.setOnClickListener { dialog.dismiss(); action() }
            box.addView(row)
            box.addView(Ui.space(this, 8))
        }
        val cancel = Ui.text(this, "Cancel", 15f, p.muted, bold = true)
        cancel.gravity = Gravity.CENTER
        cancel.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6))
        cancel.setOnClickListener { dialog.dismiss() }
        box.addView(cancel)
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
        dialog.window?.setBackgroundDrawable(
            Ui.rounded(p.surface, 24f, this, p.border, 1))
    }

    private fun pickAttachment(mime: String) {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            startActivityForResult(intent, 201)
        } catch (e: Exception) {
            Toast.makeText(this, "File picker nahi khula",
                Toast.LENGTH_LONG).show()
        }
    }

    private fun openCamera() {
        try {
            val file = java.io.File(cacheDir,
                "camera_${System.currentTimeMillis()}.jpg")
            cameraUri = androidx.core.content.FileProvider.getUriForFile(
                this, packageName + ".files", file)
            val intent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                .putExtra(android.provider.MediaStore.EXTRA_OUTPUT, cameraUri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            startActivityForResult(intent, 202)
        } catch (e: Exception) {
            Toast.makeText(this, "Camera nahi khula", Toast.LENGTH_LONG).show()
        }
    }

    private fun renderAttachRow() {
        if (!::attachRow.isInitialized) return
        attachRow.removeAllViews()
        attachRow.visibility = if (pendingAtts.isEmpty()) View.GONE
            else View.VISIBLE
        for (att in pendingAtts) {
            val chip = Ui.chip(this, p,
                Attachments.icon(att.mime) + " " + att.name.take(18) + " ✕")
            val lp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = Ui.dp(this, 6)
            chip.setOnClickListener {
                pendingAtts.remove(att)
                renderAttachRow()
            }
            attachRow.addView(chip, lp)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int,
                                  data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            201 -> {
                val uris = mutableListOf<Uri>()
                val clip = data?.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount)
                        uris.add(clip.getItemAt(i).uri)
                }
                data?.data?.let { if (it !in uris) uris.add(it) }
                for (uri in uris) {
                    try {
                        contentResolver.takePersistableUriPermission(uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (e: Exception) { }
                    pendingAtts.add(Attachments.describe(this, uri))
                }
                renderAttachRow()
                if (pendingAtts.isNotEmpty()) {
                    Toast.makeText(this,
                        "📎 ${pendingAtts.size} file lag gayi — sawal likh " +
                            "kar bhejo, ya seedha send dabao.",
                        Toast.LENGTH_LONG).show()
                }
            }
            202 -> {
                cameraUri?.let {
                    pendingAtts.add(Attachments.Att(it, "camera.jpg",
                        "image/jpeg"))
                    renderAttachRow()
                }
            }
        }
    }

    private var pendingSendAtts: List<Attachments.Att> = emptyList()

    private fun readAttText(att: Attachments.Att): String = try {
        contentResolver.openInputStream(att.uri)?.use {
            it.readBytes().take(2_000_000).toByteArray()
                .toString(Charsets.UTF_8)
        } ?: ""
    } catch (e: Exception) { "" }

    private fun sendMessage(rawText: String) {
        val text = rawText.trim()
        if ((text.isEmpty() && pendingAtts.isEmpty()) || busy) return
        pendingSendAtts = pendingAtts.toList()
        pendingAtts.clear()
        renderAttachRow()
        if (current == null) current = newChatInternal()
        val chat = current!!
        if (chat.msgs.isEmpty()) {
            chatBox.removeAllViews()
            chat.title = text.take(36)
        }
        lastUserText = text
        val attLabel = if (pendingSendAtts.isNotEmpty())
            pendingSendAtts.joinToString("\n") {
                Attachments.icon(it.mime) + " " + it.name } +
                if (text.isNotEmpty()) "\n" else ""
        else ""
        chat.msgs.add(Prefs.Msg("user", attLabel + text,
            System.currentTimeMillis()))
        saveCurrent()
        addBubble("user", attLabel + text, animate = true)
        showTyping()
        setBusy(true)
        AgentState.begin()
        Thread { agentLoop(chat) }.start()
    }

    private fun agentLoop(chat: Prefs.Chat) {
        try {
            // ATTACHMENTS: tasveer/video/document/audio asal me dekho/parho
            if (pendingSendAtts.isNotEmpty()) {
                val atts = pendingSendAtts
                pendingSendAtts = emptyList()
                // v2.2 SEEKHO: skill file / backup / screenshot-video se seekhna
                val learnIntent = Seekho.isLearnCommand(lastUserText) ||
                    lastUserText.lowercase().let {
                        it.contains("seekh") || it.contains("sikha") ||
                        it.contains("skill") || it.contains("import") ||
                        it.contains("backup")
                    }
                for (att in atts) {
                    val lower = att.name.lowercase()
                    val isText = lower.endsWith(".md") || lower.endsWith(".txt") ||
                        lower.endsWith(".json") || att.mime.startsWith("text")
                    if (isText) {
                        val body = readAttText(att)
                        if (body.isNotBlank() &&
                            (body.contains("mahar-learned-skills/1") ||
                             body.contains("mahar-ai-backup/1"))) {
                            finishAnswer(chat, Backup.importJson(this, body, null))
                            return
                        }
                        if (body.isNotBlank() &&
                            (learnIntent || Seekho.looksLikeSkillFile(body) ||
                             lower == "skill.md")) {
                            val r = Seekho.learn(this, body, "skill_file", att.name)
                            finishAnswer(chat, "🎓 " + r.message)
                            return
                        }
                    }
                }
                if (learnIntent && atts.any {
                        it.mime.startsWith("image") ||
                        it.mime.startsWith("video") }) {
                    // Dekh kar seekho: vision se steps nikalo, skill banao
                    val seen = Attachments.analyze(this, atts,
                        "Is screenshot/video ko gaur se dekho. Jo kaam ho raha " +
                        "hai us ke steps numbered list me likho: pehle kya, " +
                        "phir kya, konsa button/label dabana hai, aakhir me " +
                        "verify kaise hoga. Sirf steps likho, lecture nahi.") {
                        step -> addStep(step)
                    }
                    val title = lastUserText.replace(
                        Regex("(?i)ye|yeh|seekh lo|sikha do|skill"), "")
                        .trim().take(50)
                    val r = Seekho.learn(this, seen, "screenshot",
                        atts.first().name)
                    finishAnswer(chat, "👁️ Dekh kar seekh liya.\n🎓 " + r.message +
                        if (title.isNotBlank()) "" else "")
                    return
                }
                val answer = Attachments.analyze(this, atts, lastUserText) {
                    step -> addStep(step)
                }
                finishAnswer(chat, answer)
                return
            }
            // v2.2: chat bata kar / skill file paste kar ke seekhna
            if (Seekho.isLearnCommand(lastUserText) ||
                Seekho.looksLikeSkillFile(lastUserText)) {
                val r = Seekho.learn(this, Seekho.learnBody(lastUserText),
                    "chat")
                finishAnswer(chat, "🎓 " + r.message)
                return
            }
            val low22 = lastUserText.lowercase()
            // 🔴 Live Session fastpath: voice/text hukum, AI key nahi chahiye
            if (LiveSession.isStopCommand(lastUserText)) {
                if (LiveSessionStatus.isActive()) {
                    LiveSessionService.stop(this,
                        LiveEndReason.USER_VOICE)
                    finishAnswer(chat, "⏹ Live Session band kar diya.")
                } else finishAnswer(chat,
                    "Live Session chal hi nahi raha — band hai.")
                return
            }
            if (LiveSession.isStartCommand(lastUserText)) {
                if (LiveSessionStatus.isActive()) {
                    val s = LiveSessionStatus.snapshot()
                    finishAnswer(chat, "🔴 Live Session pehle se chal " +
                        "raha hai — " +
                        LiveSession.formatClock(s.remainingMs) +
                        " bacha hai. Band karna ho to kaho: live band karo.")
                } else {
                    LiveSession.parseDuration(lastUserText)?.let {
                        LiveSessionPrefs.setDurationMin(this, it)
                    }
                    var started = false
                    val latch = java.util.concurrent.CountDownLatch(1)
                    runOnUiThread {
                        started = startLiveSession()
                        latch.countDown()
                    }
                    try { latch.await(3,
                        java.util.concurrent.TimeUnit.SECONDS) }
                    catch (e: Exception) { }
                    finishAnswer(chat, if (started)
                        "🔴 Live Session shuru — " +
                            "${LiveSessionPrefs.durationMin(this)} minute. " +
                            "Bolo, sun raha hoon. Band: \"live band karo\" " +
                            "ya laal pill tap karo."
                    else "🔴 Live Session shuru nahi hua — upar wala " +
                        "paigham dekho (mic permission / feature OFF).")
                }
                return
            }
            if (low22.contains("seekhi skill") ||
                low22.contains("seekhi hui skill") ||
                low22 == "skills dikhao") {
                finishAnswer(chat, "🎓 Seekhi hui skills:\n" +
                    Seekho.summaryList(this))
                return
            }
            if (low22.contains("data bachao")) {
                val on = !(low22.contains("off") || low22.contains("band"))
                Prefs.setDataBachao(this, on)
                runOnUiThread {
                    updateDataChip()
                    if (::web.isInitialized) applyWebSettings()
                }
                finishAnswer(chat, if (on)
                    "📶 Data Bachao ON kar diya — ab text-only jawab, " +
                    "browser me tasveer/video auto-load band, research " +
                    "sirf khulasa, awaaz offline, bari download sirf Wi-Fi par."
                else "📶 Data Bachao OFF kar diya.")
                return
            }
            if (low22.contains("queue") &&
                (low22.contains("dikhao") || low22.contains("kya hai") ||
                 low22.contains("list"))) {
                finishAnswer(chat, OfflineQueue.summary(this))
                return
            }
            // FEATURE COMMANDS: reminder / kharcha / briefing (local, tez)
            if (FeatureToggles.isOn(this, "reminders")) {
                Reminders.parseCommand(lastUserText)?.let { (what, time) ->
                    Reminders.add(this, what, time)
                    val whenText = java.text.SimpleDateFormat(
                        "d MMM, h:mm a", java.util.Locale.ENGLISH)
                        .format(java.util.Date(time))
                    finishAnswer(chat, "⏰ Reminder lag gaya: $what — " +
                        "$whenText par yaad dila doon ga.")
                    return
                }
            }
            if (FeatureToggles.isOn(this, "expense")) {
                Expenses.parseCommand(lastUserText)?.let {
                    (amount, cat, note) ->
                    Expenses.add(this, amount, cat, note)
                    finishAnswer(chat, "💰 Kharcha likh liya: Rs $amount " +
                        "($cat). Is mahinay ka kul: " +
                        Expenses.monthReport(this).lineSequence().first())
                    return
                }
            }
            val lt = lastUserText.lowercase()
            if (lt.contains("briefing") &&
                FeatureToggles.isOn(this, "briefing")) {
                finishAnswer(chat, Briefing.build(this))
                return
            }
            if (lt.contains("notification") &&
                (lt.contains("khulasa") || lt.contains("summary"))) {
                finishAnswer(chat, NotifLog.digest(this))
                return
            }
            // "call kyon nahi utha rahe" = diagnose intent (v2.0)
            if (CallDiag.isCallQuestion(lastUserText)) {
                ClaudeReport.noteTask(lastUserText)
                finishAnswer(chat, CallDiag.summaryText(this))
                return
            }
            ClaudeReport.noteTask(lastUserText)
            Jarvis.recordCommand(this, lastUserText)
            // JARVIS CLONE: ek saans multi-command + instant local
            // (bina internet/AI key). Har hukum ka result alag line.
            val multiParts = JarvisClone.splitCommands(lastUserText)
            if (multiParts.size > 1) {
                var anyInstant = false
                val results = MultiTask.runSequence(multiParts) { part ->
                    AgentState.updateStatus("Kaam chal raha hai: $part")
                    addStep("▶ $part")
                    val r = JarvisClone.handleInstant(this, part)
                        ?: Jarvis.handleLocal(this, part)
                    if (r != null) anyInstant = true
                    Thread.sleep(350)
                    r
                }
                if (anyInstant) {
                    finishAnswer(chat, MultiTask.report(results))
                    return
                }
            }
            JarvisClone.handleInstant(this, lastUserText)?.let { local ->
                finishAnswer(chat, local)
                return
            }
            Jarvis.handleLocal(this, lastUserText)?.let { local ->
                finishAnswer(chat, local)
                return
            }
            // "update check karo" = in-app update (v1.9)
            val lowUpd = lastUserText.lowercase()
            if (lowUpd.contains("update check") ||
                lowUpd.contains("naya version") ||
                lowUpd == "update karo") {
                AppUpdater.check(this) { msg ->
                    addBubble("ai", msg, animate = true)
                }
                finishAnswer(chat, "🔄 Update check kar raha hoon…")
                return
            }
            // "report bhejo" = Muse ko report (v1.9)
            val lowRep = lastUserText.lowercase()
            if (lowRep.contains("report bhejo") ||
                lowRep.contains("report bhej") ||
                lowRep.contains("Muse ko report")) {
                val body = ClaudeReport.build(this)
                val opened = ClaudeReport.openEmail(this, body)
                if (!opened) ClaudeReport.share(this, body)
                finishAnswer(chat, "📧 " + ClaudeReport.TELL_USER)
                return
            }
            // User ka rule/pasand hukum me aye to foran yaad (v1.9) —
            // purana same-topic rule khud badal jata hai.
            MemoryRules.detectRuleInCommand(lastUserText)?.let { rule ->
                Prefs.addMemory(this, rule)
                addStep("🧠 Rule yaad kar liya: $rule")
            }
            // User ki correction = lesson, hamesha yaad rakho
            Lessons.parseCorrection(lastUserText)?.let { lesson ->
                Lessons.addLesson(this, lesson)
                addStep("🧠 Seekh liya: $lesson")
            }
            // OFFLINE hukum: internet/API key ke baghair bhi chalte hain
            val offlineCmd = Offline.parse(lastUserText)
            if (offlineCmd != null) {
                if (offlineCmd is Offline.Cmd.Games) {
                    runOnUiThread { Offline.openGames(this) }
                    finishAnswer(chat, "🎮 Offline games khol diye — Mahar Jump " +
                        "aur Snake, bina internet ke. Khelo!")
                } else {
                    val ans = Offline.execute(this, offlineCmd)
                    if (ans != null) finishAnswer(chat, ans)
                }
                return
            }
            // AUTO-LEARNING replay: wahi ya milta-julta kaam pehle
            // seekha hua hai to wahi steps seedha, LLM call ke baghair
            // (tez). Risky steps par executeTool ke confirmation gates
            // replay me bhi waisay hi lagte hain. Step fail ho (screen
            // badal gayi) to replay rukta hai aur LLM plan seekhe steps
            // ke saath (Knowledge.similarPrompt) aage badhta hai; naya
            // kamyab tareeqa version+1 ban kar save hota hai.
            var replayOkSteps = listOf<Pair<String, String>>()
            val learned = Lessons.findSimilar(this, lastUserText)
            if (learned != null && MaharAccessibilityService.isOn()) {
                val steps = try {
                    val arr = JSONArray(learned.stepsJson)
                    (0 until arr.length()).mapNotNull {
                        ToolProtocol.parse(arr.optString(it))
                    }
                } catch (e: Exception) { emptyList() }
                if (steps.size >= 2) {
                    addStep("🧠 Ye kaam pehle seekha hua hai " +
                        "(v${learned.version}) — wahi tareeqa chala " +
                        "raha hoon…")
                    val t0 = System.currentTimeMillis()
                    var lastResult = ""
                    var okAll = true
                    val donePairs = mutableListOf<Pair<String, String>>()
                    replayingLearned = true
                    try {
                        for (step in steps) {
                            if (AgentState.stopped) { okAll = false; break }
                            lastResult = executeTool(step)
                            if (stepFailed(lastResult)) {
                                okAll = false; break
                            }
                            donePairs.add(step.toString() to lastResult)
                        }
                    } finally { replayingLearned = false }
                    Lessons.noteReplay(this, learned.key, okAll,
                        System.currentTimeMillis() - t0)
                    if (okAll) {
                        finishAnswer(chat, "Ho gaya ✅ (seekhe hue " +
                            "tareeqe se, baghair dobara soche)\n" +
                            lastResult.lineSequence()
                                .firstOrNull().orEmpty())
                        return
                    }
                    // Jo steps chal gaye wo naye record ka hissa rahen
                    replayOkSteps = donePairs
                    addStep("Seekha tareeqa is dafa pura nahi chala " +
                        "(screen badli lagti hai) — naya plan bana " +
                        "raha hoon, phir ye bhi seekh loon ga…")
                }
            }
            // FAST-PATH: saade hukum bina LLM call ke foran
            val fast = FastPath.parse(lastUserText)
            if (fast is FastPath.Action.Time) {
                val now = java.text.SimpleDateFormat("h:mm a, EEEE d MMMM yyyy",
                    java.util.Locale.ENGLISH).format(java.util.Date())
                finishAnswer(chat, "Abhi waqt hai: $now")
                return
            }
            if (fast is FastPath.Action.Tool) {
                addStep("⚡ Foran kar raha hoon…")
                val result = executeTool(fast.json)
                val answer = fast.doneText.ifBlank {
                    result.lineSequence().firstOrNull() ?: "Ho gaya."
                }
                finishAnswer(chat, answer)
                return
            }

            // Taaza maloomat wala sawal = research lazmi, toggle OFF ho tab bhi
            val autoResearch = !researchOn && Research.needsResearch(lastUserText)
            if (autoResearch) {
                addStep("🔎 Taaza maloomat ka sawal hai — pehle online research " +
                    "kar raha hoon, phir jawab doon ga.")
            }
            val system = Knowledge.systemPrompt(this, researchOn || autoResearch,
                lastUserText)
            val history = mutableListOf<AiEngine.Turn>()
            for (m in chat.msgs.takeLast(16)) {
                when (m.role) {
                    "user" -> history.add(AiEngine.Turn("user", m.text))
                    "ai" -> history.add(AiEngine.Turn("assistant", m.text))
                }
            }
            // Internet/API key na ho: hukum QUEUE me save, net aate hi khud
            if (!Prefs.hasAnyKey(this) || !Offline.isOnline(this)) {
                if (!Offline.isOnline(this) && Prefs.hasAnyKey(this)) {
                    val item = OfflineQueue.enqueue(this, lastUserText)
                    runOnUiThread { updateQueueChip() }
                    finishAnswer(chat,
                        "📴 Internet band hai — tumhara hukum queue me save " +
                        "kar liya hai 🕐\n\"" + item.text + "\"\n" +
                        "Net aate hi khud chala kar report doon ga, dobara " +
                        "kehna nahi parega." +
                        if (item.risky) "\n⚠️ Ye risky kaam hai — chalane se " +
                            "pehle tumhari ijazat loon ga." else "" +
                        "\n\nTab tak offline kaam chal sakte hain:\n" +
                        Offline.offlineHelp())
                    return
                }
                val why = "Abhi API key nahi lagi, is liye online dimaag " +
                    "nahi chal sakta."
                finishAnswer(chat, "📴 $why\n\n" + Offline.offlineHelp())
                return
            }
            // Search fast-path: pehli LLM call bacha li, result seedha model ko
            if (fast is FastPath.Action.Search) {
                addStep("🔎 Search kar raha hoon: ${fast.query}")
                showBrowser()
                val result = loadAndRead(normalizeUrl(fast.query))
                history.add(AiEngine.Turn("user",
                    "TOOL RESULT: " + result.take(if (Prefs.dataBachao(this)) 1400 else 3500) +
                    "\nAb is search result se mukammal jawab do, links ke saath."))
            }

            var finalText: String? = null
            var llmCalls = 0
            var toolSteps = 0
            var planFailures = 0
            var jsonRetries = 0
            val taskStartMs = System.currentTimeMillis()
            // (step, result) joray — record sirf kamyab steps ka hota hai
            val executedPairs = replayOkSteps.toMutableList()
            var lastToolResult = replayOkSteps.lastOrNull()?.second ?: ""
            while (llmCalls < 6 && toolSteps < JarvisClone.MAX_STEPS) {
                if (AgentState.waitIfPaused()) {
                    finalText = "Kaam rok diya gaya hai. Jab chaho, phir keh do."
                    break
                }
                AgentState.updateStatus("Soch raha hoon…")
                // App/research kaam tez model se; aam guftagu quality model se
                // (warna lamba jawab token cap se kat sakta hai)
                val taskLike = researchOn || autoResearch ||
                    Playbooks.select(lastUserText).isNotBlank() ||
                    fast is FastPath.Action.Search
                val reply = AiEngine.chat(this, system, history,
                    fast = taskLike || toolSteps > 0,
                    onStep = { addStep(it) })
                llmCalls++
                val plan = ToolProtocol.parsePlan(reply)
                    ?: ToolProtocol.parsePlanSalvage(reply)
                val single = if (plan == null) parseTool(reply) else null
                if (plan == null && single == null) {
                    // JSON jaisa jawab parse na ho to raw JSON user ko mat
                    // dikhao — model ko theek karne ka mauqa do
                    if (ToolProtocol.looksLikeToolJson(reply) && jsonRetries < 2) {
                        jsonRetries++
                        history.add(AiEngine.Turn("assistant", reply))
                        history.add(AiEngine.Turn("user",
                            "Tumhara tool JSON parse nahi hua. SIRF sahi JSON " +
                            "bhejo, is shakl me: {\"plan\":[{\"tool\":\"open_app\"," +
                            "\"name\":\"YouTube\"}]} — aur kuch nahi."))
                        continue
                    }
                    finalText = reply
                    break
                }
                val steps = plan ?: listOf(single!!)
                history.add(AiEngine.Turn("assistant", reply))
                val results = StringBuilder()
                for ((i, step) in steps.withIndex()) {
                    if (AgentState.stopped) break
                    toolSteps++
                    // Plan checklist: ticking steps user ko dikhte hain
                    val arg = step.optString("name").ifBlank {
                        step.optString("text") }.ifBlank {
                        step.optString("number") }.ifBlank {
                        step.optString("query") }
                    val label = PhoneHarness.toolLabel(
                        step.optString("tool"), arg)
                    if (steps.size > 1) addStep(PhoneHarness
                        .checklistLine(i, steps.size, label, false))
                    val result = executeTool(step)
                    if (JarvisClone.isSensitiveScreen(result)) {
                        finalText = JarvisClone.SENSITIVE_MSG
                        break
                    }
                    executedPairs.add(step.toString() to result)
                    lastToolResult = result
                    if (steps.size > 1 && !stepFailed(result))
                        addStep(PhoneHarness.checklistLine(
                            i, steps.size, label, true))
                    val cap = if (step.optString("tool").startsWith("browser"))
                        3500 else 1800
                    results.append("STEP ${i + 1} ${step.optString("tool")}: ")
                        .append(result.take(cap)).append("\n")
                    if (stepFailed(result)) {
                        planFailures++
                        results.append("(Plan yahan ruka — screen umeed se " +
                            "alag hai ya step fail hua. Naya plan banao.)\n")
                        break
                    }
                }
                if (AgentState.stopped) {
                    finalText = "Kaam rok diya gaya hai."
                    break
                }
                history.add(AiEngine.Turn("user", "TOOL RESULT:\n$results"))
                if (planFailures >= 2) {
                    // Do dafa plan fail: ab ehtiyaat se aik aik step
                    history.add(AiEngine.Turn("user",
                        "CAREFUL MODE: do plan fail ho chuke hain. Ab aik waqt " +
                        "me SIRF AIK tool bhejo. Pehle screen_read se asal " +
                        "screen parho, phir jo label screen par Waqai hai " +
                        "wahi tap karo. Haar mat maano, dusra rasta try karo " +
                        "(scroll, ⋮ menu, search, share-sheet)."))
                    planFailures = 0
                }
            }
            if (finalText == null) {
                history.add(AiEngine.Turn("user",
                    "Ab tool band. Jo maloomat mili hai usi se mukammal jawab do: " +
                    "kya ho gaya, kya baaki hai."))
                finalText = try {
                    AiEngine.chat(this, system, history)
                } catch (e: Exception) {
                    "Kaafi steps ho gaye lekin mukammal jawab nahi ban saka. " +
                    "Sawal chhota kar ke phir poochho."
                }
            }
            // AUTO-LEARNING: jo kaam kamyab ho gaya, us ke sirf
            // kamyab steps khud seekh lo — "seekho" kehna nahi parta.
            // Status sirf pehli dafa / naya version bane tab.
            val okSteps = Lessons.onlySuccessful(executedPairs)
            if (okSteps.size >= 2 && finalText != null &&
                !finalText!!.contains("rok diya")) {
                val outcome = Lessons.recordSuccess(this, lastUserText,
                    okSteps,
                    System.currentTimeMillis() - taskStartMs,
                    lastToolResult)
                if (outcome == Lessons.RecordOutcome.NEW ||
                    outcome == Lessons.RecordOutcome.VERSION_BUMP) {
                    addStep("🧠 Seekh liya — agli baar ye kaam " +
                        "jaldi hoga")
                }
            }
            finishAnswer(chat, finalText ?: "Jawab nahi ban saka. Dobara try karo.")
        } catch (e: AiEngine.AiError) {
            // Wahi error baar baar nahi: aik dafa, saaf wajah + hal
            val now = System.currentTimeMillis()
            val repeated = e.urdu == lastErrorText && now - lastErrorAt < 120000
            lastErrorText = e.urdu
            lastErrorAt = now
            runOnUiThread {
                hideTyping()
                if (!repeated) {
                    addBubble("ai", "⚠️ " + e.urdu +
                        "\n\nTumhara hukum yaad hai: \"" + lastUserText +
                        "\" — masla theek ho to neeche wala button dabao, " +
                        "wahi kaam wahi se jaari karoon ga.", animate = true)
                    val retry = actionBtn("🔄 Dobara try karo") {
                        sendMessage(lastUserText)
                    }
                    chatBox.addView(retry)
                    scrollToBottom()
                } else addStep("⚠️ Wahi masla hai — upar wala hal try karo.")
            }
            AgentState.updateStatus("Masla aya — chat mein tafseel hai")
            if (!repeated && Prefs.shouldSpeakReply(this,
                    OverlayService.ownAppForeground())) {
                Voice.speak(this, "Masla aya hai, tafseel screen par hai.")
            }
        } catch (e: Exception) {
            runOnUiThread {
                hideTyping()
                addBubble("ai", "⚠️ Kuch ghalat ho gaya (${e.javaClass.simpleName}). " +
                    "Dobara try karo.", animate = true)
            }
        } finally {
            AgentState.end()
            setBusy(false)
            // Queue me ruka hukum (popup mic wala bhi) ab chalao
            main.postDelayed({ drainQueue() }, 900)
        }
    }

    private fun stepFailed(result: String): Boolean =
        Lessons.isFailureResult(result)

    /** Tool waits: replay me chhote (seekha kaam jaldi), warna aam. */
    private fun pause(ms: Long) {
        Thread.sleep(if (replayingLearned)
            maxOf(250L, (ms * 0.55).toLong()) else ms)
    }

    private fun finishAnswer(chat: Prefs.Chat, answer: String) {
        chat.msgs.add(Prefs.Msg("ai", answer, System.currentTimeMillis()))
        saveCurrent()
        runOnUiThread {
            hideTyping()
            typewriterBubble(answer)
        }
        AgentState.updateStatus("Ho gaya ✅ — mic dabao aur agla hukum do")
        // Queue wala hukum mukammal: report notification + agla chalao
        if (executingQueuedId >= 0) {
            executingQueuedId = -1L
            OfflineQueue.notify(this, "🕐 Queue wala hukum ho gaya ✅",
                answer.take(110))
            main.postDelayed({ drainQueue() }, 1500)
        }
        // Voice rule: app andar text only, bubble par awaaz
        if (Prefs.shouldSpeakReply(this,
                OverlayService.ownAppForeground()))
            Voice.speak(this, answer)
    }

    private fun typewriterBubble(fullText: String) {
        val bubble = addBubble("ai", "", animate = true)
        bubble.tag = fullText // typewriter ke darmiyan bhi poora copy
        var shown = 0
        val step = maxOf(4, fullText.length / 60)
        val runnable = object : Runnable {
            override fun run() {
                shown = minOf(fullText.length, shown + step)
                bubble.text = fullText.substring(0, shown)
                scrollToBottom()
                if (shown < fullText.length) {
                    main.postDelayed(this, 22)
                } else {
                    bubble.text = Markdown.render(fullText, p.surface2)
                    scrollToBottom()
                }
            }
        }
        main.post(runnable)
    }

    private fun parseTool(reply: String): JSONObject? = ToolProtocol.parse(reply)

    // ================= Tools =================
    /**
     * Tool watchdog: har tool ki had (ToolGuard) + progress heartbeat.
     * Lambe task freeze nahi honge — had guzre to cancel + wajah +
     * retry ka rasta. Confirmation ka intezaar timeout me nahi ginta.
     */
    private fun executeTool(tool: JSONObject): String {
        val name = tool.optString("tool")
        val timeout = ToolGuard.timeoutMs(name)
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "mahar-tool-$name").apply { isDaemon = true }
        }
        val started = System.currentTimeMillis()
        AgentState.beat()
        val future = exec.submit<String> { executeToolInner(tool) }
        try {
            while (true) {
                try {
                    return future.get(5, TimeUnit.SECONDS)
                } catch (e: java.util.concurrent.TimeoutException) {
                    val elapsed = System.currentTimeMillis() - started
                    AgentState.beat()
                    if (elapsed > 8000)
                        addStep(ToolGuard.progressNote(name, elapsed))
                    if (AgentState.stopped) {
                        future.cancel(true)
                        return "Kaam rok diya gaya hai."
                    }
                    if (elapsed > timeout &&
                        !AgentState.waitingConfirm) {
                        future.cancel(true)
                        addStep("⏱️ $name atak gaya tha — rok diya, " +
                            "dobara try kar sakte ho.")
                        return "⏱️ TOOL TIMEOUT: $name ${timeout / 1000}s " +
                            "me mukammal nahi hua, rok diya gaya hai " +
                            "(freeze nahi). Screen dobara parh kar " +
                            "chhota step try karo, ya wahi tool aik " +
                            "daar dobara bhejo."
                    }
                }
            }
        } catch (e: Exception) {
            return "Tool mein masla aya (${e.javaClass.simpleName}). " +
                "Dusra tareeqa try karo."
        } finally {
            exec.shutdownNow()
        }
    }

    private fun executeToolInner(tool: JSONObject): String {
        val name = tool.optString("tool")
        return try {
            when (name) {
                "browser_search" -> {
                    val q = tool.optString("query")
                    lastResultTainted = true
                    addStep("🔎 Search kar raha hoon: $q")
                    showBrowser()
                    loadAndRead(normalizeUrl(q))
                }
                "browser_open" -> {
                    val url = tool.optString("url")
                    addStep("🌐 Website khol raha hoon: $url")
                    showBrowser()
                    loadAndRead(normalizeUrl(url))
                }
                "browser_read" -> {
                    lastResultTainted = true
                    addStep("📖 Page parh raha hoon…")
                    showBrowser()
                    readPage()
                }
                "browser_click" -> {
                    val label = tool.optString("text")
                    addStep("👆 Click kar raha hoon: $label")
                    showBrowser()
                    browserClick(label)
                }
                "open_app" -> openApp(tool.optString("name"),
                    tool.optString("action"), tool.optString("query"))
                "share_latest_video" -> shareLatestVideo(tool.optString("target"))
                "share_media" -> shareMedia(tool.optString("kind"),
                    tool.optString("name"), tool.optString("target"),
                    tool.optString("caption"))
                "screen_read" -> {
                    val svc = MaharAccessibilityService.instance
                        ?: return accessibilityOff()
                    if (!ensureCurrentAppAllowed(svc)) {
                        return "User ne is app ko parhne ki ijazat nahi di. Ruk jao."
                    }
                    addStep("👀 Screen parh raha hoon…")
                    val pkg = svc.currentPackage()
                    val text = svc.screenText()
                    lastResultTainted = true
                    // FB LOGIN GATEKEEPER: logged-out ho to pending
                    // task save, AIK dafa kaho, loop band; login ke
                    // baad auto-resume.
                    if (pkg.contains("facebook") ||
                        pkg.contains("katana")) {
                        // LIVE-CHECK: faisla sirf abhi parhi screen se;
                        // UNKNOWN ho to expiry ka daawa bilkul nahi.
                        val verdict = FbStudio.loginVerdict(
                            text, System.currentTimeMillis())
                        if (verdict == LoginState.Verdict.UNKNOWN) {
                            addStep("🔐 Login halat pakki nahi — " +
                                "andaze se expire nahi kahoon ga, " +
                                "screen se aage barhta hoon.")
                        }
                        if (verdict == LoginState.Verdict.LOGGED_OUT) {
                            FbStudio.savePending(this, lastUserText)
                            addStep("🔐 Facebook login nahi hai — " +
                                "kaam save kar liya, login ke baad " +
                                "khud jaari karoon ga.")
                            return "⛔ LOGIN GATEKEEPER: Facebook " +
                                "logged-out hai. Pending task save " +
                                "kar liya hai. User ko AIK dafa kaho: " +
                                "Facebook me login kar do, phir main " +
                                "wahi kaam khud jaari kar doon ga. " +
                                "Ab loop BAND karo — baar baar try " +
                                "mat karo, password kabhi mat mango."
                        }
                        val pending = FbStudio.pendingTask(this)
                        if (pending != null &&
                            verdict == LoginState.Verdict.LOGGED_IN) {
                            FbStudio.clearPending(this)
                            addStep("🔓 Login ho gaya — save kiya " +
                                "kaam jaari kar raha hoon.")
                            return "🔓 AUTO-RESUME: Facebook login " +
                                "ho gaya hai. Save kiya pending task " +
                                "ab mukammal karo: \"$pending\"\n" +
                                "Current app: $pkg\nScreen text:\n" +
                                text + "\n" +
                                PhoneHarness.formatElements(
                                    svc.elements()) +
                                PhoneHarness.TAINTED_NOTE
                        }
                    }
                    "Current app: $pkg\nScreen text:\n" + text + "\n" +
                        PhoneHarness.formatElements(svc.elements()) +
                        PhoneHarness.TAINTED_NOTE
                }
                "tap_text" -> tapText(tool.optString("text"))
                "tap_number" -> tapNumber(tool.optInt("number", -1))
                "batch_tap" -> batchTap(tool)
                "screen_look" -> screenLook(tool.optString("question"))
                "fb_caption" -> fbCaption(tool)
                "type_text" -> typeText(tool.optString("text"))
                "scroll" -> {
                    val svc = MaharAccessibilityService.instance
                        ?: return accessibilityOff()
                    if (!ensureCurrentAppAllowed(svc))
                        return "User ne is app ko chalane ki ijazat nahi di."
                    val down = tool.optString("direction", "down") != "up"
                    addStep(if (down) "⬇ Scroll kar raha hoon…" else "⬆ Scroll kar raha hoon…")
                    if (svc.scroll(down)) {
                        pause(450)
                        "Scroll ho gaya. Nayi screen:\n" + svc.screenText().take(1800)
                    } else "Scroll nahi hua — shayad screen scroll nahi hoti."
                }
                "press" -> {
                    val svc = MaharAccessibilityService.instance
                        ?: return accessibilityOff()
                    if (tool.optString("key", "back") == "back" &&
                        !ensureCurrentAppAllowed(svc))
                        return "User ne is app ko chalane ki ijazat nahi di."
                    val key = tool.optString("key", "back")
                    addStep("🔘 $key dab raha hoon…")
                    if (svc.press(key)) {
                        pause(600)
                        "Ho gaya. Screen:\n" + svc.screenText().take(1800)
                    } else "Ye button nahi daba."
                }
                "remember" -> {
                    val fact = tool.optString("fact")
                    if (fact.isNotBlank()) {
                        Prefs.addMemory(this, fact)
                        addStep("🧠 Yaad kar liya: $fact")
                        "Yaad kar liya."
                    } else "Kuch yaad karne ko nahi mila."
                }
                else -> "Ye tool mojood nahi: $name"
            }
        } catch (e: Exception) {
            ClaudeReport.noteStuck("Tool $name chalate hue",
                "${e.javaClass.simpleName}: ${e.message}")
            "Tool mein masla aya (${e.javaClass.simpleName}: ${e.message}). " +
                "Dusra tareeqa try karo. Phir bhi atke to user ko kaho: " +
                "\"report bhejo\" likho, main Muse ko report tayyar kar doon ga."
        }
    }

    private var accGuideShown = false

    /**
     * Accessibility OFF ho to saaf Roman Urdu guide + aik dafa dialog
     * (buttons ke saath) — har app-control tool yahi jawab deta hai.
     */
    private fun accessibilityOff(): String {
        ClaudeReport.noteStuck("App Control (Accessibility) OFF tha",
            "screen parh/daba nahi saka")
        if (!accGuideShown) {
            accGuideShown = true
            runOnUiThread { Perms.showAccessibilityGuide(this) }
        }
        return "⛔ App Control (Accessibility) ON nahi hai, is liye screen " +
            "parh/daba nahi sakta — jhoot-moot ka \"ho gaya\" nahi kahoon ga. " +
            "User ko ye guide do (dialog bhi khol diya hai):\n" +
            "1) Settings > Accessibility > Downloaded apps > " +
            "\"Mahar AI — App Control\" tap karo, \"Restricted setting\" " +
            "popup aye to OK dabao.\n" +
            "2) Foran Mahar AI App info kholo > upar ⋮ > " +
            "\"Allow restricted settings\" > fingerprint/PIN.\n" +
            "3) Wapas Accessibility > Downloaded apps > Mahar AI — " +
            "App Control ON > Allow.\n" +
            "Phir wahi hukum dobara do, kaam wahi se jaari karoon ga."
    }

    /** Mahar AI folder ki photo/video aik hukum se share (v1.9). */
    private fun shareMedia(kind: String, name: String, target: String,
                           caption: String): String {
        GalleryFolder.ensureFolder(this)
        val media = GalleryFolder.pickMedia(this, kind, name)
            ?: return "Gallery ke \"Mahar AI\" folder me " +
                (if (kind.isBlank()) "koi photo/video" else kind) +
                " nahi mili. User ko batao: file is folder " +
                "(Movies/Mahar AI) me daalo aur folder ki ijazat do " +
                "(Files screen se), phir hukum do — main wahan se " +
                "utha kar share kar doon ga. Baqi gallery main nahi " +
                "dekh sakta (privacy)."
        val pkg = if (target.isBlank()) null
            else AppMastery.knownPackage(target)
        if (pkg != null && !Prefs.isAllowed(this, pkg))
            return "\"${appLabel(pkg)}\" Settings me block hai. " +
                "Block hatao, phir hukum do."
        val sharePlatform = PublishGuard.platformOf(pkg ?: "")
        val fileKey = PublishGuard.fileKey(media.name, media.size,
            media.dateAdded)
        if (pkg != null && FbStudio.isDuplicate(this, sharePlatform,
                caption, fileKey)) {
            return "⛔ DUPLICATE GUARD: yehi file" +
                (if (caption.isNotBlank()) "+caption" else "") +
                " pichle 48 ghante me $sharePlatform par bheji ja " +
                "chuki hai. Dobara nahi bheji. User ko batao; jaan " +
                "boojh kar hai to caption badal kar hukum de."
        }
        lastSharedFileKey = fileKey
        if (caption.isNotBlank()) lastTypedText = caption
        addStep("📤 Folder se share kar raha hoon: ${media.name}")
        val send = Intent(Intent.ACTION_SEND).apply {
            type = media.mime
            putExtra(Intent.EXTRA_STREAM, media.uri)
            if (caption.isNotBlank())
                putExtra(Intent.EXTRA_TEXT, caption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pkg != null) setPackage(pkg)
        }
        val intent = if (pkg != null) send else
            Intent.createChooser(send, "Kahan share karoon?")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            OverlayService.show(this)
            pause(350)
            startActivity(intent)
            pause(2200)
            val svc = MaharAccessibilityService.instance
            when {
                pkg == null ->
                    "\"${media.name}\" share sheet khol di — user app " +
                    "chune ga. Caption: ${caption.ifBlank { "(koi nahi)" }}"
                svc != null ->
                    "\"${media.name}\" ${target} me bhej di. Ab screen " +
                    "parh kar caption/SEO likho aur final verify karo " +
                    "(Sent/Published nazar aye tab hi ho gaya kaho). " +
                    "Screen:\n" + svc.screenText().take(1800) +
                    "\n" + PhoneHarness.formatElements(svc.elements())
                else ->
                    "\"${media.name}\" ${target} me bhej di, lekin " +
                    "aage ke steps ke liye Accessibility ON chahiye.\n" +
                    accessibilityOff()
            }
        } catch (e: Exception) {
            "\"$target\" me share nahi ho saka " +
                "(${e.javaClass.simpleName}). Share sheet se try karo: " +
                "target khaali chhod kar share_media dobara bhejo."
        }
    }

    /** Gallery "Mahar AI" folder ki sab se nayi video seedha target app me. */
    private fun shareLatestVideo(target: String): String {
        GalleryFolder.ensureFolder(this)
        val video = GalleryFolder.latestVideo(this)
            ?: return "Gallery ke \"Mahar AI\" folder me koi video nahi mili. " +
                "User ko batao: video is folder (Movies/Mahar AI) me daalo, " +
                "main wahan se utha kar upload kar doon ga."
        val pkg = AppMastery.knownPackage(target)
        if (pkg != null && !Prefs.isAllowed(this, pkg)) {
            return "\"${appLabel(pkg)}\" tum ne Settings me block ki hui " +
                "hai. Block hatao, phir hukum do."
        }
        val latestPlatform = PublishGuard.platformOf(pkg ?: "")
        val latestKey = PublishGuard.fileKey(video.name, video.size,
            video.dateAdded)
        if (pkg != null && FbStudio.isDuplicate(this, latestPlatform,
                lastTypedText, latestKey)) {
            return "⛔ DUPLICATE GUARD: yehi video pichle 48 ghante " +
                "me $latestPlatform par bheji ja chuki hai. Dobara " +
                "nahi bheji. User ko batao."
        }
        lastSharedFileKey = latestKey
        addStep("🎬 Folder se video utha raha hoon: ${video.name}")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/*"
            putExtra(Intent.EXTRA_STREAM, video.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pkg != null) setPackage(pkg)
        }
        return try {
            OverlayService.show(this)
            pause(350)
            startActivity(intent)
            pause(2200)
            val svc = MaharAccessibilityService.instance
            if (svc != null) {
                "Video \"${video.name}\" ${target.ifBlank { "app" }} me bhej di. " +
                    "Ab upload screen par title/SEO khud likh kar mukammal karo. " +
                    "Screen:\n" + svc.screenText().take(1800)
            } else {
                "Video bhej di, lekin App Control ON nahi hai is liye aage " +
                    "ke steps khud nahi kar sakta. User ko Accessibility on " +
                    "karne ko kaho."
            }
        } catch (e: Exception) {
            "\"$target\" app me video nahi bheji ja saki " +
                "(${e.javaClass.simpleName}). Dusra rasta: app khol kar " +
                "gallery se video chuno."
        }
    }

    private fun tapText(target: String): String {
        val svc = MaharAccessibilityService.instance
            ?: return accessibilityOff()
        if (target.isBlank()) return "Kya dabana hai, naam nahi mila."
        if (!ensureCurrentAppAllowed(svc)) {
            return "User ne is app ko chalane ki ijazat nahi di. Ruk jao aur user ko batao."
        }
        // FEATURE GATE: poll manga tha to poll composer hi hona chahiye
        FeatureGate.checkBeforePublish(this, lastUserText, target)?.let {
            addStep("⛔ Feature gate: ghalat composer lagta hai, ruk gaya.")
            return it
        }
        // RISK LABEL: money/security/delete/send/change = confirmation.
        // TAINTED RULE: bahar ki text ke baad send/pay hamesha confirm.
        val risk = ToolProtocol.riskOf(target)
        val taintedRisk = lastResultTainted &&
            (risk == PhoneHarness.Risk.SEND ||
             risk == PhoneHarness.Risk.MONEY)
        if (PhoneHarness.needsConfirm(risk) || taintedRisk) {
            val why = if (taintedRisk)
                "ye hukum screen/web text ke baad aya hai, is liye " +
                "tasdeeq lazmi hai"
            else "ye ${PhoneHarness.riskUrdu(risk)} hai"
            val ok = AgentState.confirm(
                "\"$target\" dabaoon? ($why)")
            if (!ok) return "User ne ijazat nahi di. \"$target\" nahi dabaya. User ko batao ke ruk gaya hoon."
        }
        // ZERO-DUPLICATE GUARD (ALL platforms): wahi caption+file
        // 48h me dobara publish nahi — FB/IG/YT/TikTok/WhatsApp sab.
        val pkgNow = svc.currentPackage()
        val platform = PublishGuard.platformOf(pkgNow)
        val isPublish = PublishGuard.isPublishTap(pkgNow, target)
        if (isPublish &&
            (lastTypedText.isNotBlank() ||
                lastSharedFileKey.isNotBlank()) &&
            FbStudio.isDuplicate(this, platform, lastTypedText,
                lastSharedFileKey)) {
            addStep("♻️ Duplicate guard: yehi caption/file 48 ghante " +
                "me $platform par pehle publish ho chuka hai — rok diya.")
            return "⛔ DUPLICATE GUARD: yehi caption/file pichle 48 " +
                "ghante me $platform par publish ho chuka hai. " +
                "Dobara publish NAHI kiya. User ko batao; agar " +
                "jaan boojh kar dobara hai to caption badal kar " +
                "phir hukum de."
        }
        addStep("👆 \"$target\" daba raha hoon…")
        OverlayService.show(this)
        val before = Harness.perceive(this)
        val tapResult = svc.tapTextVerified(target)
        val ok = tapResult == "ok"
        if (tapResult == "ambiguous") {
            addStep("⛔ Screen par \"$target\" jaisi kai jagah hain — " +
                "ghalat tap se bachne ke liye ruk gaya.")
            return "⛔ AMBIGUOUS TAP: screen par \"$target\" se milti " +
                "kai jagah hain, ghalat dabne ke dar se tap NAHI kiya. " +
                "screen_read ki numbered list se tap_number use karo:\n" +
                PhoneHarness.formatElements(svc.elements())
        }
        if (tapResult == "moved") {
            addStep("⛔ Element tap se pehle hil gaya — tap abort.")
            return "⛔ CHECK-THEN-ACT: \"$target\" tap se pehle hil/" +
                "gayab ho gaya (scroll/loading). Tap abort kar diya. " +
                "Nayi screen parh kar sahi jagah chuno:\n" +
                svc.screenText().take(1200) + "\n" +
                PhoneHarness.formatElements(svc.elements())
        }
        pause(750)
        val after = Harness.perceive(this)
        val verifyNote = Harness.verifyChange(before, after)
            ?.let { "\n" + it } ?: ""
        if (ok && isPublish &&
            (lastTypedText.isNotBlank() ||
                lastSharedFileKey.isNotBlank()))
            FbStudio.recordPublished(this, platform, lastTypedText,
                lastSharedFileKey)
        lastResultTainted = true
        return if (ok) {
            "Daba diya. Nayi screen:\n" + svc.screenText().take(1500) +
                "\n" + PhoneHarness.formatElements(svc.elements()) +
                verifyNote + PhoneHarness.TAINTED_NOTE
        } else {
            "\"$target\" screen par nahi mila. Screen par ye hai:\n" +
                svc.screenText().take(1500) + "\n" +
                PhoneHarness.formatElements(svc.elements())
        }
    }

    /** Numbered element dabao — check-then-act ke saath. */
    private fun tapNumber(number: Int): String {
        val svc = MaharAccessibilityService.instance
            ?: return accessibilityOff()
        if (number < 1) return "Element number nahi mila. Pehle screen_read karo."
        if (!ensureCurrentAppAllowed(svc))
            return "User ne is app ko chalane ki ijazat nahi di."
        val label = svc.lastElements.firstOrNull { it.number == number }
            ?.label ?: "[$number]"
        // Risk label number wale tap par bhi
        val risk = ToolProtocol.riskOf(label)
        if (PhoneHarness.needsConfirm(risk)) {
            val ok = AgentState.confirm(
                "\"$label\" dabaoon? (ye ${PhoneHarness.riskUrdu(risk)} hai)")
            if (!ok) return "User ne ijazat nahi di. \"$label\" nahi dabaya."
        }
        addStep("👆 [$number] \"$label\" daba raha hoon…")
        OverlayService.show(this)
        val abort = svc.tapNumber(number)
        if (abort != null) {
            addStep("⛔ Check-then-act: element hila hua tha, tap abort.")
            return abort
        }
        pause(750)
        lastResultTainted = true
        return "Daba diya. Nayi screen:\n" + svc.screenText().take(1500) +
            "\n" + PhoneHarness.formatElements(svc.elements()) +
            PhoneHarness.TAINTED_NOTE
    }

    /** Batch actions by label — har aik check-then-act, fail par ruk. */
    private fun batchTap(tool: JSONObject): String {
        val arr = tool.optJSONArray("labels")
            ?: return "Batch labels nahi mile."
        val out = StringBuilder()
        for (i in 0 until minOf(arr.length(), 8)) {
            val label = arr.optString(i)
            if (label.isBlank()) continue
            val result = tapText(label)
            out.append("• \"$label\": ")
                .append(result.lineSequence().firstOrNull() ?: "")
                .append("\n")
            if (stepFailed(result) || result.contains("⛔")) {
                out.append("(Batch yahan ruka — screen dobara " +
                    "parh kar naya plan banao.)")
                break
            }
            pause(500)
        }
        return out.toString().trim()
    }

    /** Set-of-Mark screenshot vision ko: number wali tasveer par sawal. */
    private fun screenLook(question: String): String {
        val svc = MaharAccessibilityService.instance
            ?: return accessibilityOff()
        if (!ensureCurrentAppAllowed(svc))
            return "User ne is app ko parhne ki ijazat nahi di."
        addStep("📸 Number wali screenshot le raha hoon…")
        val elements = svc.elements()
        val shot = svc.screenshotSoM(this, elements)
            ?: return "Screenshot nahi ban saka (purana Android ya " +
                "secure screen). Numbered list istemal karo:\n" +
                PhoneHarness.formatElements(elements)
        val q = question.ifBlank {
            "Is screen par konsa number dabana chahiye aur kyun?" } +
            " Tasveer par har element ke gird outline aur number tag " +
            "hai. Jawab me element ka NUMBER aur label batao."
        val b64 = android.util.Base64.encodeToString(
            shot.readBytes(), android.util.Base64.NO_WRAP)
        val answer = Attachments.visionAnswer(this, q, listOf(b64))
        return if (answer != null)
            "Vision jawab: $answer\n" +
                PhoneHarness.formatElements(elements)
        else "Vision provider nahi mila (Gemini key lagao). " +
            "Numbered list se chuno:\n" +
            PhoneHarness.formatElements(elements)
    }

    /** FB SEO caption banao + audit (hook/bullets/CTA/hashtags). */
    private fun fbCaption(tool: JSONObject): String {
        val topic = tool.optString("topic")
        if (topic.isBlank()) return "Caption ka topic nahi mila."
        val pointsArr = tool.optJSONArray("points")
        val points = mutableListOf<String>()
        if (pointsArr != null) for (i in 0 until pointsArr.length())
            points.add(pointsArr.optString(i))
        val tagsArr = tool.optJSONArray("hashtags")
        val tags = mutableListOf<String>()
        if (tagsArr != null) for (i in 0 until tagsArr.length())
            tags.add(tagsArr.optString(i))
        val seo = FbStudio.seoCaption(topic, points,
            tool.optString("cta"), tags)
        addStep("🔎 FB SEO caption tayyar + audit ho gaya.")
        return "CAPTION:\n" + seo.caption + "\n\nALT-TEXT: " +
            seo.altText + "\n\nAUDIT:\n" +
            seo.audit.joinToString("\n") { "• $it" } +
            "\n\nAb ye caption type_text se composer me likho. " +
            "Link ho to pehle comment me lagao, caption me nahi."
    }

    private fun typeText(text: String): String {
        val svc = MaharAccessibilityService.instance
            ?: return accessibilityOff()
        if (!ensureCurrentAppAllowed(svc)) {
            return "User ne is app me likhne ki ijazat nahi di."
        }
        // SECURITY: password/OTP field me kabhi type nahi — hand over
        if (svc.focusedIsPassword()) {
            addStep("🔐 Password field hai — main nahi likhoon ga, " +
                "tum khud likho.")
            return "⛔ SECURITY: screen par password/OTP field hai. " +
                "Main password kabhi type nahi karta. User ko kaho " +
                "khud likhe, phir hukum de — kaam wahi se jaari hoga."
        }
        lastTypedText = text
        addStep("⌨️ Likh raha hoon: ${text.take(60)}")
        OverlayService.show(this)
        val ok = svc.typeText(text)
        pause(400)
        return if (ok) "Likh diya. Screen:\n" + svc.screenText().take(1800)
        else "Likhne ki jagah nahi mili. Pehle us field par tap_text karo."
    }

    /** Blocklist check: sirf user ki roki hui apps band, baaki sab khuli. */
    private fun ensureCurrentAppAllowed(svc: MaharAccessibilityService): Boolean {
        val pkg = svc.currentPackage()
        if (pkg.isBlank() || pkg == packageName) return true
        return Prefs.isAllowed(this, pkg)
    }

    private fun appLabel(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (e: Exception) { pkg }
    }

    private var cachedApps: List<Pair<String, String>>? = null

    private fun openApp(name: String, action: String = "",
                        query: String = ""): String {
        if (name.isBlank()) return "App ka naam nahi mila."
        val pm = packageManager
        val apps = cachedApps ?: run {
            val mainIntent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
            val list = pm.queryIntentActivities(mainIntent, 0)
                .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
                .filter { it.second != packageName }
            cachedApps = list
            list
        }
        // Fuzzy pehchan: "yutub", "watsap", "fesbuk" sab chalte hain
        val found = AppMastery.bestMatch(name, apps)
            ?: AppMastery.knownPackage(name)?.let { pkg ->
                apps.firstOrNull { it.second == pkg }
            }
            ?: run {
                // App mili hi nahi: wajah saaf + Play Store ka rasta
                val knownPkg = AppMastery.knownPackage(name)
                if (knownPkg != null) {
                    try {
                        val store = Intent(Intent.ACTION_VIEW,
                            Uri.parse("market://details?id=$knownPkg"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(store)
                        return "\"$name\" app is phone me install nahi hai — " +
                            "Play Store khol diya hai, wahan se install kar lo, " +
                            "phir hukum do."
                    } catch (e: Exception) { }
                }
                return "\"$name\" naam ki app phone mein nahi mili. " +
                    "Phone me ye apps hain: " +
                    apps.take(25).joinToString(", ") { it.first } +
                    ". User se sahi naam poochho ya in me se chuno."
            }
        val (label, pkg) = found
        if (!Prefs.isAllowed(this, pkg)) {
            return "\"$label\" tum ne Settings me block ki hui hai, is liye " +
                "nahi khol sakta. Settings > Apps me ja kar block hatao, " +
                "phir hukum do."
        }
        addStep("📱 $label khol raha hoon…")
        OverlayService.show(this)
        pause(350)
        // Deep link: seedha wahi screen (search/upload/chat/settings)
        val deep = deepLinkIntent(label, pkg, action, query)
        var opened = false
        if (deep != null) {
            try {
                startActivity(deep)
                opened = true
            } catch (e: Exception) { opened = false }
        }
        if (!opened) {
            val launch = pm.getLaunchIntentForPackage(pkg)
                ?: return "\"$label\" install hai lekin khulne wala rasta " +
                    "nahi mila (shayad app band/disabled hai). Settings > " +
                    "Apps > $label me ja kar Enable karo, phir hukum do."
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(launch)
            } catch (e: Exception) {
                return "\"$label\" khul nahi sakti (${e.javaClass.simpleName})."
            }
        }
        pause(1800)
        val svc = MaharAccessibilityService.instance
        return if (svc != null) {
            "$label khul gayi. Screen:\n" + svc.screenText().take(1800)
        } else {
            "$label khul gayi, lekin App Control ON nahi hai is liye screen " +
                "parh nahi sakta. User ko Settings > Accessibility > " +
                "Downloaded apps > Mahar AI — App Control ON karne ko kaho, " +
                "phir hukum dobara de."
        }
    }

    /** Mashhoor apps ke deep links — seedha matlooba screen. */
    private fun deepLinkIntent(label: String, pkg: String, action: String,
                               query: String): Intent? {
        val canon = AppMastery.canonical(label)
        val act = action.lowercase()
        fun view(url: String, targetPkg: String? = pkg): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                if (targetPkg != null) setPackage(targetPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        return try {
            when {
                canon == "youtube" && act == "search" && query.isNotBlank() ->
                    view("https://www.youtube.com/results?search_query=" +
                        URLEncoder.encode(query, "UTF-8"))
                canon == "youtube" && act == "upload" ->
                    view("https://www.youtube.com/upload")
                canon == "whatsapp" && act == "chat" ->
                    view("https://wa.me/", pkg)
                canon == "play store" && query.isNotBlank() ->
                    view("market://search?q=" + URLEncoder.encode(query, "UTF-8"))
                canon == "maps" && query.isNotBlank() ->
                    view("geo:0,0?q=" + URLEncoder.encode(query, "UTF-8"))
                canon == "settings" -> Intent(
                    android.provider.Settings.ACTION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                canon == "camera" -> Intent(
                    android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                canon == "gallery" -> Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(
                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        "image/*")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                canon == "phone" -> Intent(Intent.ACTION_DIAL)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                canon == "gmail" && act == "compose" -> Intent(
                    Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                    .setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                else -> null
            }
        } catch (e: Exception) { null }
    }

    // ================= Confirmation =================
    private fun confirmBlocking(question: String): Boolean {
        AgentState.waitingConfirm = true
        try { return confirmBlockingInner(question) }
        finally { AgentState.waitingConfirm = false }
    }

    private fun confirmBlockingInner(question: String): Boolean {
        val overlay = OverlayService.instance
        if (overlay != null && OverlayService.isShowing()) {
            return overlay.askConfirm(question)
        }
        val latch = CountDownLatch(1)
        var answer = false
        runOnUiThread {
          try {
            AlertDialog.Builder(this)
                .setTitle("Mahar AI pooch raha hai")
                .setMessage(question)
                .setPositiveButton("✅ Approve") { _, _ -> answer = true; latch.countDown() }
                .setNeutralButton("✏️ Edit") { _, _ ->
                    answer = false; latch.countDown()
                    addBubble("ai", "Theek hai, roka hua hai — badal kar " +
                        "dobara hukum do, waisay hi karoon ga.", animate = true)
                }
                .setNegativeButton("❌ Cancel") { _, _ -> answer = false; latch.countDown() }
                .setOnCancelListener { answer = false; latch.countDown() }
                .show()
          } catch (e: Exception) { latch.countDown() }
        }
        latch.await(90, TimeUnit.SECONDS)
        return answer
    }

    // ================= Browser helpers =================
    private fun showBrowser() { showBrowserPanel(true) }

    private fun loadAndRead(url: String): String {
        if (!::web.isInitialized)
            return "Browser engine (WebView) is phone par available nahi hai."
        val latch = CountDownLatch(1)
        pageLatch = latch
        runOnUiThread { web.loadUrl(url) }
        latch.await(25, TimeUnit.SECONDS)
        Thread.sleep(400)
        return readPage()
    }

    /** Page par label wala link/button click karo + ring dikhao. */
    private fun browserClick(label: String): String {
        if (!::web.isInitialized)
            return "Browser engine (WebView) is phone par available nahi hai."
        val latch = CountDownLatch(1)
        var result = ""
        val safe = label.replace("\\", "").replace("'", "")
        val script = """
            (function(){
              var want='${safe}'.toLowerCase();
              var els=document.querySelectorAll('a,button,[role=button],input[type=submit]');
              var best=null;
              for(var i=0;i<els.length;i++){
                var t=((els[i].innerText||els[i].value||'')+'').trim().toLowerCase();
                if(t===want){best=els[i];break;}
                if(!best && t.indexOf(want)>=0) best=els[i];
              }
              if(!best) return JSON.stringify({ok:false});
              best.scrollIntoView({block:'center'});
              var r=best.getBoundingClientRect();
              var x=r.left+r.width/2, y=r.top+r.height/2;
              setTimeout(function(){best.click();},350);
              return JSON.stringify({ok:true,x:x,y:y,
                text:(best.innerText||best.value||'').trim().substring(0,60)});
            })()
        """.trimIndent()
        runOnUiThread {
            web.evaluateJavascript(script) { value ->
                try {
                    val decoded = JSONArray("[$value]").getString(0)
                    val obj = JSONObject(decoded)
                    if (obj.optBoolean("ok")) {
                        showClickRing(obj.optDouble("x").toFloat(),
                            obj.optDouble("y").toFloat())
                        result = "Click ho gaya: " + obj.optString("text")
                    } else {
                        result = "'$label' wala button/link page par nahi " +
                            "mila. Page parh kar sahi label chuno."
                    }
                } catch (e: Exception) {
                    result = "Click me masla aya."
                }
                latch.countDown()
            }
        }
        latch.await(10, TimeUnit.SECONDS)
        Thread.sleep(900)
        return result + "\n\n" + readPage().take(
            if (Prefs.dataBachao(this)) 1400 else 3500)
    }

    private fun readPage(): String {
        if (!::web.isInitialized)
            return "Browser engine (WebView) is phone par available nahi hai."
        val latch = CountDownLatch(1)
        var result = ""
        val script = """
            (function(){
              var links=[]; var as=document.querySelectorAll('a');
              for(var i=0;i<as.length && links.length<25;i++){
                var t=(as[i].innerText||'').trim().substring(0,80);
                var h=as[i].href||'';
                if(t && h.indexOf('http')===0) links.push(t+' -> '+h);
              }
              var meta=document.querySelector('meta[property="article:published_time"],meta[name="date"],meta[name="publish-date"],time[datetime]');
              var pub=meta?(meta.getAttribute('content')||meta.getAttribute('datetime')||meta.innerText||''):'';
              return JSON.stringify({title:document.title,url:location.href,
                published:pub,
                text:(document.body?document.body.innerText:'').substring(0,7000),
                links:links});
            })()
        """.trimIndent()
        runOnUiThread {
            web.evaluateJavascript(script) { value ->
                try {
                    if (value != null && value != "null") {
                        val decoded = JSONArray("[$value]").getString(0)
                        val obj = JSONObject(decoded)
                        val sb = StringBuilder()
                        sb.append(Research.sourceNote(
                            obj.optString("url"), obj.optString("title"),
                            obj.optString("published"))).append("\n")
                        sb.append("Title: ").append(obj.optString("title")).append("\n")
                        sb.append("URL: ").append(obj.optString("url")).append("\n\n")
                        sb.append(obj.optString("text"))
                        val links = obj.optJSONArray("links")
                        if (links != null && links.length() > 0) {
                            sb.append("\n\nLinks:\n")
                            for (i in 0 until links.length()) {
                                sb.append("- ").append(links.getString(i)).append("\n")
                            }
                        }
                        result = sb.toString()
                    }
                } catch (e: Exception) {
                    result = "Page parhne mein masla aya."
                }
                latch.countDown()
            }
        }
        latch.await(15, TimeUnit.SECONDS)
        return result.ifBlank { "Page se kuch parha nahi gaya. Shayad page load nahi hua." }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            drawerOverlay != null -> closeDrawer()
            // Browser me Back: pehle page peeche, history khatam ho to
            // browser band kar ke chat par wapas
            browserPanel.visibility == View.VISIBLE &&
                ::web.isInitialized && web.canGoBack() -> web.goBack()
            browserPanel.visibility == View.VISIBLE ->
                showBrowserPanel(false)
            else -> super.onBackPressed()
        }
    }
}
