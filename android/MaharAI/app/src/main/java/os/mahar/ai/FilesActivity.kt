package os.mahar.ai

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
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

    private fun showFileMenu(file: File) {
        val options = arrayOf(
            "📂 Kholo", "💬 Chat me lagao", "📤 Share karo (Muse ko bhejo)",
            "🗑 Delete karo")
        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> if (!FileBridge.openFile(this, file))
                        Toast.makeText(this,
                            "Is file ko kholne wali app phone me nahi mili.",
                            Toast.LENGTH_LONG).show()
                    1 -> attachToChat(file)
                    2 -> FileBridge.shareFile(this, file, "File kis ko bhejoon?")
                    3 -> AlertDialog.Builder(this)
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
