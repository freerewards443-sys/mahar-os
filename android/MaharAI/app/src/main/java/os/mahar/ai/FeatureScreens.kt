package os.mahar.ai

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Features hub: briefing, reminders, screenshot/scan, voice note,
 * kharcha diary, notification khulasa, backup — sab ek jagah.
 * Share se aayi tasveer/audio bhi yahin khulti hai.
 */
class FeaturesActivity : Activity() {

    private lateinit var p: Ui.Palette
    private lateinit var root: LinearLayout
    private var recorder: MediaRecorder? = null
    private var recordFile: File? = null
    private var recording = false

    companion object {
        private const val REQ_IMAGE = 101
        private const val REQ_SCAN = 102
        private const val REQ_AUDIO = 103
        private const val REQ_BACKUP_IMPORT = 104
        private const val REQ_BACKUP_EXPORT = 105
    }

    private var pendingExportJson: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(p.bg)
        root = Ui.col(this)
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 18),
            Ui.dp(this, 18), Ui.dp(this, 30))
        scroll.addView(root)
        setContentView(scroll)
        build()
        handleShareIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (::root.isInitialized) build()
    }

    private fun title(text: String) {
        root.addView(Ui.space(this, 18))
        root.addView(Ui.text(this, text, 18f, p.text, bold = true))
        root.addView(Ui.space(this, 8))
    }

    private fun card(): LinearLayout {
        val c = Ui.card(this, p)
        root.addView(c)
        return c
    }

    private fun btn(parent: LinearLayout, label: String,
                    primary: Boolean = false, action: () -> Unit) {
        val b = if (primary) Ui.primaryButton(this, p, label)
            else Ui.ghostButton(this, p, label)
        b.setOnClickListener { action() }
        parent.addView(b, Ui.lp())
        parent.addView(Ui.space(this, 8))
    }

    private fun build() {
        root.removeAllViews()
        root.addView(Ui.text(this, "✨ Features", 26f, p.text, bold = true))
        root.addView(Ui.text(this,
            "Har feature ka switch Settings → ⚙️ Features me hai. " +
                "OFF karo to feature bilkul band ho jata hai.",
            13f, p.muted))

        // ---- Briefing ----
        if (FeatureToggles.isOn(this, "briefing")) {
            title("🌅 Subah ki briefing")
            val c = card()
            c.addView(Ui.text(this,
                "Roz ${Briefing.hour(this)}:" +
                    "%02d".format(Briefing.minute(this)) +
                    " par mausam, namaz ke auqaat, reminders aur kal ki " +
                    "calls/notifications ka khulasa — bola bhi, likha bhi. " +
                    "Sheher: ${Briefing.city(this)}",
                14f, p.muted))
            c.addView(Ui.space(this, 10))
            btn(c, "▶ Abhi briefing sunao", primary = true) {
                toast("Briefing tayyar kar raha hoon…")
                Thread {
                    val text = Briefing.build(this)
                    runOnUiThread { showText("🌅 Briefing", text) }
                    Voice.speak(this, text, force = true)
                }.start()
            }
            btn(c, "🕐 Waqt badlo") {
                TimePickerDialog(this, { _, h, m ->
                    Briefing.setTime(this, h, m)
                    Briefing.schedule(this)
                    toast("Briefing roz $h:%02d par hogi".format(m))
                    build()
                }, Briefing.hour(this), Briefing.minute(this), false).show()
            }
            btn(c, "🏙️ Sheher chuno (${Briefing.city(this)})") {
                val names = Cities.LIST.map { it.first }.toTypedArray()
                AlertDialog.Builder(this).setTitle("Sheher chuno")
                    .setItems(names) { _, i ->
                        Briefing.setCity(this, names[i])
                        build()
                    }.show()
            }
        }

        // ---- Reminders ----
        if (FeatureToggles.isOn(this, "reminders")) {
            title("⏰ Reminders")
            val c = card()
            val list = Reminders.all(this)
                .filter { it.time >= System.currentTimeMillis() - 60000 }
            if (list.isEmpty()) {
                c.addView(Ui.text(this,
                    "Koi reminder nahi. Chat me bolo: \"kal 5 baje dawai " +
                        "ka reminder lagao\" — ya neeche se lagao.",
                    14f, p.muted))
                c.addView(Ui.space(this, 8))
            }
            for (r in list.take(10)) {
                val row = Ui.row(this)
                row.gravity = Gravity.CENTER_VERTICAL
                val whenText = SimpleDateFormat("d MMM, h:mm a",
                    Locale.ENGLISH).format(java.util.Date(r.time))
                row.addView(Ui.text(this, "• ${r.text}\n  $whenText" +
                    if (r.repeat != "none") " (${r.repeat})" else "",
                    14f, p.text),
                    Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val del = Ui.text(this, "🗑", 16f, p.danger)
                del.setPadding(Ui.dp(this, 10), Ui.dp(this, 6),
                    Ui.dp(this, 4), Ui.dp(this, 6))
                del.setOnClickListener {
                    Reminders.remove(this, r.id); build()
                }
                row.addView(del)
                c.addView(row)
                c.addView(Ui.space(this, 6))
            }
            btn(c, "➕ Naya reminder", primary = true) { addReminderDialog() }
        }

        // ---- Screenshot / Scan ----
        if (FeatureToggles.isOn(this, "screenshot_ocr")) {
            title("📸 Screenshot / Document samjho")
            val c = card()
            c.addView(Ui.text(this,
                "Screenshot ya document ki tasveer chuno — main parh kar " +
                    "samjha doon ga ke kya hai aur kya tap karna hai. " +
                    "Gemini key ho to tasveer asal me dekhta hoon, warna " +
                    "on-device OCR se text parhta hoon.",
                14f, p.muted))
            c.addView(Ui.space(this, 10))
            btn(c, "🖼️ Screenshot chuno", primary = true) {
                pickFile("image/*", REQ_IMAGE)
            }
            btn(c, "📄 Document scan karo (OCR + tarjuma)") {
                pickFile("image/*", REQ_SCAN)
            }
        }

        // ---- Voice notes ----
        if (FeatureToggles.isOn(this, "voice_notes")) {
            title("🎧 Voice notes")
            val c = card()
            c.addView(Ui.text(this,
                "Voice note sun kar transcript + khulasa (Groq ki free " +
                    "key se Whisper). Ya apni baat likho, main voice note " +
                    "bana kar share kar doon ga.",
                14f, p.muted))
            c.addView(Ui.space(this, 10))
            btn(c, if (recording) "⏹ Recording roko aur sunao"
                else "🎙️ Voice note record karo", primary = true) {
                if (recording) stopRecordingAndTranscribe()
                else startRecording()
            }
            btn(c, "📁 Audio file chuno") { pickFile("audio/*", REQ_AUDIO) }
            btn(c, "✍️ Text se voice note banao") { textToVoiceNoteDialog() }
        }

        // ---- Expenses ----
        if (FeatureToggles.isOn(this, "expense")) {
            title("💰 Kharcha diary")
            val c = card()
            c.addView(Ui.text(this, Expenses.monthReport(this), 14f, p.text))
            c.addView(Ui.space(this, 10))
            btn(c, "➕ Kharcha likho", primary = true) { addExpenseDialog() }
            val recent = Expenses.all(this).take(6)
            for (e in recent) {
                val row = Ui.row(this)
                row.addView(Ui.text(this,
                    "• Rs ${e.amount} — ${e.category} " +
                        SimpleDateFormat("d MMM", Locale.ENGLISH)
                            .format(java.util.Date(e.time)),
                    14f, p.muted),
                    Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val del = Ui.text(this, "🗑", 15f, p.danger)
                del.setOnClickListener { Expenses.remove(this, e.id); build() }
                row.addView(del)
                c.addView(row)
                c.addView(Ui.space(this, 4))
            }
            c.addView(Ui.text(this,
                "Chat me bhi bol sakte ho: \"kharcha 500 khana likho\"",
                12f, p.muted))
        }

        // ---- Notifications ----
        if (FeatureToggles.isOn(this, "notif_summary")) {
            title("🔔 Notification khulasa")
            val c = card()
            c.addView(Ui.text(this,
                "Sab notifications sirf is phone par rehti hain, kahin " +
                    "upload nahi hotin. Urgent (OTP/bank/alert) foran " +
                    "bata deta hoon.",
                14f, p.muted))
            c.addView(Ui.space(this, 10))
            btn(c, "▶ Aaj ka khulasa dekho", primary = true) {
                showText("🔔 Khulasa", NotifLog.digest(this))
            }
            btn(c, "⚙️ Notification permission do") {
                try {
                    startActivity(Intent(
                        Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (e: Exception) { toast("Settings nahi khuli") }
            }
        }

        // ---- Widget ----
        if (FeatureToggles.isOn(this, "widget")) {
            title("🧩 Home screen widget")
            val c = card()
            c.addView(Ui.text(this,
                "Home screen par khaali jagah der tak dabao → Widgets → " +
                    "Mahar AI chuno. Widget me mic, Call Mode ON/OFF aur " +
                    "reminder count milega.",
                14f, p.muted))
        }

        // ---- Wake word ----
        if (FeatureToggles.isOn(this, "wake_word")) {
            title("🗣️ Wake word \"Mahar\"")
            val c = card()
            c.addView(Ui.text(this,
                "ON hai — \"Mahar\" kaho, main jag jaunga. Sach: battery " +
                    "zyada lagti hai aur kabhi miss bhi ho sakta hai. " +
                    "Band karna ho to Settings → Features.",
                14f, p.muted))
        }

        // ---- Backup ----
        title("💾 Backup / Restore")
        val c = card()
        c.addView(Ui.text(this,
            "Chats, memory, reminders aur kharchay aik file me. API keys " +
                "kabhi plain nahi jatin — password do to encrypted shamil " +
                "hongi, warna shamil hi nahi hongi.",
            14f, p.muted))
        c.addView(Ui.space(this, 10))
        btn(c, "⬇ Backup banao", primary = true) { exportBackupDialog() }
        btn(c, "⬆ Backup restore karo") {
            pickFile("*/*", REQ_BACKUP_IMPORT)
        }
    }

    private fun toast(msg: String) =
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun showText(title: String, text: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(text)
            .setPositiveButton("Theek hai", null)
            .setNeutralButton("🔊 Sunao") { _, _ ->
                Voice.speak(this, text, force = true)
            }.show()
    }

    private fun pickFile(mime: String, request: Int) {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime)
            startActivityForResult(intent, request)
        } catch (e: Exception) { toast("File picker nahi khula") }
    }

    private fun addReminderDialog() {
        val input = EditText(this)
        input.hint = "Kya yaad dilaoon? (masalan: dawai leni hai)"
        AlertDialog.Builder(this).setTitle("⏰ Naya reminder")
            .setView(input)
            .setPositiveButton("Waqt chuno") { _, _ ->
                val text = input.text.toString().ifBlank { "Reminder" }
                val cal = Calendar.getInstance()
                TimePickerDialog(this, { _, h, m ->
                    val whenCal = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, h)
                        set(Calendar.MINUTE, m)
                        set(Calendar.SECOND, 0)
                        if (timeInMillis <= System.currentTimeMillis())
                            add(Calendar.DAY_OF_YEAR, 1)
                    }
                    val repeats = arrayOf("Sirf aik dafa", "Rozana",
                        "Har haftay")
                    AlertDialog.Builder(this).setTitle("Dobara?")
                        .setItems(repeats) { _, i ->
                            val repeat = when (i) {
                                1 -> "daily"; 2 -> "weekly"; else -> "none"
                            }
                            Reminders.add(this, text, whenCal.timeInMillis,
                                repeat)
                            toast("Reminder lag gaya ⏰")
                            build()
                        }.show()
                }, cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE), false).show()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun addExpenseDialog() {
        val layout = Ui.col(this)
        val amount = EditText(this)
        amount.hint = "Raqam (Rs)"
        amount.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        val note = EditText(this)
        note.hint = "Note (masalan: petrol)"
        layout.addView(amount)
        layout.addView(note)
        AlertDialog.Builder(this).setTitle("💰 Kharcha likho")
            .setView(layout)
            .setPositiveButton("Category chuno") { _, _ ->
                val value = amount.text.toString().toIntOrNull() ?: 0
                if (value <= 0) { toast("Raqam sahi likho"); return@setPositiveButton }
                val cats = Expenses.CATEGORIES.toTypedArray()
                AlertDialog.Builder(this).setTitle("Category")
                    .setItems(cats) { _, i ->
                        Expenses.add(this, value, cats[i],
                            note.text.toString())
                        toast("Kharcha likh liya 💰")
                        build()
                    }.show()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun startRecording() {
        try {
            recordFile = File(cacheDir,
                "voice_note_${System.currentTimeMillis()}.m4a")
            recorder = if (Build.VERSION.SDK_INT >= 31)
                MediaRecorder(this) else @Suppress("DEPRECATION")
                MediaRecorder()
            recorder?.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(recordFile!!.absolutePath)
                prepare()
                start()
            }
            recording = true
            toast("🎙️ Recording… dobara dabao to rukegi")
            build()
        } catch (e: Exception) {
            toast("Recording nahi shuru hui — mic permission check karo")
        }
    }

    private fun stopRecordingAndTranscribe() {
        recording = false
        try { recorder?.stop() } catch (e: Exception) { }
        try { recorder?.release() } catch (e: Exception) { }
        recorder = null
        val file = recordFile
        build()
        if (file == null || !file.exists()) { toast("Recording khaali hai"); return }
        toast("Voice note sun raha hoon…")
        Thread {
            val transcript = Attachments.transcribe(this, file)
            runOnUiThread {
                if (transcript.isNullOrBlank()) {
                    showText("🎧 Voice note",
                        "Sun nahi saka. Voice note samajhne ke liye Groq " +
                            "ki FREE key chahiye (console.groq.com/keys) — " +
                            "Settings me lagao, phir chalega.")
                } else {
                    summarizeAndShow("🎧 Voice note", transcript)
                }
            }
        }.start()
    }

    private fun summarizeAndShow(title: String, transcript: String) {
        toast("Khulasa bana raha hoon…")
        Thread {
            val summary = try {
                AiEngine.chat(this,
                    "Roman Urdu me chhota khulasa do: ahem baatein, " +
                        "kaam/waaday, tareekh/waqt agar hon.",
                    listOf(AiEngine.Turn("user", transcript.take(8000))),
                    fast = true)
            } catch (e: Exception) { "" }
            runOnUiThread {
                showText(title, "Transcript:\n$transcript" +
                    if (summary.isNotBlank()) "\n\nKhulasa:\n$summary" else "")
            }
        }.start()
    }

    private fun textToVoiceNoteDialog() {
        val input = EditText(this)
        input.hint = "Jo bolwana hai wo likho…"
        input.minLines = 3
        AlertDialog.Builder(this).setTitle("✍️ Text se voice note")
            .setView(input)
            .setPositiveButton("Voice note banao") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isBlank()) return@setPositiveButton
                makeVoiceNoteFile(text)
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun makeVoiceNoteFile(text: String) {
        toast("Voice note ban raha hai…")
        Thread {
            try {
                val outFile = File(cacheDir, "mahar_voice_note.wav")
                val latch = java.util.concurrent.CountDownLatch(1)
                var tts: TextToSpeech? = null
                tts = TextToSpeech(applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        tts?.language = java.util.Locale("ur", "PK")
                        val params = Bundle()
                        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID,
                            "vn")
                        tts?.synthesizeToFile(SpeechText.prepare(text),
                            params, outFile, "vn")
                    }
                    latch.countDown()
                }
                latch.await(5, java.util.concurrent.TimeUnit.SECONDS)
                Thread.sleep(2500)
                runOnUiThread {
                    if (outFile.exists() && outFile.length() > 1000) {
                        val uri = FileProvider.getUriForFile(this,
                            packageName + ".files", outFile)
                        val share = Intent(Intent.ACTION_SEND)
                            .setType("audio/wav")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        startActivity(Intent.createChooser(share,
                            "Voice note kis ko bhejoon?"))
                    } else toast("Voice note nahi ban saka — dobara try karo")
                }
            } catch (e: Exception) {
                runOnUiThread { toast("Voice note nahi ban saka") }
            }
        }.start()
    }

    private fun exportBackupDialog() {
        val input = EditText(this)
        input.hint = "Password (khaali chhoro to keys shamil nahi hongi)"
        input.inputType = android.text.InputType.TYPE_CLASS_TEXT or
            android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        AlertDialog.Builder(this).setTitle("💾 Backup")
            .setMessage("Password do ge to API keys encrypted shamil " +
                "hongi. Password bhool gaye to keys wapas nahi aayengi.")
            .setView(input)
            .setPositiveButton("Backup banao") { _, _ ->
                val password = input.text.toString().ifBlank { null }
                pendingExportJson = Backup.exportJson(this, password)
                try {
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, "mahar-ai-backup.json")
                    startActivityForResult(intent, REQ_BACKUP_EXPORT)
                } catch (e: Exception) { toast("Save nahi khula") }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val uri: Uri? = if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        if (uri == null) return
        val att = Attachments.describe(this, uri)
        analyzeAttachment(att, "")
    }

    private fun analyzeAttachment(att: Attachments.Att, question: String) {
        toast("Dekh/parh raha hoon…")
        Thread {
            val answer = Attachments.analyze(this, listOf(att), question) { }
            runOnUiThread { showText(
                Attachments.icon(att.mime) + " " + att.name, answer) }
        }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int,
                                  data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_IMAGE -> analyzeAttachment(Attachments.describe(this, uri),
                "Ye screenshot hai. Roman Urdu me samjhao kya dikh raha " +
                    "hai aur mujhe kya tap karna chahiye.")
            REQ_SCAN -> analyzeAttachment(Attachments.describe(this, uri),
                "Ye document hai. Text parho, Roman Urdu me khulasa aur " +
                    "tarjuma do, ahem tareekh/raqam alag batao.")
            REQ_AUDIO -> analyzeAttachment(Attachments.describe(this, uri),
                "Is voice note ka transcript aur khulasa do.")
            REQ_BACKUP_EXPORT -> {
                try {
                    contentResolver.openOutputStream(uri)?.use {
                        it.write(pendingExportJson.toByteArray(Charsets.UTF_8))
                    }
                    toast("Backup save ho gaya 💾")
                } catch (e: Exception) { toast("Backup save nahi hua") }
            }
            REQ_BACKUP_IMPORT -> {
                val raw = try {
                    contentResolver.openInputStream(uri)?.bufferedReader()
                        ?.readText() ?: ""
                } catch (e: Exception) { "" }
                if (raw.isBlank()) { toast("File khaali hai"); return }
                val input = EditText(this)
                input.hint = "Password (agar backup me keys encrypted hain)"
                input.inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                AlertDialog.Builder(this).setTitle("⬆ Restore")
                    .setView(input)
                    .setPositiveButton("Restore karo") { _, _ ->
                        val result = try {
                            Backup.importJson(this, raw,
                                input.text.toString().ifBlank { null })
                        } catch (e: Exception) {
                            "Restore nahi hua — file check karo."
                        }
                        showText("💾 Backup", result)
                        build()
                    }
                    .setNegativeButton("Cancel", null).show()
            }
        }
    }
}
