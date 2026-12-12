package os.mahar.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Muse (PC assistant) <-> Mahar AI file bridge.
 * Koi server nahi — asal free rasta: share-sheet import, maharai://import
 * deep-link download, Files inbox, aur chat export/share-out.
 */
object FileBridge {

    const val MAX_BYTES = 25L * 1024 * 1024

    fun inboxDir(ctx: Context): File =
        File(ctx.filesDir, "inbox").apply { mkdirs() }

    fun listFiles(ctx: Context): List<File> =
        (inboxDir(ctx).listFiles()?.toList() ?: emptyList())
            .filter { it.isFile }
            .sortedByDescending { it.lastModified() }

    private fun safeName(raw: String?): String {
        val base = (raw ?: "file").substringAfterLast('/')
            .replace(Regex("[^A-Za-z0-9._\\- ]"), "_").trim()
        return base.ifBlank { "file" }.take(90)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (f.exists()) { f = File(dir, "$stem ($i)$ext"); i++ }
        return f
    }

    /** Dusri app se share ki gayi file inbox me copy karo. Background thread. */
    fun importUri(ctx: Context, uri: Uri): File? {
        return try {
            var name: String? = null
            try {
                ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) name = c.getString(idx)
                }
            } catch (e: Exception) { }
            if (name.isNullOrBlank()) name = uri.lastPathSegment
            val out = uniqueFile(inboxDir(ctx), safeName(name))
            val input = ctx.contentResolver.openInputStream(uri) ?: return null
            input.use { ins ->
                out.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_BYTES) {
                            out.delete()
                            throw IllegalStateException("File 25MB se bari hai")
                        }
                        os.write(buf, 0, n)
                    }
                }
            }
            out
        } catch (e: Exception) { null }
    }

    /** Share kiya gaya text aik .txt file ban kar inbox me. */
    fun importText(ctx: Context, text: String, title: String? = null): File? {
        return try {
            val name = safeName((title ?: "shared-text").take(40)) + ".txt"
            val out = uniqueFile(inboxDir(ctx), name)
            out.writeText(text.take(2_000_000))
            out
        } catch (e: Exception) { null }
    }

    /**
     * maharai://import?url=https://... — sirf https, size cap ke saath
     * download kar ke inbox me. Background thread se call karo.
     */
    fun downloadToInbox(ctx: Context, url: String): File? {
        if (!url.startsWith("https://")) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 20000
            conn.readTimeout = 60000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "MaharAI/1.3")
            if (conn.responseCode !in 200..299) return null
            val len = conn.contentLengthLong
            if (len > MAX_BYTES) return null
            var name = url.substringBefore('?').substringAfterLast('/')
            if (name.isBlank() || !name.contains('.')) {
                val cd = conn.getHeaderField("Content-Disposition") ?: ""
                val m = Regex("filename=\"?([^\";]+)\"?").find(cd)
                name = m?.groupValues?.get(1) ?: "downloaded-file"
            }
            val out = uniqueFile(inboxDir(ctx), safeName(name))
            conn.inputStream.use { ins ->
                out.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_BYTES) {
                            out.delete()
                            throw IllegalStateException("File 25MB se bari hai")
                        }
                        os.write(buf, 0, n)
                    }
                }
            }
            out
        } catch (e: Exception) { null } finally { conn?.disconnect() }
    }

    fun mimeOf(file: File): String = when (file.extension.lowercase()) {
        "txt", "md", "log" -> "text/plain"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "pdf" -> "application/pdf"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "csv" -> "text/csv"
        "json" -> "application/json"
        "mp3" -> "audio/mpeg"
        "mp4" -> "video/mp4"
        "zip" -> "application/zip"
        "apk" -> "application/vnd.android.package-archive"
        else -> "application/octet-stream"
    }

    fun isTextFile(file: File): Boolean =
        file.extension.lowercase() in setOf(
            "txt", "md", "log", "csv", "json", "xml", "html", "kt", "java",
            "py", "js", "ts", "css", "yml", "yaml", "ini", "sh")

    fun isImageFile(file: File): Boolean =
        file.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif")

    /** Chat me attach karne ke liye text (cap ke saath). */
    fun readTextForChat(file: File): String? {
        if (!isTextFile(file)) return null
        return try {
            val raw = file.readText()
            if (raw.length > 12000) raw.take(12000) +
                "\n…[file lambi hai, pehle 12000 harf liye gaye]" else raw
        } catch (e: Exception) { null }
    }

    private fun uriFor(ctx: Context, file: File): Uri =
        FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)

    /** File dusri app me kholo. */
    fun openFile(ctx: Context, file: File): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uriFor(ctx, file), mimeOf(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(intent, "Kis app me kholoon?"))
            true
        } catch (e: Exception) { false }
    }

    /** File share karo (Muse ko bhejne ke liye bhi yahi rasta hai). */
    fun shareFile(ctx: Context, file: File, chooserTitle: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeOf(file)
                putExtra(Intent.EXTRA_STREAM, uriFor(ctx, file))
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(intent, chooserTitle))
            true
        } catch (e: Exception) { false }
    }

    /** Poori chat .md file bana kar share karo — "Muse ko bhejo". */
    fun exportChat(ctx: Context, chat: Prefs.Chat): File? {
        return try {
            val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
            val name = safeName(chat.title.take(40).ifBlank { "mahar-ai-chat" }) + ".md"
            val out = File(dir, name)
            val sb = StringBuilder()
            sb.append("# ").append(chat.title).append("\n\n")
            sb.append("_Mahar AI se export ki gayi chat_\n\n")
            for (m in chat.msgs) {
                when (m.role) {
                    "user" -> sb.append("**User:** ").append(m.text).append("\n\n")
                    "ai" -> sb.append("**Mahar AI:** ").append(m.text).append("\n\n")
                }
            }
            out.writeText(sb.toString())
            out
        } catch (e: Exception) { null }
    }
}
