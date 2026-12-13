package os.mahar.ai

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.ImageView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Files inbox — Muse <-> Mahar AI bridge ki files yahan rehti hain.
 * Koi bhi app se "Share > Mahar AI" karo, ya Muse ka bheja hua
 * maharai://import link kholo, file yahan aa jayegi.
 */
class FilesActivity : Activity() {
    private lateinit var p: Ui.Palette
    private lateinit var listBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        Ui.applyWindow(this, p)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        if (::listBox.isInitialized) renderList()
    }

    private fun buildUi() {
        val root = Ui.col(this)
        root.setBackgroundColor(p.bg)
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16))

        val header = Ui.row(this)
        val back = Ui.text(this, "←", 24f, p.text, bold = true)
        back.setPadding(0, 0, Ui.dp(this, 14), 0)
        back.setOnClickListener { finish() }
        header.addView(back)
        header.addView(Ui.text(this, "📁 Files inbox", 22f, p.text, bold = true))
        root.addView(header)
        root.addView(Ui.space(this, 10))

        val info = Ui.text(this,
            "Muse aur Mahar AI ke darmiyan file bhejne ka rasta:\n" +
            "• Muse tumhein aik link bhejega — tap karte hi file yahan aa jayegi.\n" +
            "• Kisi bhi app se Share > Mahar AI karo, file/text yahan save ho jayega.\n" +
            "• File par tap karo: kholo, chat me lagao, share karo ya delete karo.\n" +
            "• Chat Muse ko wapas bhejni ho to chat screen par ☰ > " +
            "\"Muse ko bhejo\" dabao.",
            14f, p.muted)
        info.background = Ui.rounded(p.surface, 16f, this, p.border, 1)
        info.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
        root.addView(info)
        root.addView(Ui.space(this, 14))

        val scroll = ScrollView(this)
        listBox = Ui.col(this)
        scroll.addView(listBox)
        root.addView(scroll, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        renderList()
    }

    private fun sizeLabel(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
    }

    private fun iconFor(file: File): String = when {
        FileBridge.isImageFile(file) -> "🖼️"
        file.extension.lowercase() == "pdf" -> "📕"
        FileBridge.isTextFile(file) -> "📄"
        file.extension.lowercase() in setOf("mp3", "wav", "ogg") -> "🎵"
        file.extension.lowercase() in setOf("mp4", "mkv", "webm") -> "🎬"
        file.extension.lowercase() == "apk" -> "📱"
        else -> "📦"
    }

    private fun renderList() {
        listBox.removeAllViews()
        renderGalleryFolder()
        val files = FileBridge.listFiles(this)
        if (files.isEmpty()) {
            val empty = Ui.text(this,
                "Abhi koi file nahi hai.\n\nMuse ka bheja link kholo, ya kisi app " +
                "se Share > Mahar AI kar ke pehli file lao.",
                15f, p.muted)
            empty.gravity = Gravity.CENTER
            empty.setPadding(Ui.dp(this, 16), Ui.dp(this, 40), Ui.dp(this, 16), 0)
            listBox.addView(empty)
            return
        }
        val dateFmt = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH)
        for (file in files) {
            val row = Ui.row(this)
            row.background = Ui.rounded(p.surface, 16f, this, p.border, 1)
            row.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
            row.addView(Ui.text(this, iconFor(file), 26f, p.text))
            val col = Ui.col(this)
            val name = Ui.text(this, file.name, 16f, p.text, bold = true)
            name.maxLines = 2
            col.addView(name)
            col.addView(Ui.text(this,
                sizeLabel(file.length()) + " • " + dateFmt.format(Date(file.lastModified())),
                13f, p.muted))
            val clp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            clp.leftMargin = Ui.dp(this, 12)
            row.addView(col, clp)
            row.setOnClickListener { showFileMenu(file) }
            val rlp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            rlp.bottomMargin = Ui.dp(this, 10)
            listBox.addView(row, rlp)
        }
    }

    /** Gallery ka "Mahar AI" folder — upload wali videos yahan se uthti hain. */
    private fun renderGalleryFolder() {
        val title = Ui.text(this, "🎬 Gallery folder: Mahar AI", 17f, p.text,
            bold = true)
        listBox.addView(title)
        listBox.addView(Ui.space(this, 6))
        val info = Ui.text(this,
            "Apni video gallery ke \"Mahar AI\" folder (Movies/Mahar AI) me " +
            "daalo — main wahan se utha kar YouTube waghera par upload kar " +
            "doon ga. \"YouTube par video upload karo\" kaho ge to sab se " +
            "nayi video khud uthaoon ga, poochhoon ga nahi.\n" +
            "🔒 Main sirf Mahar AI folder dekh sakta hoon, baqi gallery/files " +
            "nahi.",
            13f, p.muted)
        info.background = Ui.rounded(p.surface, 16f, this, p.border, 1)
        info.setPadding(Ui.dp(this, 14), Ui.dp(this, 12),
            Ui.dp(this, 14), Ui.dp(this, 12))
        listBox.addView(info)
        listBox.addView(Ui.space(this, 10))

        val createBtn = Ui.ghostButton(this, p, "📂 Mahar AI folder banao / check karo")
        createBtn.setOnClickListener {
            val ok = GalleryFolder.ensureFolder(this)
            Toast.makeText(this,
                if (ok) "Folder tayyar hai — gallery me \"Mahar AI\" album dekho."
                else "Folder nahi ban saka. Dobara try karo.",
                Toast.LENGTH_LONG).show()
            renderList()
        }
        listBox.addView(createBtn, Ui.lp())
        listBox.addView(Ui.space(this, 10))

        if (!GalleryFolder.hasFolderAccess(this)) {
            val permBtn = Ui.ghostButton(this, p,
                "🔐 Sirf Mahar AI folder ki ijazat do")
            permBtn.setOnClickListener {
                try {
                    startActivityForResult(
                        GalleryFolder.folderPickerIntent(), 78)
                } catch (e: Exception) {
                    Toast.makeText(this, "Folder chunne ki screen nahi khuli.",
                        Toast.LENGTH_LONG).show()
                }
            }
            listBox.addView(permBtn, Ui.lp())
            listBox.addView(Ui.space(this, 6))
            listBox.addView(Ui.text(this,
                "Button dabao, phir \"Mahar AI\" folder chuno aur " +
                "\"Use this folder\" / Allow dabao. Ijazat SIRF is folder " +
                "ki milegi — main sirf Mahar AI folder dekh sakta hoon, " +
                "baqi gallery/files nahi.",
                12f, p.muted))
            listBox.addView(Ui.space(this, 14))
            return
        }

        val videos = GalleryFolder.listVideos(this)
        if (videos.isEmpty()) {
            listBox.addView(Ui.text(this,
                "Folder khaali hai. Gallery/Files se apni video " +
                "Movies/Mahar AI folder me move/copy kar do.",
                14f, p.muted))
        } else {
            val dateFmt = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH)
            for (video in videos) {
                val row = Ui.row(this)
                row.background = Ui.rounded(p.surface, 16f, this, p.border, 1)
                row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                    Ui.dp(this, 14), Ui.dp(this, 10))
                val thumb = ImageView(this)
                thumb.scaleType = ImageView.ScaleType.CENTER_CROP
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        val bmp = contentResolver.loadThumbnail(video.uri,
                            android.util.Size(160, 120), null)
                        thumb.setImageBitmap(bmp)
                    }
                } catch (e: Exception) { }
                row.addView(thumb, LinearLayout.LayoutParams(
                    Ui.dp(this, 72), Ui.dp(this, 54)))
                val col = Ui.col(this)
                val name = Ui.text(this, video.name, 15f, p.text, bold = true)
                name.maxLines = 2
                col.addView(name)
                val dur = if (video.durationMs > 0)
                    " • " + (video.durationMs / 1000) + " sec" else ""
                col.addView(Ui.text(this,
                    sizeLabel(video.size) + dur + " • " +
                        dateFmt.format(java.util.Date(video.dateAdded * 1000)),
                    12f, p.muted))
                val clp = Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                clp.leftMargin = Ui.dp(this, 12)
                row.addView(col, clp)
                row.setOnClickListener {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "video/*"
                        putExtra(Intent.EXTRA_STREAM, video.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(share,
                        "Video kis app me bhejoon?"))
                }
                val rlp = Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT)
                rlp.bottomMargin = Ui.dp(this, 10)
                listBox.addView(row, rlp)
            }
        }
        listBox.addView(Ui.space(this, 8))
        listBox.addView(Ui.text(this, "📁 Files inbox", 17f, p.text, bold = true))
        listBox.addView(Ui.space(this, 10))
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int,
                                  data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 78 && resultCode == RESULT_OK) {
            val uri = data?.data
            if (uri != null && GalleryFolder.saveFolderGrant(this, uri)) {
                Toast.makeText(this,
                    "Ho gaya — ab main sirf Mahar AI folder dekh sakta hoon.",
                    Toast.LENGTH_LONG).show()
            }
            renderList()
        }
    }

    private fun showFileMenu(file: File) {
        val options = arrayOf(
            "📂 Kholo", "💬 Chat me lagao", "🎓 Ye skill seekh lo",
            "📤 Share karo (Muse ko bhejo)", "🗑 Delete karo")
        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> if (!FileBridge.openFile(this, file))
                        Toast.makeText(this,
                            "Is file ko kholne wali app phone me nahi mili.",
                            Toast.LENGTH_LONG).show()
                    1 -> attachToChat(file)
                    2 -> learnFromFile(file)
                    3 -> FileBridge.shareFile(this, file, "File kis ko bhejoon?")
                    4 -> AlertDialog.Builder(this)
                        .setTitle("File delete karoon?")
                        .setMessage("\"" + file.name + "\" inbox se delete ho jayegi.")
                        .setPositiveButton("Delete karo") { _, _ ->
                            try { file.delete() } catch (e: Exception) { }
                            renderList()
                        }
                        .setNegativeButton("Nahi", null)
                        .show()
                }
            }
            .show()
    }

    /** 🎓 Skill file / PC backup inbox se seedha seekho/import. */
    private fun learnFromFile(file: File) {
        val lower = file.name.lowercase()
        if (!lower.endsWith(".md") && !lower.endsWith(".txt") &&
            !lower.endsWith(".json")) {
            Toast.makeText(this,
                "Skill file .md/.txt/.json hoti hai — ye file seekh nahi sakta.",
                Toast.LENGTH_LONG).show()
            return
        }
        val body = try { file.readText().take(2_000_000) }
            catch (e: Exception) { "" }
        if (body.isBlank()) {
            Toast.makeText(this, "File khaali hai.", Toast.LENGTH_LONG).show()
            return
        }
        val msg = if (body.contains("mahar-learned-skills/1") ||
            body.contains("mahar-ai-backup/1"))
            Backup.importJson(this, body, null)
        else "🎓 " + Seekho.learn(this, body, "skill_file", file.name).message
        AlertDialog.Builder(this)
            .setTitle("🎓 Seekh liya")
            .setMessage(msg)
            .setPositiveButton("Theek hai", null)
            .show()
    }

    private fun attachToChat(file: File) {
        when {
            FileBridge.isTextFile(file) -> {
                val text = FileBridge.readTextForChat(file)
                if (text == null) {
                    Toast.makeText(this, "File parhi nahi gayi.", Toast.LENGTH_LONG).show()
                    return
                }
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra("attach_name", file.name)
                    putExtra("attach_text", text)
                }
                startActivity(intent)
                finish()
            }
            FileBridge.isImageFile(file) -> {
                // Brain abhi text-only hai — jhoot nahi, saaf batao
                AlertDialog.Builder(this)
                    .setTitle("🖼️ Tasveer chat me")
                    .setMessage(
                        "Sach ye hai: Mahar AI ka brain abhi sirf text parhta hai, " +
                        "tasveer dekhna abhi supported nahi hai.\n\n" +
                        "Tasveer inbox me mehfooz hai — \"Share karo\" se Muse ko " +
                        "bhej sakte ho, wo dekh kar jawab de dega.")
                    .setPositiveButton("Share karo") { _, _ ->
                        FileBridge.shareFile(this, file, "Tasveer kis ko bhejoon?")
                    }
                    .setNegativeButton("Band karo", null)
                    .show()
            }
            else -> Toast.makeText(this,
                "Is qisam ki file chat me nahi lag sakti. Kholo ya share karo.",
                Toast.LENGTH_LONG).show()
        }
    }
}
