package os.mahar.ai

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** Mahar AI ki yaad — user khud dekhe, badle, delete kare. */
class MemoryActivity : Activity() {
    private lateinit var p: Ui.Palette
    private lateinit var listBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        Ui.applyWindow(this, p)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(p.bg)
        val root = Ui.col(this)
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 28))
        scroll.addView(root)

        val head = Ui.row(this)
        val back = Ui.text(this, "←", 24f, p.text, bold = true)
        back.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4))
        back.setOnClickListener { finish() }
        head.addView(back)
        val titleCol = Ui.col(this)
        titleCol.addView(Ui.text(this, "🧠 Mahar AI ki yaad", 22f, p.text, bold = true))
        titleCol.addView(Ui.text(this,
            "Jo baatein AI ne tumhare baare mein yaad rakhi hain. " +
            "Sab sirf is mobile mein hai — badlo ya delete karo, tumhari marzi.",
            13f, p.muted))
        head.addView(titleCol, Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(head)
        root.addView(Ui.space(this, 18))

        listBox = Ui.col(this)
        root.addView(listBox)
        root.addView(Ui.space(this, 16))

        val addBtn = Ui.primaryButton(this, p, "＋ Nayi baat yaad karao")
        addBtn.setOnClickListener { editDialog(null) }
        root.addView(addBtn, Ui.lp())
        setContentView(scroll)
        render()
    }

    private fun render() {
        listBox.removeAllViews()
        val memories = Prefs.memories(this)
        if (memories.isEmpty()) {
            val empty = Ui.card(this, p)
            val mascot = MascotView(this)
            val mlp = LinearLayout.LayoutParams(Ui.dp(this, 90), Ui.dp(this, 90))
            mlp.gravity = Gravity.CENTER_HORIZONTAL
            empty.addView(mascot, mlp)
            val t = Ui.text(this, "Abhi kuch yaad nahi hai.\n" +
                "Chat mein apne baare mein batao, main yaad kar loon ga.",
                15f, p.muted)
            t.gravity = Gravity.CENTER
            empty.addView(t)
            listBox.addView(empty)
            return
        }
        for ((index, fact) in memories.withIndex()) {
            val card = Ui.card(this, p)
            val row = Ui.row(this)
            row.addView(Ui.text(this, fact, 16f, p.text),
                Ui.lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val edit = Ui.text(this, "✏️", 17f, p.text)
            edit.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6))
            edit.setOnClickListener { editDialog(index) }
            row.addView(edit)
            val del = Ui.text(this, "🗑", 17f, p.danger)
            del.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6))
            del.setOnClickListener {
                val list = Prefs.memories(this)
                if (index in list.indices) list.removeAt(index)
                Prefs.saveMemories(this, list)
                render()
                Toast.makeText(this, "Bhool gaya.", Toast.LENGTH_SHORT).show()
            }
            row.addView(del)
            card.addView(row)
            val lp = Ui.lp()
            lp.bottomMargin = Ui.dp(this, 10)
            listBox.addView(card, lp)
        }
    }

    private fun editDialog(index: Int?) {
        val memories = Prefs.memories(this)
        val edit = EditText(this)
        edit.hint = "Misal: Main Lahore mein rehta hoon"
        if (index != null && index in memories.indices) edit.setText(memories[index])
        AlertDialog.Builder(this)
            .setTitle(if (index == null) "Yaad karao" else "Baad badlo")
            .setView(edit)
            .setPositiveButton("Save") { _, _ ->
                val text = edit.text.toString().trim()
                if (text.isNotEmpty()) {
                    if (index == null) memories.add(text) else memories[index] = text
                    Prefs.saveMemories(this, memories)
                    render()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
