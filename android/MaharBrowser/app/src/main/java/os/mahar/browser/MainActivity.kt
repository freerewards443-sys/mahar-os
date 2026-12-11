package os.mahar.browser

import android.Manifest
import android.app.DownloadManager
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.ImageView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.URLUtil
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ArrayAdapter
import android.widget.Button
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.PopupMenu
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/**
 * Mahar Browser for Android 4.0.
 * Desktop v1.5 ke saare features: Mahar start page, Google default search
 * (engine choice ke saath), Mahar AI, Translate, My Links, private tabs,
 * theme choice, local profile, Mahar Jump game — plus tabs, bookmarks,
 * history, ad-block, dark mode, downloads, find-in-page, desktop-site
 * toggle aur IP Changer (BYO proxy).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var container: FrameLayout
    private lateinit var addressBar: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var btnTabs: ImageButton
    private lateinit var btnBookmark: ImageButton
    private lateinit var prefs: SharedPreferences
    private lateinit var db: BookmarksDb

    /** One profile's open tabs — kept alive in memory while other profiles are in front. */
    private class ProfileSession {
        val tabs = mutableListOf<WebView>()
        val tabPrivate = mutableListOf<Boolean>()
        var current = -1
    }
    private val sessions = mutableMapOf<String, ProfileSession>()
    private lateinit var session: ProfileSession
    private val viewProfile = mutableMapOf<WebView, String>()

    private val tabs: MutableList<WebView> get() = session.tabs
    private val tabPrivate: MutableList<Boolean> get() = session.tabPrivate
    private var current: Int
        get() = session.current
        set(value) { session.current = value }

    private var darkMode = false
    private var desktopSite = false
    private var mobileUa: String? = null
    private var searchEngine = "Google"
    private var themeMode = "system"   // light | dark | system
    private var profileName = ""
    private lateinit var currentProfile: BrowserProfile
    private lateinit var profileLabel: TextView

    // v9: background play + tabs restore + per-tab mute + tab previews
    private var backgroundPlay = true
    private var switchingProfile = false
    private val errorOriginalUrls = mutableMapOf<WebView, String>()
    private val mutedViews = mutableSetOf<WebView>()
    private val tabThumbs = mutableMapOf<WebView, Bitmap>()
    private val pendingUrls = mutableMapOf<WebView, String>()      // restored, not loaded yet
    private val restoredTitles = mutableMapOf<WebView, String>()

    // Profiles page se wapsi: profile switch + (optional) usi site ko kholo
    private val profilesLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val id = result.data?.getStringExtra("profile_id") ?: return@registerForActivityResult
            val openUrl = result.data?.getStringExtra("open_url")
            val target = ProfileManager.allProfiles(this).firstOrNull { it.id == id } ?: return@registerForActivityResult
            if (target.id != currentProfile.id) switchProfile(target, openUrl) else if (!openUrl.isNullOrBlank()) currentView()?.loadUrl(openUrl)
        }

    // Website file-upload (<input type=file>): pending callback + camera temp photo
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraPhotoUri: Uri? = null
    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = filePathCallback ?: return@registerForActivityResult
            filePathCallback = null
            var results: Array<Uri>? = null
            if (result.resultCode == RESULT_OK) {
                val data = result.data
                results = when {
                    // Camera: photo went straight to our temp file, intent has no data
                    data?.data == null && data?.clipData == null && cameraPhotoUri != null ->
                        arrayOf(cameraPhotoUri!!)
                    else -> WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
                }
            }
            cameraPhotoUri = null
            callback.onReceiveValue(results)
        }

    /**
     * Opens the system picker for a website upload request. Offers the
     * gallery/files picker plus a Camera option for image uploads.
     */
    fun openFileChooser(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams) {
        // A stuck previous request must be released or the page hangs.
        filePathCallback?.onReceiveValue(null)
        filePathCallback = callback
        cameraPhotoUri = null
        try {
            val picker = params.createIntent()
            val accepts = params.acceptTypes?.filter { it.isNotBlank() } ?: emptyList()
            val wantsImage = accepts.isEmpty() || accepts.any {
                it.startsWith("image") || it == "*/*" || it.contains(".jpg") || it.contains(".png")
            }
            if (wantsImage && params.isCaptureEnabled) {
                // Site asked for a direct camera capture — go straight to camera.
                val shot = makeCameraIntent()
                if (shot != null) {
                    fileChooserLauncher.launch(shot)
                    return
                }
            }
            if (wantsImage) {
                makeCameraIntent()?.let { picker.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(it)) }
            }
            fileChooserLauncher.launch(Intent.createChooser(picker, "Select file"))
        } catch (e: Exception) {
            filePathCallback = null
            callback.onReceiveValue(null)
            Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun makeCameraIntent(): Intent? {
        return try {
            val dir = File(cacheDir, "camera").apply { mkdirs() }
            val photo = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            cameraPhotoUri = FileProvider.getUriForFile(this, "os.mahar.browser.fileprovider", photo)
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, cameraPhotoUri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        } catch (e: Exception) {
            cameraPhotoUri = null
            null
        }
    }


    companion object {
        const val HOME = "https://mahar.local/home.html"
        const val GAME = "https://mahar.local/game.html"
        const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        val SEARCH_ENGINES = linkedMapOf(
            "Google" to "https://www.google.com/search?q={}",
            "DuckDuckGo" to "https://duckduckgo.com/?q={}",
            "Bing" to "https://www.bing.com/search?q={}"
        )
        const val MAHAR_AI_URL = "https://text.pollinations.ai/"
        val MY_LINKS = listOf(
            "Mahar OS (Latest ISO)" to
                "https://github.com/freerewards443-sys/mahar-os/releases",
            "Mahar Browser (Releases)" to
                "https://github.com/freerewards443-sys/mahar-os/releases",
            "Deals Pakistan" to "https://dealspakistan.blogspot.com",
            "Slow Edits (YouTube)" to "https://www.youtube.com/@SlowEdits_34"
        )
    }

    private fun searchTemplate(): String =
        SEARCH_ENGINES[searchEngine] ?: SEARCH_ENGINES.getValue("Google")

    private fun effectiveDark(): Boolean = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> (resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    /** Internal Mahar pages, served locally by MaharWebViewClient. */
    fun buildInternalPage(asset: String): ByteArray {
        val raw = assets.open(asset).bufferedReader().readText()
        val engine = searchTemplate()
        return raw
            .replace("{{THEME_CLASS}}", if (effectiveDark()) "dark" else "")
            .replace("{{ENGINE_URL}}", engine)
            .replace("{{ENGINE_NAME}}", searchEngine)
            .replace("{{PROFILE_NAME}}", profileName.ifEmpty { "Mahar User" })
            .toByteArray(Charsets.UTF_8)
    }

    // ---------------------------------------------------------- lifecycle
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getPreferences(Context.MODE_PRIVATE)
        // Multi-profile: pehla profile v4 wale display-name se (agar set tha)
        val savedDisplayName = prefs.getString("profile_name", "") ?: ""
        val existing = ProfileManager.allProfiles(this)
        if (existing.size == 1 && existing[0].name == "Main" && savedDisplayName.isNotBlank()) {
            ProfileManager.renameProfile(this, existing[0].id, savedDisplayName)
        }
        currentProfile = ProfileManager.current(this)
        db = BookmarksDb(this, currentProfile.id)
        session = sessions.getOrPut(currentProfile.id) { ProfileSession() }

        darkMode = prefs.getBoolean("dark_mode", false)
        AdBlocker.enabled = prefs.getBoolean("block_ads", true)
        desktopSite = prefs.getBoolean("desktop_site", false)
        searchEngine = prefs.getString("search_engine", "Google") ?: "Google"
        if (!SEARCH_ENGINES.containsKey(searchEngine)) searchEngine = "Google"
        themeMode = prefs.getString("theme_mode", null)
            ?: if (darkMode) "dark" else "system"
        profileName = prefs.getString("profile_name", "") ?: ""
        if (profileName.isBlank()) profileName = currentProfile.name

        container = findViewById(R.id.web_container)
        addressBar = findViewById(R.id.address_bar)
        progressBar = findViewById(R.id.progress_bar)
        btnTabs = findViewById(R.id.btn_tabs)
        btnBookmark = findViewById(R.id.btn_bookmark)
        profileLabel = findViewById(R.id.profile_label)
        updateProfileBar()
        findViewById<View>(R.id.profile_bar).setOnClickListener {
                    val i = Intent(this, ProfilesActivity::class.java)
                    i.putExtra("current_url", currentView()?.url ?: "")
                    profilesLauncher.launch(i)
                }

        findViewById<ImageButton>(R.id.btn_back).setOnClickListener { currentView()?.goBack() }
        findViewById<ImageButton>(R.id.btn_forward).setOnClickListener { currentView()?.goForward() }
        findViewById<ImageButton>(R.id.btn_reload).setOnClickListener { currentView()?.reload() }
        btnBookmark.setOnClickListener { toggleBookmark() }
        btnTabs.setOnClickListener { showTabSwitcher() }
        findViewById<ImageButton>(R.id.btn_menu).setOnClickListener { showMenu(it) }

        addressBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                loadFromAddressBar()
                true
            } else false
        }
        addressBar.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) addressBar.selectAll()
        }

        backgroundPlay = prefs.getBoolean(BackgroundPlayService.KEY_BG_PLAY, true)

        applyAppNightMode()
        ProxyManager.loadState(this)
        updateReceiver = UpdateManager.downloadReceiver()
        registerReceiver(updateReceiver, UpdateManager.receiverFilter())
        restoreSession()
        updateTabsButton()
        UpdateManager.autoCheck(this)
        if (backgroundPlay) {
            requestNotificationPermission()
            BackgroundPlayService.start(this)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7001)
        }
    }

    override fun onPause() {
        super.onPause()
        currentView()?.let { captureThumb(it) }
        saveSession()
        // NOTE: WebViews are deliberately NOT paused here — with background
        // play on, videos keep running while the app is minimized.
    }

    override fun onResume() {
        super.onResume()
        // Background play may have been stopped from its notification.
        if (::prefs.isInitialized) {
            val prefOn = prefs.getBoolean(BackgroundPlayService.KEY_BG_PLAY, true)
            if (backgroundPlay && !prefOn) {
                backgroundPlay = false
                val front = currentView()
                sessions.values.forEach { sess ->
                    sess.tabs.forEach { wv ->
                        if (wv != front) try { wv.onPause() } catch (_: Exception) { }
                    }
                }
            } else {
                backgroundPlay = prefOn
            }
        }
        // A profile deleted on the Profiles page must not leave ghost tabs
        // playing in the background with no way to reach them.
        if (::session.isInitialized) {
            val known = ProfileManager.allProfiles(this).map { it.id }.toSet()
            val dead = sessions.keys.filter { it !in known && it != currentProfile.id }
            if (dead.isNotEmpty()) {
                dead.forEach { id ->
                    sessions.remove(id)?.tabs?.forEach { wv ->
                        container.removeView(wv)
                        viewProfile.remove(wv)
                        mutedViews.remove(wv)
                        tabThumbs.remove(wv)
                        pendingUrls.remove(wv)
                        restoredTitles.remove(wv)
                        errorOriginalUrls.remove(wv)
                        try { wv.destroy() } catch (_: Exception) { }
                    }
                }
                saveSession()
            }
        }
        // Profile renamed in the Profiles page? Refresh the bar + greeting.
        val fresh = ProfileManager.current(this)
        if (fresh.id == currentProfile.id && fresh.name != currentProfile.name) {
            currentProfile = fresh
            profileName = fresh.name
            updateProfileBar()
        }
        val flagPrefs = getSharedPreferences("mahar_browser_main", Context.MODE_PRIVATE)
        if (flagPrefs.getBoolean("cookies_changed", false)) {
            flagPrefs.edit().putBoolean("cookies_changed", false).apply()
            currentView()?.reload()
        }
    }

    override fun onBackPressed() {
        val v = currentView()
        if (v != null && v.canGoBack()) v.goBack() else super.onBackPressed()
    }

    private var updateReceiver: android.content.BroadcastReceiver? = null

    override fun onDestroy() {
        saveSession()
        try { updateReceiver?.let { unregisterReceiver(it) } } catch (_: Exception) { }
        sessions.values.forEach { sess -> sess.tabs.forEach { it.destroy() } }
        sessions.clear()
        viewProfile.clear()
        super.onDestroy()
    }

    // ---------------------------------------------------------- tabs
    private fun makeWebView(): WebView {
        val wv = WebView(this)
        // Opaque front tab fully covers the small background tabs behind it.
        wv.setBackgroundColor(android.graphics.Color.WHITE)
        val s: WebSettings = wv.settings
        wv.webViewClient = MaharWebViewClient(this)
        wv.webChromeClient = MaharWebChromeClient(this)
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.databaseEnabled = true
        mobileUa = s.userAgentString
        if (desktopSite) s.userAgentString = DESKTOP_UA
        applyWebDarkMode(wv)
        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            startDownload(url, userAgent, contentDisposition, mimeType)
        }
        wv.addJavascriptInterface(BlobBridge(), "MaharBlob")
        return wv
    }

    fun newTab(url: String) = newTab(url, false)

    fun newTab(url: String, private: Boolean) {
        val wv = makeWebView()
        viewProfile[wv] = currentProfile.id
        tabs.add(wv)
        tabPrivate.add(private)
        switchTo(tabs.size - 1)
        wv.loadUrl(url)
        updateTabsButton()
        saveSession()
        if (private) Toast.makeText(
            this, "🔒 Private tab — history will not be saved",
            Toast.LENGTH_SHORT).show()
    }

    fun isPrivate(view: WebView): Boolean {
        for ((_, sess) in sessions) {
            val i = sess.tabs.indexOf(view)
            if (i >= 0) return i in sess.tabPrivate.indices && sess.tabPrivate[i]
        }
        return false
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val wv = tabs.removeAt(index)
        viewProfile.remove(wv)
        mutedViews.remove(wv)
        tabThumbs.remove(wv)
        pendingUrls.remove(wv)
        restoredTitles.remove(wv)
        errorOriginalUrls.remove(wv)
        if (index in tabPrivate.indices) tabPrivate.removeAt(index)
        container.removeView(wv)
        wv.destroy()
        if (tabs.isEmpty()) {
            newTab(HOME)
        } else {
            // Closing a tab before the front one shifts indexes; stay on
            // the same tab instead of jumping to the next one.
            if (index < current) current--
            if (current >= tabs.size) current = tabs.size - 1
            showCurrent()
        }
        updateTabsButton()
        saveSession()
    }

    private fun switchTo(index: Int) {
        if (index !in tabs.indices) return
        currentView()?.let { captureThumb(it) }
        current = index
        showCurrent()
        saveSession()
    }

    private fun showCurrent() {
        val front = currentView() ?: return
        // Keep EVERY tab attached at FULL size (all profiles), stacked
        // behind the front tab. Detached or shrunken WebViews get their
        // media paused by Chromium/YouTube; a full-size attached page
        // behind another view still counts as visible and keeps playing.
        for ((_, sess) in sessions) {
            for (wv in sess.tabs) {
                if (wv.parent == null) {
                    container.addView(wv, FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT))
                } else if (wv.layoutParams.width != FrameLayout.LayoutParams.MATCH_PARENT) {
                    wv.layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT)
                }
                setWatchdog(wv, background = wv != front)
            }
        }
        front.bringToFront()
        // Restored tab: load its page the first time it is shown.
        val pending = pendingUrls.remove(front)
        if (pending != null) {
            front.loadUrl(pending)
            if (!addressBar.hasFocus()) addressBar.setText(pending)
        }
        refreshChrome(front)
        if (pending != null && !addressBar.hasFocus()) addressBar.setText(pending)
    }

    private fun currentView(): WebView? =
        if (current in tabs.indices) tabs[current] else null

    private fun updateTabsButton() {
        if (::profileLabel.isInitialized) updateProfileBar()
        btnTabs.setImageDrawable(null)
        // draw the count as text on the button via content description + text overlay:
        // simplest reliable approach: use a TextView-like badge by setting text on the button
        // (ImageButton has no text, so overlay via tooltip + a redraw trick)
        btnTabs.contentDescription = getString(R.string.tab_count, tabs.size)
        // draw count manually
        btnTabs.post {
            val b = android.graphics.Bitmap.createBitmap(
                btnTabs.width.coerceAtLeast(1), btnTabs.height.coerceAtLeast(1),
                android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            val p = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                textSize = 34f
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
            // tab outline
            val rp = android.graphics.Paint().apply {
                color = android.graphics.Color.BLACK
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 4f
            }
            val w = b.width.toFloat(); val h = b.height.toFloat()
            c.drawRoundRect(8f, 4f, w - 8, h - 4, 8f, 8f, rp)
            c.drawText(tabs.size.toString(), w / 2, h / 2 + 12, p)
            btnTabs.setImageBitmap(b)
        }
    }

    // ---------------------------------------------------------- loading
    private fun smartUrl(input: String): String {
        val t = input.trim()
        if (t.isEmpty()) return HOME
        if (t.contains(" ") || !t.contains(".")) {
            return searchTemplate().replace("{}", Uri.encode(t))
        }
        return if (t.startsWith("http://") || t.startsWith("https://")) t
               else "https://$t"
    }

    private fun loadFromAddressBar() {
        val v = currentView() ?: return
        v.loadUrl(smartUrl(addressBar.text.toString()))
        hideKeyboard()
        addressBar.clearFocus()
    }

    fun onPageStarted(view: WebView, url: String) {
        if (backgroundPlay) injectBackgroundPlay(view)
        if (view == currentView()) {
            progressBar.visibility = View.VISIBLE
            progressBar.progress = 0
            if (!addressBar.hasFocus()) addressBar.setText(url)
        }
    }

    fun onPageError(view: WebView, url: String) {
        errorOriginalUrls[view] = url
    }

    fun onProgressChanged(view: WebView, progress: Int) {
        if (view == currentView()) {
            progressBar.progress = progress
            if (progress >= 100) progressBar.visibility = View.GONE
        }
    }

    fun onPageFinished(view: WebView, url: String) {
        if (url != GAME) errorOriginalUrls.remove(view)
        if (backgroundPlay) injectBackgroundPlay(view)
        if (view in mutedViews) applyMute(view, true)
        if (view == currentView()) {
            progressBar.visibility = View.GONE
            refreshChrome(view)
            view.postDelayed({ captureThumb(view) }, 600)
        }
        saveSession()
        // Private tabs and internal Mahar pages are not saved to history.
        // History/cookies belong to the profile that OWNS this tab, which
        // may be a background profile finishing a load.
        if (!isPrivate(view) && !url.startsWith("https://mahar.local/")) {
            val ownerId = viewProfile[view] ?: currentProfile.id
            try {
                if (ownerId == currentProfile.id) {
                    db.addHistory(view.title ?: "", url)
                } else {
                    val odb = BookmarksDb(this, ownerId)
                    odb.addHistory(view.title ?: "", url)
                    odb.close()
                }
                ProfileManager.trackDomain(this, ownerId, Uri.parse(url).host)
            } catch (_: Exception) { }
        }
    }

    fun onTitleReceived(view: WebView, title: String?) {
        if (view == currentView() && !title.isNullOrBlank()) {
            // title shown in tab switcher; address bar keeps URL
        }
    }

    private fun refreshChrome(view: WebView) {
        val url = view.url ?: ""
        if (!addressBar.hasFocus()) addressBar.setText(url)
        updateBookmarkStar(url)
        findViewById<ImageButton>(R.id.btn_back).isEnabled = view.canGoBack()
        findViewById<ImageButton>(R.id.btn_forward).isEnabled = view.canGoForward()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(addressBar.windowToken, 0)
    }

    // ---------------------------------------------------------- bookmarks
    private fun toggleBookmark() {
        val v = currentView() ?: return
        val url = v.url ?: return
        if (url == HOME || url == GAME || url == "about:blank") return
        if (isPrivate(v)) {
            Toast.makeText(this, "🔒 Bookmarks are off in private tabs",
                Toast.LENGTH_SHORT).show()
            return
        }
        if (db.isBookmarked(url)) {
            db.removeBookmark(url)
            Toast.makeText(this, R.string.bookmark_removed, Toast.LENGTH_SHORT).show()
        } else {
            db.addBookmark(v.title ?: url, url)
            Toast.makeText(this, R.string.bookmark_added, Toast.LENGTH_SHORT).show()
        }
        updateBookmarkStar(url)
    }

    private fun updateBookmarkStar(url: String) {
        btnBookmark.setImageResource(
            if (db.isBookmarked(url)) android.R.drawable.btn_star_big_on
            else android.R.drawable.btn_star_big_off)
    }

    // ---------------------------------------------------------- downloads
    private fun startDownload(url: String, userAgent: String, contentDisposition: String, mimeType: String) {
        // blob: and data: downloads never reach DownloadManager — the page
        // itself holds the bytes. Pull them through the JS bridge instead.
        if (url.startsWith("blob:")) {
            downloadBlob(url, contentDisposition, mimeType)
            return
        }
        if (url.startsWith("data:")) {
            saveDataUrl(url)
            return
        }
        try {
            var filename = URLUtil.guessFileName(url, contentDisposition, mimeType)
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            if (filename.isBlank() || filename == "downloadfile" || !filename.contains('.')) {
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
                filename = "download_${System.currentTimeMillis()}" + if (ext != null) ".$ext" else ".bin"
            }
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(filename)
                .setDescription(getString(R.string.app_name))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            req.addRequestHeader("User-Agent", userAgent)
            req.addRequestHeader("Cookie", android.webkit.CookieManager.getInstance().getCookie(url) ?: "")
            (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            Toast.makeText(this, "Downloading: $filename", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show()
        }
    }

    /** Fetches a blob: URL inside the page and hands the bytes to the bridge. */
    private fun downloadBlob(url: String, contentDisposition: String, mimeType: String) {
        val wv = currentView()
        if (wv == null) {
            Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show()
            return
        }
        val guessed = try {
            URLUtil.guessFileName(url, contentDisposition, mimeType)
        } catch (e: Exception) { "" }
        val safeName = guessed.replace("'", "").replace("\\", "")
        val js = """
            (function() {
                fetch('$url')
                  .then(function(r) { return r.blob(); })
                  .then(function(b) {
                      var reader = new FileReader();
                      reader.onloadend = function() {
                          var base64 = reader.result.split(',')[1];
                          MaharBlob.saveBlob(base64, b.type || '$mimeType', '$safeName');
                      };
                      reader.onerror = function() { MaharBlob.saveFailed(); };
                      reader.readAsDataURL(b);
                  })
                  .catch(function(e) { MaharBlob.saveFailed(); });
            })();
        """.trimIndent()
        Toast.makeText(this, "Downloading…", Toast.LENGTH_SHORT).show()
        wv.evaluateJavascript(js, null)
    }

    private fun saveDataUrl(url: String) {
        try {
            // data:<mime>;base64,<payload>
            val comma = url.indexOf(',')
            if (comma < 0) throw IllegalArgumentException("bad data url")
            val meta = url.substring(5, comma)
            val mime = meta.substringBefore(';').ifBlank { "application/octet-stream" }
            val payload = url.substring(comma + 1)
            val bytes = if (meta.contains("base64")) Base64.decode(payload, Base64.DEFAULT)
                        else payload.toByteArray(Charsets.UTF_8)
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
            saveToDownloads(bytes, mime, "download_${System.currentTimeMillis()}.$ext")
        } catch (e: Exception) {
            Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show()
        }
    }

    /** Bridge the page calls with blob bytes (base64) to save into Downloads. */
    inner class BlobBridge {
        @JavascriptInterface
        fun saveBlob(base64: String, mimeType: String, fileName: String) {
            try {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                var name = fileName.trim()
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
                if (name.isBlank() || name == "downloadfile" || !name.contains('.')) {
                    name = "download_${System.currentTimeMillis()}" + if (ext != null) ".$ext" else ".bin"
                }
                saveToDownloads(bytes, mimeType.ifBlank { "application/octet-stream" }, name)
            } catch (e: Exception) {
                saveFailed()
            }
        }

        @JavascriptInterface
        fun saveFailed() {
            runOnUiThread { Toast.makeText(this@MainActivity, "Download failed", Toast.LENGTH_SHORT).show() }
        }
    }

    /** Writes bytes into the public Downloads folder (MediaStore on Android 10+). */
    private fun saveToDownloads(bytes: ByteArray, mimeType: String, fileName: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("insert failed")
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            } else {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                File(dir, fileName).writeBytes(bytes)
            }
            runOnUiThread {
                Toast.makeText(this, "Saved to Downloads: $fileName", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            runOnUiThread { Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show() }
        }
    }

    // ---------------------------------------------------------- menu
    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menuInflater.inflate(R.menu.main_menu, popup.menu)
        popup.menu.findItem(R.id.menu_desktop_site).isChecked = desktopSite
        popup.menu.findItem(R.id.menu_block_ads).isChecked = AdBlocker.enabled
        popup.menu.findItem(R.id.menu_background_play).isChecked = backgroundPlay
        popup.menu.findItem(R.id.menu_version).title =
            "Mahar Browser ${BuildConfig.VERSION_NAME}"
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_new_tab -> { newTab(HOME); true }
                R.id.menu_private_tab -> { newTab(HOME, true); true }
                R.id.menu_home -> { currentView()?.loadUrl(HOME); true }
                R.id.menu_close_tab -> { closeTab(current); true }
                R.id.menu_bookmarks -> { showBookmarks(); true }
                R.id.menu_history -> { showHistory(); true }
                R.id.menu_find -> { showFindDialog(); true }
                R.id.menu_share -> { shareCurrent(); true }
                R.id.menu_mahar_ai -> {
                    startActivity(Intent(this, MaharAiActivity::class.java)); true }
                R.id.menu_profiles -> {
                    val i = Intent(this, ProfilesActivity::class.java)
                    i.putExtra("current_url", currentView()?.url ?: "")
                    profilesLauncher.launch(i); true }
                R.id.menu_cookies -> {
                    val i = Intent(this, CookiesActivity::class.java)
                    i.putExtra("profile_id", currentProfile.id)
                    startActivity(i); true }
                R.id.menu_update -> { UpdateManager.check(this, manual = true); true }
                R.id.menu_translate -> { translateCurrent(); true }
                R.id.menu_my_links -> { showMyLinks(); true }
                R.id.menu_game -> { currentView()?.loadUrl(GAME); true }
                R.id.menu_search_engine -> { showSearchEngineDialog(); true }
                R.id.menu_theme -> { showThemeDialog(); true }
                R.id.menu_desktop_site -> {
                    desktopSite = !desktopSite
                    prefs.edit().putBoolean("desktop_site", desktopSite).apply()
                    // Apply to every tab, but reload only the front one —
                    // reloading background tabs would restart their videos.
                    sessions.values.forEach { sess ->
                        sess.tabs.forEach {
                            it.settings.userAgentString =
                                if (desktopSite) DESKTOP_UA else mobileUa
                        }
                    }
                    currentView()?.reload()
                    true
                }
                R.id.menu_block_ads -> {
                    AdBlocker.enabled = !AdBlocker.enabled
                    prefs.edit().putBoolean("block_ads", AdBlocker.enabled).apply()
                    currentView()?.reload()
                    true
                }
                R.id.menu_background_play -> {
                    setBackgroundPlay(!backgroundPlay)
                    true
                }
                R.id.menu_ip_changer -> { showProxyDialog(); true }
                else -> false
            }
        }
        popup.show()
    }

    private fun applyAppNightMode() {
        AppCompatDelegate.setDefaultNightMode(when (themeMode) {
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        })
        darkMode = effectiveDark()
    }

    private fun applyWebDarkMode(wv: WebView) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, effectiveDark())
        }
    }

    private fun shareCurrent() {
        val v = currentView() ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, v.url ?: "")
        }
        startActivity(Intent.createChooser(send, getString(R.string.share)))
    }

    private fun showFindDialog() {
        val v = currentView() ?: return
        val input = EditText(this).apply { hint = getString(R.string.find_in_page) }
        AlertDialog.Builder(this)
            .setTitle(R.string.find_in_page)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                v.findAllAsync(input.text.toString())
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        input.requestFocus()
    }

    // ------------------------------------------------- v4: desktop parity
    private fun translateCurrent() {
        val v = currentView() ?: return
        val url = v.url ?: return
        if (url.startsWith("https://mahar.local/") || url == "about:blank") {
            Toast.makeText(this, "Open a website first",
                Toast.LENGTH_SHORT).show()
            return
        }
        v.loadUrl("https://translate.google.com/translate?sl=auto&tl=ur&u=" +
            Uri.encode(url))
    }

    private fun showMyLinks() {
        val names = MY_LINKS.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.my_links)
            .setItems(names) { _, which ->
                currentView()?.loadUrl(MY_LINKS[which].second)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showSearchEngineDialog() {
        val names = SEARCH_ENGINES.keys.toTypedArray()
        val selected = names.indexOf(searchEngine).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.search_engine)
            .setSingleChoiceItems(names, selected) { d, which ->
                searchEngine = names[which]
                prefs.edit().putString("search_engine", searchEngine).apply()
                Toast.makeText(this, "Search: $searchEngine", Toast.LENGTH_SHORT).show()
                if (currentView()?.url == HOME) currentView()?.loadUrl(HOME)
                d.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showThemeDialog() {
        val labels = arrayOf("Light", "Dark", "System (phone jaisa)")
        val values = arrayOf("light", "dark", "system")
        val selected = values.indexOf(themeMode).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.theme)
            .setSingleChoiceItems(labels, selected) { d, which ->
                themeMode = values[which]
                prefs.edit().putString("theme_mode", themeMode)
                    .putBoolean("dark_mode", themeMode == "dark").apply()
                applyAppNightMode()
                tabs.forEach { applyWebDarkMode(it) }
                if (currentView()?.url == HOME) currentView()?.loadUrl(HOME)
                d.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // ------------------------------------------------- v6: profile switching
    private fun updateProfileBar() {
        val count = if (::session.isInitialized) session.tabs.size else 0
        profileLabel.text = "👤 ${currentProfile.name}  •  $count tabs  •  Tap to switch profile"
    }

    private fun domainsFor(profileId: String): Set<String> {
        val out = ProfileManager.domains(this, profileId).toMutableSet()
        try {
            val hist = if (profileId == currentProfile.id) {
                db.allHistory()
            } else {
                val odb = BookmarksDb(this, profileId)
                val h = odb.allHistory()
                odb.close()
                h
            }
            hist.forEach { b -> Uri.parse(b.url).host?.let { out += it } }
        } catch (_: Exception) { }
        return out
    }

    private fun switchProfile(target: BrowserProfile, openUrl: String? = null, tabIndex: Int? = null) {
        if (target.id == currentProfile.id) {
            if (tabIndex != null) switchTo(tabIndex)
            else if (!openUrl.isNullOrBlank()) currentView()?.loadUrl(openUrl)
            return
        }
        if (switchingProfile) return
        switchingProfile = true
        currentView()?.let { captureThumb(it) }
        val oldProfile = currentProfile
        // 1. Old profile's cookies: save a snapshot (its tabs stay alive below)
        ProfileManager.snapshotCookies(this, oldProfile.id, domainsFor(oldProfile.id))
        // 2. Background play ON: old profile's tabs keep running (videos do
        //    not pause). OFF: pause them, they stay in memory as they were.
        if (!backgroundPlay) {
            session.tabs.forEach { try { it.onPause() } catch (_: Exception) { } }
        }
        try { db.close() } catch (_: Exception) { }
        // 3. Clear cookies, then load the new profile's cookies + its tabs.
        ProfileManager.clearCookies {
            runOnUiThread {
                switchingProfile = false
                ProfileManager.setCurrent(this, target.id)
                currentProfile = target
                profileName = target.name
                db = BookmarksDb(this, target.id)
                ProfileManager.restoreCookies(this, target.id)
                session = sessions.getOrPut(target.id) { ProfileSession() }
                session.tabs.forEach { try { it.onResume() } catch (_: Exception) { } }
                if (tabIndex != null && tabIndex in session.tabs.indices) {
                    session.current = tabIndex
                }
                updateProfileBar()
                if (session.tabs.isEmpty()) {
                    newTab(openUrl ?: HOME)
                } else {
                    if (session.current !in session.tabs.indices) session.current = 0
                    showCurrent()
                    updateTabsButton()
                    if (!openUrl.isNullOrBlank()) currentView()?.loadUrl(openUrl)
                }
                saveSession()
                Toast.makeText(this, "Switched to ${target.name}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ------------------------------------------ v9: session save / restore
    /**
     * Saves every profile's open tabs (URL + title) so closing and
     * reopening the app brings them all back. Private tabs are never saved.
     */
    private fun saveSession() {
        if (!::prefs.isInitialized || !::session.isInitialized) return
        try {
            val profilesJson = JSONObject()
            for ((profileId, sess) in sessions) {
                val tabsJson = JSONArray()
                var savedCurrent = 0
                sess.tabs.forEachIndexed { i, wv ->
                    val priv = i in sess.tabPrivate.indices && sess.tabPrivate[i]
                    if (priv) return@forEachIndexed
                    // If the tab is showing the offline game because the real
                    // page failed, save the real page so restore retries it.
                    val liveUrl = wv.url
                    val url = pendingUrls[wv]
                        ?: if (liveUrl == GAME) errorOriginalUrls[wv] ?: liveUrl
                           else liveUrl
                        ?: return@forEachIndexed
                    if (url.isBlank() || url == "about:blank") return@forEachIndexed
                    if (i == sess.current) savedCurrent = tabsJson.length()
                    tabsJson.put(JSONObject()
                        .put("url", url)
                        .put("title", restoredTitles[wv] ?: wv.title ?: "")
                        .put("muted", wv in mutedViews))
                }
                if (tabsJson.length() > 0) {
                    profilesJson.put(profileId, JSONObject()
                        .put("current", savedCurrent)
                        .put("tabs", tabsJson))
                }
            }
            val root = JSONObject()
                .put("currentProfile", currentProfile.id)
                .put("profiles", profilesJson)
            prefs.edit().putString("saved_session", root.toString()).apply()
        } catch (_: Exception) { }
    }

    /**
     * Rebuilds all profiles' tabs from the saved session. Only the front
     * tab loads immediately; the rest load when first opened, so reopening
     * with many tabs does not crash the app.
     */
    private fun restoreSession() {
        var restored = false
        try {
            val raw = prefs.getString("saved_session", null)
            if (!raw.isNullOrBlank()) {
                val root = JSONObject(raw)
                val profilesJson = root.optJSONObject("profiles")
                val known = ProfileManager.allProfiles(this).map { it.id }.toSet()
                if (profilesJson != null) {
                    for (profileId in profilesJson.keys()) {
                        if (profileId !in known) continue
                        val pJson = profilesJson.optJSONObject(profileId) ?: continue
                        val tabsJson = pJson.optJSONArray("tabs") ?: continue
                        if (tabsJson.length() == 0) continue
                        val sess = sessions.getOrPut(profileId) { ProfileSession() }
                        for (i in 0 until tabsJson.length()) {
                            val t = tabsJson.optJSONObject(i) ?: continue
                            val url = t.optString("url")
                            if (url.isBlank()) continue
                            val wv = makeWebView()
                            viewProfile[wv] = profileId
                            pendingUrls[wv] = url
                            restoredTitles[wv] = t.optString("title")
                            if (t.optBoolean("muted", false)) mutedViews.add(wv)
                            sess.tabs.add(wv)
                            sess.tabPrivate.add(false)
                        }
                        if (sess.tabs.isNotEmpty()) {
                            sess.current = pJson.optInt("current", 0)
                                .coerceIn(0, sess.tabs.size - 1)
                            restored = true
                        }
                    }
                }
            }
        } catch (_: Exception) { }
        session = sessions.getOrPut(currentProfile.id) { ProfileSession() }
        if (session.tabs.isEmpty()) {
            newTab(HOME)
        } else {
            if (session.current !in session.tabs.indices) session.current = 0
            showCurrent()
        }
        if (restored) updateProfileBar()
    }

    // ------------------------------------------ v9: background play helpers
    /**
     * Makes the page believe it is always visible, so sites (YouTube etc.)
     * do not pause playback when the tab/profile is in the background or
     * the app is minimized.
     */
    private fun injectBackgroundPlay(view: WebView) {
        val js = """
            (function() {
                if (window.__maharBgPlay) return;
                window.__maharBgPlay = true;
                var assertVisible = function() {
                    try {
                        Object.defineProperty(document, 'hidden',
                            { get: function() { return false; }, configurable: true });
                        Object.defineProperty(document, 'visibilityState',
                            { get: function() { return 'visible'; }, configurable: true });
                        document.hasFocus = function() { return true; };
                    } catch (e) {}
                    try {
                        var ms = navigator.mediaSession;
                        if (ms && !ms.__maharWrapped) {
                            var orig = ms.setActionHandler.bind(ms);
                            try { orig('pause', null); orig('stop', null); } catch (e) {}
                            ms.setActionHandler = function(a, h) {
                                if (a === 'pause' || a === 'stop') return;
                                return orig(a, h);
                            };
                            ms.__maharWrapped = true;
                        }
                    } catch (e) {}
                };
                assertVisible();
                setInterval(assertVisible, 3000);
                // Watchdog: if this tab is in the background and its video
                // gets paused by the site/system, start it again. Native
                // code sets __maharWatchdog only for background tabs whose
                // video was playing when the user left them.
                var arm = function(v) {
                    if (v.__maharArmed) return;
                    v.__maharArmed = true;
                    v.addEventListener('pause', function() {
                        if (window.__maharWatchdog && !v.ended) {
                            setTimeout(function() {
                                if (window.__maharWatchdog && v.paused) {
                                    v.play().catch(function() {});
                                }
                            }, 300);
                        }
                    });
                };
                setInterval(function() {
                    document.querySelectorAll('video,audio').forEach(function(v) {
                        arm(v);
                        if (window.__maharWatchdog && v.paused && !v.ended) {
                            v.play().catch(function() {});
                        }
                    });
                }, 1500);
                try {
                    var block = function(e) { e.stopImmediatePropagation(); };
                    document.addEventListener('visibilitychange', block, true);
                    window.addEventListener('visibilitychange', block, true);
                    window.addEventListener('pagehide', block, true);
                    window.addEventListener('blur', block, true);
                    document.addEventListener('freeze', block, true);
                } catch (e) {}
            })();
        """.trimIndent()
        try { view.evaluateJavascript(js, null) } catch (_: Exception) { }
    }

    /**
     * Arms the keep-playing watchdog for a tab going to the background —
     * but only if a video/audio is actually playing right now, so a video
     * the user paused on purpose stays paused. Front tab: watchdog off.
     */
    private fun setWatchdog(view: WebView, background: Boolean) {
        if (!backgroundPlay) {
            try { view.evaluateJavascript("window.__maharWatchdog=false;", null) }
            catch (_: Exception) { }
            return
        }
        if (!background) {
            try { view.evaluateJavascript("window.__maharWatchdog=false;", null) }
            catch (_: Exception) { }
            return
        }
        try {
            view.evaluateJavascript(
                "(function(){var p=false;document.querySelectorAll('video,audio')" +
                ".forEach(function(v){if(!v.paused&&!v.ended)p=true;});return p?'1':'0';})()"
            ) { result ->
                val playing = result?.contains("1") == true
                try {
                    view.evaluateJavascript(
                        "window.__maharWatchdog=$playing;", null)
                } catch (_: Exception) { }
            }
        } catch (_: Exception) { }
    }

    private fun setBackgroundPlay(on: Boolean) {
        backgroundPlay = on
        prefs.edit().putBoolean(BackgroundPlayService.KEY_BG_PLAY, on).apply()
        if (on) {
            requestNotificationPermission()
            BackgroundPlayService.start(this)
            sessions.values.forEach { sess ->
                sess.tabs.forEach { wv ->
                    try { wv.onResume() } catch (_: Exception) { }
                    injectBackgroundPlay(wv)
                }
            }
            Toast.makeText(this, "Background play ON — tabs keep running", Toast.LENGTH_SHORT).show()
        } else {
            BackgroundPlayService.stop(this)
            // Pause everything except the tab in front, like before.
            val front = currentView()
            sessions.values.forEach { sess ->
                sess.tabs.forEach { wv ->
                    if (wv != front) try { wv.onPause() } catch (_: Exception) { }
                }
            }
            Toast.makeText(this, "Background play OFF", Toast.LENGTH_SHORT).show()
        }
    }

    /** Mutes/unmutes all media in a tab, including media added later. */
    private fun applyMute(view: WebView, mute: Boolean) {
        val js = if (mute) """
            (function() {
                var f = function() {
                    document.querySelectorAll('video,audio').forEach(function(e) { e.muted = true; });
                };
                f();
                if (window.__maharMuteTimer) clearInterval(window.__maharMuteTimer);
                window.__maharMuteTimer = setInterval(f, 1000);
            })();
        """.trimIndent() else """
            (function() {
                if (window.__maharMuteTimer) { clearInterval(window.__maharMuteTimer); window.__maharMuteTimer = null; }
                document.querySelectorAll('video,audio').forEach(function(e) { e.muted = false; });
            })();
        """.trimIndent()
        try { view.evaluateJavascript(js, null) } catch (_: Exception) { }
    }

    /** Small preview snapshot of a tab for the Chrome-like tabs screen. */
    private fun captureThumb(view: WebView) {
        try {
            if (view.width <= 0 || view.height <= 0) return
            // Only the full-size front tab makes a useful preview.
            if (view != currentView()) return
            val scale = 240f / view.width
            val bmp = Bitmap.createBitmap(240, (view.height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.scale(scale, scale)
            view.draw(canvas)
            tabThumbs.put(view, bmp)?.recycle()
        } catch (_: Exception) { }
    }

    // ---------------------------------------------------------- dialogs
    private fun showTabSwitcher() {
        currentView()?.let { captureThumb(it) }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        lateinit var dialog: AlertDialog
        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        fun tabRow(wv: WebView, isCurrent: Boolean, isPrivateTab: Boolean,
                   onOpen: () -> Unit, onClose: (() -> Unit)?): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 10, 8, 10)
                if (isCurrent) setBackgroundColor(0xFFE8F0FE.toInt())
            }
            // Chrome-like page preview
            val thumb = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(104), dp(66)).apply {
                    marginEnd = dp(12)
                }
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(0xFFD1D5DB.toInt())
                tabThumbs[wv]?.let { setImageBitmap(it) }
            }
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val title = TextView(this).apply {
                val base = (wv.title ?: "").ifBlank {
                    restoredTitles[wv]?.ifBlank { null } ?: pendingUrls[wv] ?: wv.url ?: "New Tab"
                }
                text = (if (isPrivateTab) "🔒 " else "") + base.take(90)
                textSize = 15f
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                if (isCurrent) setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            val urlLine = TextView(this).apply {
                text = (pendingUrls[wv] ?: wv.url ?: "").take(70)
                textSize = 12f
                setTextColor(0xFF6B7280.toInt())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            col.addView(title)
            col.addView(urlLine)
            val mute = TextView(this).apply {
                text = if (wv in mutedViews) "  🔇  " else "  🔊  "
                textSize = 17f
                setOnClickListener {
                    if (wv in mutedViews) {
                        mutedViews.remove(wv)
                        applyMute(wv, false)
                    } else {
                        mutedViews.add(wv)
                        applyMute(wv, true)
                    }
                    text = if (wv in mutedViews) "  🔇  " else "  🔊  "
                }
            }
            row.addView(thumb)
            row.addView(col)
            row.addView(mute)
            if (onClose != null) {
                val close = TextView(this).apply {
                    text = "  ✕  "
                    textSize = 18f
                    setOnClickListener { onClose() }
                }
                row.addView(close)
            }
            row.setOnClickListener { onOpen() }
            return row
        }

        // Current profile header + its tabs with previews
        list.addView(TextView(this).apply {
            text = "👤 ${currentProfile.name} — ${tabs.size} tabs"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(8, 4, 8, 12)
        })
        tabs.forEachIndexed { i, wv ->
            list.addView(tabRow(wv, i == current,
                i in tabPrivate.indices && tabPrivate[i],
                onOpen = { switchTo(i); dialog.dismiss() },
                onClose = { closeTab(i); dialog.dismiss(); showTabSwitcher() }))
        }

        // Other profiles: every tab listed with its preview; tap = go there
        val others = ProfileManager.allProfiles(this).filter { it.id != currentProfile.id }
        for (other in others) {
            val sess = sessions[other.id]
            val count = sess?.tabs?.size ?: 0
            list.addView(TextView(this).apply {
                text = "👤 ${other.name} — $count tabs (background)"
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(8, 20, 8, 8)
                setOnClickListener { dialog.dismiss(); switchProfile(other) }
            })
            sess?.tabs?.forEachIndexed { i, wv ->
                list.addView(tabRow(wv, false,
                    i in sess.tabPrivate.indices && sess.tabPrivate[i],
                    onOpen = { dialog.dismiss(); switchProfile(other, tabIndex = i) },
                    onClose = null))
            }
        }

        scroll.addView(list)
        layout.addView(scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val dialogBuilt = AlertDialog.Builder(this)
            .setTitle("Tabs")
            .setView(layout)
            .setPositiveButton(R.string.new_tab) { _, _ -> newTab(HOME) }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog = dialogBuilt
        dialog.show()
    }

    private fun showBookmarks() {
        val items = db.allBookmarks()
        showLinkList(getString(R.string.bookmarks),
            if (items.isEmpty()) getString(R.string.no_bookmarks) else null,
            items,
            onOpen = { b -> currentView()?.loadUrl(b.url) },
            onDelete = { b -> db.removeBookmark(b.url); currentView()?.let { updateBookmarkStar(it.url ?: "") } })
    }

    private fun showHistory() {
        val items = db.allHistory()
        if (items.isEmpty()) {
            AlertDialog.Builder(this).setTitle(R.string.history)
                .setMessage(R.string.no_history)
                .setPositiveButton(android.R.string.ok, null).show()
            return
        }
        val names = items.map { it.title.take(50) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.history)
            .setItems(names) { _, which -> currentView()?.loadUrl(items[which].url) }
            .setNeutralButton(R.string.clear_history) { _, _ ->
                db.clearHistory()
                Toast.makeText(this, R.string.history_cleared, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showLinkList(
        title: String, emptyMsg: String?,
        items: List<Bookmark>,
        onOpen: (Bookmark) -> Unit,
        onDelete: ((Bookmark) -> Unit)?
    ) {
        if (items.isEmpty() && emptyMsg != null) {
            AlertDialog.Builder(this).setTitle(title).setMessage(emptyMsg)
                .setPositiveButton(android.R.string.ok, null).show()
            return
        }
        val names = items.map { it.title.take(50) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(names) { _, which -> onOpen(items[which]) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        // note: long-press delete omitted for simplicity in v1; bookmarks
        // can be removed via the ☆ toggle on the page itself
    }

    // ---------------------------------------------------------- IP changer
    private fun rotateLabel(): String {
        val m = ProxyManager.getRotateMinutes(this)
        return if (m <= 0) "Auto-change: Off" else "Auto-change: ${m}min"
    }

    private fun showProxyDialog() {
        val ctx = this
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 2)
        }

        root.addView(TextView(ctx).apply {
            text = getString(R.string.proxy_info)
            textSize = 13f
            setPadding(0, 0, 0, 8)
        })

        val toggle = androidx.appcompat.widget.SwitchCompat(ctx).apply {
            text = getString(R.string.ip_changer)
            isChecked = ProxyManager.enabled
        }
        root.addView(toggle)

        val status = TextView(ctx).apply {
            textSize = 13f
            setPadding(0, 8, 0, 8)
            text = ProxyManager.statusText()
        }
        root.addView(status)

        val listView = ListView(ctx)
        root.addView(
            listView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (220 * density).toInt()
            )
        )

        fun refreshList() {
            val proxies = ProxyManager.getProxies(ctx)
            val adapter = object : ArrayAdapter<String>(
                ctx,
                android.R.layout.simple_list_item_2,
                android.R.id.text1,
                proxies.map { it.label() }
            ) {
                override fun getView(
                    position: Int,
                    convertView: View?,
                    parent: ViewGroup
                ): View {
                    val v = super.getView(position, convertView, parent)
                    val p = proxies[position]
                    v.findViewById<TextView>(android.R.id.text1).text =
                        (if (p == ProxyManager.active && ProxyManager.enabled) "● " else "") + p.country
                    v.findViewById<TextView>(android.R.id.text2).text =
                        "${p.host}:${p.port}"
                    return v
                }
            }
            listView.adapter = adapter
            listView.setOnItemClickListener { _, _, pos, _ ->
                val p = proxies[pos]
                ProxyManager.applyProxy(p)
                currentView()?.reload()
                status.text = ProxyManager.statusText()
                refreshList()
                Toast.makeText(ctx, "IP: ${p.label()}", Toast.LENGTH_SHORT).show()
            }
            listView.setOnItemLongClickListener { _, _, pos, _ ->
                val p = proxies[pos]
                AlertDialog.Builder(ctx)
                    .setMessage("Delete ${p.label()}?")
                    .setPositiveButton("Delete") { _, _ ->
                        val l = ProxyManager.getProxies(ctx).toMutableList()
                        l.removeAt(pos)
                        ProxyManager.saveProxies(ctx, l)
                        if (ProxyManager.active == p) {
                            ProxyManager.applyProxy(l.firstOrNull())
                            currentView()?.reload()
                        }
                        status.text = ProxyManager.statusText()
                        refreshList()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                true
            }
        }
        refreshList()

        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }
        val addBtn = Button(ctx).apply { text = getString(R.string.add_proxy) }
        val rotateBtn = Button(ctx).apply { text = rotateLabel() }
        addBtn.setOnClickListener {
            showAddProxyDialog {
                refreshList()
                status.text = ProxyManager.statusText()
            }
        }
        rotateBtn.setOnClickListener {
            showRotateDialog { rotateBtn.text = rotateLabel() }
        }
        btnRow.addView(addBtn)
        btnRow.addView(rotateBtn)
        root.addView(btnRow)

        toggle.setOnCheckedChangeListener { _, on ->
            if (!ProxyManager.setEnabled(ctx, on)) {
                toggle.isChecked = false
                Toast.makeText(ctx, R.string.add_proxy_first, Toast.LENGTH_SHORT).show()
            } else {
                currentView()?.reload()
            }
            status.text = ProxyManager.statusText()
            refreshList()
        }

        AlertDialog.Builder(ctx)
            .setTitle(R.string.ip_changer)
            .setView(root)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showAddProxyDialog(onDone: () -> Unit) {
        val ctx = this
        val pad = (16 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, 0, pad, 0)
        }
        val country = EditText(ctx).apply { hint = "Country (e.g. Germany)" }
        val host = EditText(ctx).apply { hint = "Host (e.g. 1.2.3.4)" }
        val port = EditText(ctx).apply {
            hint = "Port (e.g. 8080)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        layout.addView(country)
        layout.addView(host)
        layout.addView(port)
        AlertDialog.Builder(ctx)
            .setTitle(R.string.add_proxy)
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val h = host.text.toString().trim()
                val p = port.text.toString().trim().toIntOrNull() ?: 0
                if (h.isEmpty() || p <= 0) {
                    Toast.makeText(ctx, "Enter a valid host and port", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val list = ProxyManager.getProxies(ctx).toMutableList()
                list += ProxyServer(
                    country.text.toString().trim().ifEmpty { "Proxy" }, h, p
                )
                ProxyManager.saveProxies(ctx, list)
                Toast.makeText(ctx, "Proxy saved", Toast.LENGTH_SHORT).show()
                onDone()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showRotateDialog(onDone: () -> Unit) {
        val options = arrayOf("Off", "5 minutes", "15 minutes", "30 minutes", "60 minutes")
        val values = intArrayOf(0, 5, 15, 30, 60)
        val current = values.indexOf(ProxyManager.getRotateMinutes(this)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Auto-change IP")
            .setSingleChoiceItems(options, current) { d, which ->
                ProxyManager.setRotateMinutes(this, values[which])
                onDone()
                d.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
