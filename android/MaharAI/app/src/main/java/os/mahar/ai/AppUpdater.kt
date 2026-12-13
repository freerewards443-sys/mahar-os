package os.mahar.ai

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.ProgressBar
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * IN-APP UPDATE (v1.9): GitHub releases se naya version check,
 * APK app ke ANDAR download (progress % ke saath, Chrome nahi),
 * phir Android install screen. Install ka tap Android ki pabandi
 * hai — user ko dabana parega; same signature, data mehfooz.
 */
object AppUpdater {

    private const val API =
        "https://api.github.com/repos/freerewards443-sys/mahar-os" +
            "/releases?per_page=30"

    data class Release(val code: Int, val name: String,
                       val sizeBytes: Long, val url: String)

    /** Tag "ai-android-10" se versionCode. Pure — unit test. */
    fun codeFromTag(tag: String): Int? =
        Regex("^ai-android-(\\d+)$").matchEntire(tag.trim())
            ?.groupValues?.get(1)?.toIntOrNull()

    /** Releases JSON se sab se naya ai-android release. Pure. */
    fun latestFromJson(json: String): Release? {
        return try {
            val arr = JSONArray(json)
            var best: Release? = null
            for (i in 0 until arr.length()) {
                val rel = arr.optJSONObject(i) ?: continue
                val code = codeFromTag(rel.optString("tag_name"))
                    ?: continue
                val assets = rel.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val a = assets.optJSONObject(j) ?: continue
                    if (!a.optString("name").endsWith(".apk")) continue
                    val r = Release(code,
                        rel.optString("name", "Mahar AI $code"),
                        a.optLong("size"),
                        a.optString("browser_download_url"))
                    if (best == null || code > best.code) best = r
                }
            }
            best
        } catch (e: Exception) { null }
    }

    fun currentCode(ctx: Context): Int = try {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt()
        else @Suppress("DEPRECATION") info.versionCode
    } catch (e: Exception) { 0 }

    /** Check karo; result Roman Urdu me dialog + chat callback. */
    fun check(act: Activity, onMessage: (String) -> Unit = {}) {
        Toast.makeText(act, "Update check kar raha hoon…",
            Toast.LENGTH_SHORT).show()
        Thread {
            val main = Handler(Looper.getMainLooper())
            try {
                val conn = URL(API).openConnection() as HttpURLConnection
                conn.setRequestProperty("Accept",
                    "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "MaharAI")
                conn.connectTimeout = 15000; conn.readTimeout = 20000
                val body = conn.inputStream.bufferedReader().readText()
                val latest = latestFromJson(body)
                    ?: throw Exception("release list nahi mili")
                val cur = currentCode(act)
                main.post {
                    if (latest.code <= cur) {
                        val msg = "✅ Sab se naya version chal raha hai " +
                            "(v$cur). Update ki zaroorat nahi."
                        Toast.makeText(act, msg, Toast.LENGTH_LONG).show()
                        onMessage(msg)
                    } else {
                        val mb = latest.sizeBytes / 1048576.0
                        val msg = "🆕 Naya version aya hai: ${latest.name} " +
                            "(v${latest.code}), size ${"%.0f".format(mb)} MB. " +
                            "Download app ke andar hoga, Chrome nahi khulega. " +
                            "Data ~${"%.0f".format(mb)} MB lagega — Wi-Fi ho to behtar."
                        onMessage(msg)
                        AlertDialog.Builder(act)
                            .setTitle("🆕 Update available")
                            .setMessage(msg + "\n\nDownload ke baad Android " +
                                "install screen khulegi — Install ka tap " +
                                "tumhein dabana parega (Android ki " +
                                "pabandi hai). Same signature hai, chats/" +
                                "keys/memory mehfooz rahenge, uninstall " +
                                "mat karna.")
                            .setPositiveButton("⬇ Download karo") { _, _ ->
                                download(act, latest, onMessage)
                            }
                            .setNegativeButton("Baad me", null)
                            .show()
                    }
                }
            } catch (e: Exception) {
                main.post {
                    val msg = "❌ Update check nahi ho saka: " +
                        "${e.javaClass.simpleName} — internet check kar " +
                        "ke dobara try karo."
                    Toast.makeText(act, msg, Toast.LENGTH_LONG).show()
                    onMessage(msg)
                }
            }
        }.start()
    }

    private fun download(act: Activity, rel: Release,
                         onMessage: (String) -> Unit) {
        // Data Bachao ON + Wi-Fi nahi = bari APK download roko
        if (!DataBachao.canBigDownload(act)) {
            Toast.makeText(act, DataBachao.BLOCKED_MSG,
                Toast.LENGTH_LONG).show()
            onMessage(DataBachao.BLOCKED_MSG)
            return
        }
        val bar = ProgressBar(act, null,
            android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0
        }
        val dialog = AlertDialog.Builder(act)
            .setTitle("⬇ Download ho raha hai…")
            .setMessage("0% — app band mat karo")
            .setView(bar)
            .setCancelable(false)
            .show()
        Thread {
            val main = Handler(Looper.getMainLooper())
            try {
                val dir = File(act.cacheDir, "update").apply { mkdirs() }
                val out = File(dir, "MaharAI.apk")
                val conn = URL(rel.url).openConnection()
                    as HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", "MaharAI")
                conn.connectTimeout = 20000; conn.readTimeout = 60000
                val total = if (conn.contentLengthLong > 0)
                    conn.contentLengthLong else rel.sizeBytes
                conn.inputStream.use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L; var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n); done += n
                            val pct = if (total > 0)
                                (done * 100 / total).toInt() else 0
                            if (pct != lastPct) {
                                lastPct = pct
                                main.post {
                                    bar.progress = pct
                                    dialog.setMessage(
                                        "$pct% — ${done / 1048576} / " +
                                            "${total / 1048576} MB")
                                }
                            }
                        }
                    }
                }
                if (out.length() < 1_000_000)
                    throw Exception("download adhoora raha")
                main.post {
                    dialog.dismiss()
                    onMessage("✅ Download mukammal. Install screen " +
                        "khol raha hoon — Install dabao, data mehfooz " +
                        "rahega.")
                    install(act, out, onMessage)
                }
            } catch (e: Exception) {
                main.post {
                    dialog.dismiss()
                    val msg = "❌ Download fail: ${e.javaClass.simpleName}" +
                        " — internet/Wi-Fi check kar ke dobara " +
                        "\"Update check karo\" dabao."
                    Toast.makeText(act, msg, Toast.LENGTH_LONG).show()
                    onMessage(msg)
                }
            }
        }.start()
    }

    private fun install(act: Activity, apk: File,
                        onMessage: (String) -> Unit) {
        try {
            val uri = FileProvider.getUriForFile(
                act, act.packageName + ".files", apk)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri,
                    "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            act.startActivity(intent)
        } catch (e: Exception) {
            onMessage("❌ Install screen nahi khuli: " +
                "${e.javaClass.simpleName}. Settings > Apps > Mahar AI " +
                "> Install unknown apps ON kar ke dobara try karo.")
        }
    }
}
