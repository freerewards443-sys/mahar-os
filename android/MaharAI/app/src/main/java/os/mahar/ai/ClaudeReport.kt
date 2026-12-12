package os.mahar.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast

/**
 * "MUSE KO REPORT" (v1.9): kaam atak jaye / skill na mile / error aye
 * / user kahe "report bhejo" to report khud tayyar — kya kaam tha,
 * kahan atka, error, konsi skill chahiye, app version, phone/Android.
 * PRIVATE chats, API keys, passwords KABHI report me nahi.
 * Aik tap email: Gmail compose To/Subject/body bhara hua, user sirf
 * Send dabaye. Backup: Copy + Share sheet.
 * Sach: bina tap ke khud-bakhud email bhejna Android me mumkin nahi.
 */
object ClaudeReport {

    const val TO = "freerewards443@gmail.com"
    const val SUBJECT = "Mahar AI Report"

    @Volatile var lastTask: String = ""
    @Volatile var lastStuck: String = ""
    @Volatile var lastError: String = ""

    fun noteTask(task: String) { if (task.isNotBlank()) lastTask = task.take(300) }
    fun noteStuck(where: String, error: String = "") {
        if (where.isNotBlank()) lastStuck = where.take(400)
        if (error.isNotBlank()) lastError = error.take(400)
    }

    /** Report text — private data bilkul nahi. */
    fun build(ctx: Context, task: String = lastTask,
              stuck: String = lastStuck, error: String = lastError,
              neededSkill: String = ""): String {
        val version = try {
            val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            "${info.versionName} (versionCode " +
                "${if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode})"
        } catch (e: Exception) { "?" }
        val skill = neededSkill.ifBlank {
            Skills.select(ctx, task).firstOrNull()?.name
                ?: "koi skill match nahi hui — nayi skill chahiye"
        }
        return """
Assalam-o-Alaikum Muse, Mahar AI ki report:

KAAM KYA THA: ${task.ifBlank { "(user ne khud report bheji)" }}
KAHAN ATKA: ${stuck.ifBlank { "(wazeh nahi)" }}
ERROR: ${error.ifBlank { "(koi error text nahi)" }}
SKILL: $skill
APP VERSION: Mahar AI $version
PHONE: ${Build.MANUFACTURER} ${Build.MODEL}
ANDROID: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
APP CONTROL (Accessibility): ${if (MaharAccessibilityService.isOn()) "ON" else "OFF"}
${CallDiag.reportSection(ctx)}

Note: is report me private chats, API keys ya passwords nahi hain.
Meherbani kar ke masla theek kar ke naya version de dein.
""".trimIndent()
    }

    /** Gmail compose kholo — To/Subject/body bhara hua, sirf Send dabana hai. */
    fun openEmail(ctx: Context, body: String): Boolean {
        val gmail = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            setPackage("com.google.android.gm")
            putExtra(Intent.EXTRA_EMAIL, arrayOf(TO))
            putExtra(Intent.EXTRA_SUBJECT, SUBJECT)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            ctx.startActivity(gmail); true
        } catch (e: Exception) {
            try {
                val mailto = Intent(Intent.ACTION_SENDTO,
                    Uri.parse("mailto:$TO?subject=" +
                        Uri.encode(SUBJECT) + "&body=" + Uri.encode(body)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(mailto); true
            } catch (e2: Exception) { false }
        }
    }

    fun copy(ctx: Context, body: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE)
            as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(SUBJECT, body))
        Toast.makeText(ctx, "Report copy ho gayi 📋", Toast.LENGTH_SHORT).show()
    }

    fun share(ctx: Context, body: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, SUBJECT)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ctx.startActivity(Intent.createChooser(send, "Report bhejo")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { copy(ctx, body) }
    }

    const val TELL_USER =
        "Report tayyar hai, Send daba do, Muse parh kar naya version " +
            "de dega. (Bina tumhare tap ke email khud nahi ja sakti — " +
            "ye Android ki pabandi hai.)"
}
