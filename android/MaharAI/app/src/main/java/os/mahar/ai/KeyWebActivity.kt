package os.mahar.ai

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar

/** Provider ki free-key page app ke andar hi — user login kar ke key copy kare. */
class KeyWebActivity : Activity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = Ui.palette(this)
        Ui.applyWindow(this, p)
        val provider = intent.getStringExtra("provider") ?: "gemini"
        val url = Prefs.keyPageUrl(provider)

        val root = Ui.col(this)
        root.setBackgroundColor(p.bg)
        val bar = Ui.row(this)
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10))
        val back = Ui.text(this, "←", 24f, p.text, bold = true)
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val titleCol = Ui.col(this)
        titleCol.addView(Ui.text(this, Prefs.providerName(provider) + " free key",
            18f, p.text, bold = true))
        titleCol.addView(Ui.text(this,
            "Login karo → Create API key → key copy kar ke wapas paste karo",
            13f, p.muted))
        bar.addView(titleCol, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bar)

        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        root.addView(progress, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)))

        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        if (android.os.Build.VERSION.SDK_INT >= 26)
            web.settings.safeBrowsingEnabled = true
        web.settings.loadWithOverviewMode = true
        web.settings.useWideViewPort = true
        web.webViewClient = WebViewClient()
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress >= 100)
                    android.view.View.GONE else android.view.View.VISIBLE
            }
        }
        root.addView(web, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        web.loadUrl(url)
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            try { web.stopLoading(); web.destroy() } catch (e: Exception) { }
        }
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else finish()
    }
}
