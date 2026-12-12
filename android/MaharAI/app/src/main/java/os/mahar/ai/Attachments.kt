package os.mahar.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Multimodal attachments: tasveer/screenshot/video/document/audio.
 * Tasveer vision provider ko jati hai (Gemini / OpenRouter free vision),
 * video ke frames + audio transcript, document ka text/OCR.
 * Privacy: file sirf user ke apne provider ko jati hai, kahin aur nahi.
 */
object Attachments {

    data class Att(val uri: Uri, val name: String, val mime: String)

    fun describe(ctx: Context, uri: Uri): Att {
        var name = "file"
        var mime = ctx.contentResolver.getType(uri) ?: ""
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0) name = c.getString(i) ?: name
                }
            }
        } catch (e: Exception) { }
        if (mime.isBlank()) mime = when (name.substringAfterLast('.', "")
            .lowercase()) {
            "jpg", "jpeg", "png", "webp" -> "image/jpeg"
            "mp4", "mkv", "mov" -> "video/mp4"
            "mp3", "m4a", "wav", "ogg", "opus" -> "audio/mpeg"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            "docx" -> "application/vnd.openxmlformats-officedocument." +
                "wordprocessingml.document"
            else -> "application/octet-stream"
        }
        return Att(uri, name, mime)
    }

    fun icon(mime: String): String = when {
        mime.startsWith("image") -> "🖼️"
        mime.startsWith("video") -> "🎬"
        mime.startsWith("audio") -> "🎧"
        mime.contains("pdf") -> "📕"
        else -> "📄"
    }

    /** Files inbox me copy save karo. */
    fun saveToInbox(ctx: Context, att: Att): File? = try {
        val dir = File(ctx.filesDir, "inbox").apply { mkdirs() }
        val out = File(dir, System.currentTimeMillis().toString() + "_" +
            att.name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        ctx.contentResolver.openInputStream(att.uri)?.use { input ->
            FileOutputStream(out).use { input.copyTo(it) }
        }
        if (out.length() > 0) out else null
    } catch (e: Exception) { null }

    private fun readBytes(ctx: Context, uri: Uri, cap: Int = 25_000_000): ByteArray? =
        try {
            ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?.takeIf { it.size <= cap }
        } catch (e: Exception) { null }

    /** Bitmap chhota + JPEG base64 (vision ke liye halka). */
    fun bitmapBase64(bmp: Bitmap): String {
        val maxSide = 1024
        val scale = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height))
        val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp,
            (bmp.width * scale).toInt().coerceAtLeast(1),
            (bmp.height * scale).toInt().coerceAtLeast(1), true) else bmp
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun imageBitmap(ctx: Context, uri: Uri): Bitmap? = try {
        ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        }
    } catch (e: Exception) { null }

    /** ML Kit OCR (on-device, free). Latin/Roman/English text best. */
    fun ocr(bitmap: Bitmap): String = try {
        val recognizer = TextRecognition.getClient(
            TextRecognizerOptions.DEFAULT_OPTIONS)
        val result = Tasks.await(recognizer.process(
            InputImage.fromBitmap(bitmap, 0)))
        result.text.trim()
    } catch (e: Exception) { "" }

    /** Document se text: TXT/DOCX seedha, PDF pages render + OCR. */
    fun documentText(ctx: Context, att: Att): String {
        val lower = att.name.lowercase()
        return when {
            att.mime.startsWith("text") || lower.endsWith(".txt") ||
                lower.endsWith(".md") || lower.endsWith(".csv") ->
                readBytes(ctx, att.uri, 2_000_000)
                    ?.toString(Charsets.UTF_8)?.take(12000) ?: ""
            lower.endsWith(".docx") -> docxText(ctx, att.uri)
            att.mime.contains("pdf") || lower.endsWith(".pdf") ->
                pdfOcrText(ctx, att.uri)
            else -> ""
        }
    }

    private fun docxText(ctx: Context, uri: Uri): String { return try {
        val bytes = readBytes(ctx, uri, 10_000_000) ?: return ""
        var xml = ""
        ZipInputStream(bytes.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    xml = zip.readBytes().toString(Charsets.UTF_8)
                    break
                }
                entry = zip.nextEntry
            }
        }
        xml.replace(Regex("<w:p[ >]"), "\n<w:p ")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&").replace("&lt;", "<")
            .replace("&gt;", ">").trim().take(12000)
    } catch (e: Exception) { "" } }

    private fun pdfOcrText(ctx: Context, uri: Uri): String { return try {
        val fd: ParcelFileDescriptor =
            ctx.contentResolver.openFileDescriptor(uri, "r") ?: return ""
        val renderer = PdfRenderer(fd)
        val sb = StringBuilder()
        val pages = minOf(renderer.pageCount, 5)
        for (i in 0 until pages) {
            val page = renderer.openPage(i)
            val bmp = Bitmap.createBitmap(
                minOf(page.width * 2, 1600), minOf(page.height * 2, 2200),
                Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            val text = ocr(bmp)
            if (text.isNotBlank()) sb.append("\n--- Page ${i + 1} ---\n").append(text)
        }
        renderer.close()
        fd.close()
        sb.toString().trim().take(12000)
    } catch (e: Exception) { "" } }

    /** Video ke frames (barabar waqfon par). */
    fun videoFrames(ctx: Context, uri: Uri, count: Int = 4): List<Bitmap> {
        val out = mutableListOf<Bitmap>()
        try {
            val r = MediaMetadataRetriever()
            r.setDataSource(ctx, uri)
            val durMs = r.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            for (i in 0 until count) {
                val tUs = if (durMs > 0) durMs * 1000 * (i + 1) / (count + 1)
                    else 0L
                r.getFrameAtTime(tUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?.let { out.add(it) }
            }
            r.release()
        } catch (e: Exception) { }
        return out
    }

    /** Video se audio track nikaal kar m4a banao (transcription ke liye). */
    fun extractAudio(ctx: Context, uri: Uri): File? {
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        return try {
            val bytes = readBytes(ctx, uri) ?: return null
            val tmpVideo = File(ctx.cacheDir, "att_video.tmp")
            tmpVideo.writeBytes(bytes)
            extractor = MediaExtractor()
            extractor.setDataSource(tmpVideo.absolutePath)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)
                        ?.startsWith("audio/") == true) {
                    track = i; format = f; break
                }
            }
            if (track < 0 || format == null) return null
            extractor.selectTrack(track)
            val outFile = File(ctx.cacheDir, "att_audio.m4a")
            muxer = MediaMuxer(outFile.absolutePath,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outTrack = muxer.addTrack(format)
            muxer.start()
            val buffer = java.nio.ByteBuffer.allocate(256 * 1024)
            val info = android.media.MediaCodec.BufferInfo()
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = extractor.sampleTime
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(outTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
            outFile.takeIf { it.length() > 0 }
        } catch (e: Exception) { null } finally {
            try { muxer?.release() } catch (e: Exception) { }
            try { extractor?.release() } catch (e: Exception) { }
        }
    }

    /** Groq Whisper (free key) se audio transcript. */
    fun transcribe(ctx: Context, audio: File): String? {
        val key = Prefs.apiKey(ctx, "groq")
        if (key.isBlank() || !audio.exists()) return null
        return try {
            val boundary = "MaharBoundary" + System.currentTimeMillis()
            val conn = URL("https://api.groq.com/openai/v1/audio/transcriptions")
                .openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 20000
            conn.readTimeout = 120000
            conn.setRequestProperty("Authorization", "Bearer $key")
            conn.setRequestProperty("Content-Type",
                "multipart/form-data; boundary=$boundary")
            conn.outputStream.use { out ->
                fun field(name: String, value: String) {
                    out.write(("--$boundary\r\nContent-Disposition: " +
                        "form-data; name=\"$name\"\r\n\r\n$value\r\n")
                        .toByteArray())
                }
                field("model", "whisper-large-v3-turbo")
                out.write(("--$boundary\r\nContent-Disposition: form-data; " +
                    "name=\"file\"; filename=\"${audio.name}\"\r\n" +
                    "Content-Type: audio/mpeg\r\n\r\n").toByteArray())
                audio.inputStream().use { it.copyTo(out) }
                out.write("\r\n--$boundary--\r\n".toByteArray())
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().readText()
            JSONObject(body).optString("text").trim().ifBlank { null }
        } catch (e: Exception) { null }
    }

    fun transcribeUri(ctx: Context, uri: Uri): String? {
        val bytes = readBytes(ctx, uri) ?: return null
        val tmp = File(ctx.cacheDir, "att_voice.m4a")
        tmp.writeBytes(bytes)
        return transcribe(ctx, tmp)
    }

    /**
     * Vision jawab: Gemini key ho to Gemini multimodal, warna OpenRouter
     * free vision model. Dono na hon to null (caller OCR/message dega).
     */
    fun visionAnswer(ctx: Context, question: String,
                     imagesBase64: List<String>): String? {
        val geminiKey = Prefs.apiKey(ctx, "gemini")
        if (geminiKey.isNotBlank()) {
            try {
                val model = Prefs.model(ctx, "gemini")
                val parts = JSONArray()
                parts.put(JSONObject().put("text", question))
                for (img in imagesBase64.take(6)) {
                    parts.put(JSONObject().put("inlineData", JSONObject()
                        .put("mimeType", "image/jpeg").put("data", img)))
                }
                val body = JSONObject()
                    .put("contents", JSONArray().put(
                        JSONObject().put("role", "user").put("parts", parts)))
                    .put("generationConfig", JSONObject()
                        .put("maxOutputTokens", 1500))
                val conn = URL("https://generativelanguage.googleapis.com" +
                    "/v1beta/models/$model:generateContent")
                    .openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 20000
                conn.readTimeout = 90000
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("x-goog-api-key", geminiKey)
                conn.outputStream.use {
                    it.write(body.toString().toByteArray(Charsets.UTF_8))
                }
                if (conn.responseCode in 200..299) {
                    val resp = JSONObject(
                        conn.inputStream.bufferedReader().readText())
                    val text = resp.optJSONArray("candidates")
                        ?.optJSONObject(0)?.optJSONObject("content")
                        ?.optJSONArray("parts")?.optJSONObject(0)
                        ?.optString("text")?.trim()
                    if (!text.isNullOrBlank()) return text
                }
            } catch (e: Exception) { }
        }
        val orKey = Prefs.apiKey(ctx, "openrouter")
        if (orKey.isNotBlank()) {
            try {
                val content = JSONArray()
                content.put(JSONObject().put("type", "text")
                    .put("text", question))
                for (img in imagesBase64.take(6)) {
                    content.put(JSONObject().put("type", "image_url")
                        .put("image_url", JSONObject().put("url",
                            "data:image/jpeg;base64,$img")))
                }
                val body = JSONObject()
                    .put("model", "google/gemini-2.0-flash-exp:free")
                    .put("messages", JSONArray().put(JSONObject()
                        .put("role", "user").put("content", content)))
                val conn = URL("https://openrouter.ai/api/v1/chat/completions")
                    .openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 20000
                conn.readTimeout = 90000
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("Authorization", "Bearer $orKey")
                conn.outputStream.use {
                    it.write(body.toString().toByteArray(Charsets.UTF_8))
                }
                if (conn.responseCode in 200..299) {
                    val resp = JSONObject(
                        conn.inputStream.bufferedReader().readText())
                    val text = resp.optJSONArray("choices")
                        ?.optJSONObject(0)?.optJSONObject("message")
                        ?.optString("content")?.trim()
                    if (!text.isNullOrBlank()) return text
                }
            } catch (e: Exception) { }
        }
        return null
    }

    /**
     * Sab attachments mila kar jawab. Background thread se call karo.
     * Sawal khaali ho to khud samjha do.
     */
    fun analyze(ctx: Context, atts: List<Att>, question: String,
                onStep: (String) -> Unit): String {
        val q = question.ifBlank {
            "In attachments ko gaur se dekho/parho aur Roman Urdu me " +
                "samjhao: kya hai, ahem baatein kya hain, aur agar screen " +
                "hai to mujhe kya tap karna chahiye."
        }
        val images = mutableListOf<String>()
        val texts = StringBuilder()
        var ocrFallback = ""
        for (att in atts) {
            saveToInbox(ctx, att)
            when {
                att.mime.startsWith("image") -> {
                    onStep("🖼️ Tasveer dekh raha hoon: ${att.name}")
                    val bmp = imageBitmap(ctx, att.uri)
                    if (bmp != null) {
                        images.add(bitmapBase64(bmp))
                        val ocrText = ocr(bmp)
                        if (ocrText.isNotBlank())
                            ocrFallback += "\n[${att.name} OCR]\n" + ocrText
                    }
                }
                att.mime.startsWith("video") -> {
                    onStep("🎬 Video ke frames nikaal raha hoon…")
                    for (frame in videoFrames(ctx, att.uri)) {
                        images.add(bitmapBase64(frame))
                    }
                    onStep("🎧 Video ki awaaz sun raha hoon…")
                    val audio = extractAudio(ctx, att.uri)
                    val transcript = audio?.let { transcribe(ctx, it) }
                    if (!transcript.isNullOrBlank()) {
                        texts.append("\n[Video transcript: ${att.name}]\n")
                            .append(transcript.take(6000))
                    } else {
                        texts.append("\n[Video ${att.name}: audio transcript " +
                            "nahi mila — Groq ki free key lagi ho to awaaz " +
                            "bhi sun sakta hoon.]\n")
                    }
                }
                att.mime.startsWith("audio") -> {
                    onStep("🎧 Voice note sun raha hoon…")
                    val transcript = transcribeUri(ctx, att.uri)
                    if (!transcript.isNullOrBlank()) {
                        texts.append("\n[Voice note transcript: ${att.name}]\n")
                            .append(transcript.take(6000))
                    } else {
                        return "🎧 Ye voice note main abhi sun nahi sakta — " +
                            "awaaz samajhne ke liye Groq ki FREE key chahiye " +
                            "(console.groq.com/keys se bana kar Settings me " +
                            "lagao). Key lagte hi voice notes sun kar khulasa " +
                            "de doon ga."
                    }
                }
                else -> {
                    onStep("📄 Document parh raha hoon: ${att.name}")
                    val docText = documentText(ctx, att)
                    if (docText.isNotBlank()) {
                        texts.append("\n[Document: ${att.name}]\n")
                            .append(docText)
                    } else {
                        texts.append("\n[Document ${att.name} parha nahi " +
                            "ja saka — PDF/TXT/DOCX bhejo.]\n")
                    }
                }
            }
        }
        val fullQuestion = q + if (texts.isNotBlank())
            "\n\nAttachment se mila text:\n" + texts.toString() else ""
        if (images.isNotEmpty()) {
            onStep("👁️ Vision model se dekh raha hoon…")
            val vision = visionAnswer(ctx, fullQuestion, images)
            if (vision != null) return vision
            // Vision key nahi — OCR + LLM, saaf message ke saath
            val note = "👁️ Sach ye hai: tasveer asal me dekhne ke liye " +
                "Gemini ki FREE key chahiye (aistudio.google.com/apikey) " +
                "ya OpenRouter key. Abhi main tasveer ka likha hua text " +
                "(OCR) parh kar bata raha hoon.\n\n"
            if (ocrFallback.isBlank() && texts.isBlank()) return note +
                "Tasveer me parhne layak text bhi nahi mila. Gemini key " +
                "laga do, phir main tasveer ko asal me dekh sakoon ga."
            return note + llmAnswer(ctx, fullQuestion +
                "\n\nTasveer ka OCR text:\n" + ocrFallback)
        }
        return llmAnswer(ctx, fullQuestion)
    }

    private fun llmAnswer(ctx: Context, prompt: String): String = try {
        AiEngine.chat(ctx,
            "Tum Mahar AI ho. Roman Urdu me saaf, mukammal jawab do. " +
                "Attachment ki maloomat par mabni jawab do, andaza mat lagao.",
            listOf(AiEngine.Turn("user", prompt)))
    } catch (e: Exception) {
        "Jawab nahi ban saka: ${e.message ?: "masla ho gaya"}. " +
            "API key aur internet check karo."
    }
}
