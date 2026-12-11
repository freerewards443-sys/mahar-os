package os.mahar.ai

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.io.File

/** Crash ke baad dostana screen — trace copy kar ke bheja ja sakta hai. */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trace = intent?.getStringExtra("trace")
            ?: try { File(filesDir, "last_crash.txt").readText() }
               catch (e: Exception) { "(trace nahi mila)" }
        // Palette/Prefs bhi fail ho sakte hain — yahan sab hard-coded safe hai.
        val bg = 0xFFFFF7F2.toInt()
        val textC = 0xFF292019.toInt()
        val muted = 0xFF7A6F63.toInt()
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(bg)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val pad = (22 * resources.displayMetrics.density).toInt()
        root.setPadding(pad, pad, pad, pad)
        scroll.addView(root)

        val mascot = try { MascotView(this) } catch (e: Exception) { null }
        if (mascot != null) {
            val lp = LinearLayout.LayoutParams(
                (110 * resources.displayMetrics.density).toInt(),
                (110 * resources.displayMetrics.density).toInt())
            lp.gravity = Gravity.CENTER_HORIZONTAL
            root.addView(mascot, lp)
        }
        val title = android.widget.TextView(this)
        title.text = "Oops! Mahar AI gir gaya 😿"
        title.textSize = 24f
        title.setTextColor(textC)
        title.gravity = Gravity.CENTER
        root.addView(title)
        val sub = android.widget.TextView(this)
        sub.text = "Fikar na karo, tumhara data mehfooz hai. Neeche wala error " +
            "copy kar ke bhej do, main theek kar doon ga. Ya dobara shuru karo."
        sub.textSize = 15f
        sub.setTextColor(muted)
        sub.gravity = Gravity.CENTER
        root.addView(sub)

        val restart = android.widget.Button(this)
        restart.text = "Dobara shuru karo"
        restart.isAllCaps = false
        restart.setOnClickListener {
            startActivity(Intent(this, SplashActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK))
            finish()
        }
        root.addView(restart)
        val copy = android.widget.Button(this)
        copy.text = "Error copy karo"
        copy.isAllCaps = false
        copy.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Mahar AI crash", trace))
            Toast.makeText(this, "Error copy ho gaya ✅", Toast.LENGTH_SHORT).show()
        }
        root.addView(copy)

        val traceView = android.widget.TextView(this)
        traceView.text = trace
        traceView.textSize = 11f
        traceView.setTextColor(muted)
        traceView.setTextIsSelectable(true)
        root.addView(traceView)
        setContentView(scroll)
    }
}
