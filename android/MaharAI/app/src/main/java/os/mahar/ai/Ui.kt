package os.mahar.ai

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Mahar AI ka apna design system — Muse jaisi saaf chat theme, apne rang. */
object Ui {
    data class Palette(
        val dark: Boolean,
        val bg: Int, val surface: Int, val surface2: Int, val border: Int,
        val text: Int, val muted: Int, val accent: Int, val onAccent: Int,
        val userBubble: Int, val aiBubble: Int, val danger: Int, val ok: Int
    )

    val ACCENTS = listOf(
        "Teal" to 0xFF0D9488.toInt(),
        "Narangi" to 0xFFEA580C.toInt(),
        "Neela" to 0xFF2563EB.toInt(),
        "Jamni" to 0xFF7C3AED.toInt(),
        "Gulabi" to 0xFFDB2777.toInt(),
        "Hara" to 0xFF16A34A.toInt()
    )

    fun palette(ctx: Context): Palette {
        // Prefs kisi wajah se fail ho to default light theme — app khulna lazmi hai
        val mode = try { Prefs.themeMode(ctx) } catch (e: Exception) { "light" }
        val systemDark = (ctx.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val dark = when (mode) { "dark" -> true; "light" -> false; else -> systemDark }
        val accent = try { Prefs.accent(ctx) } catch (e: Exception) { ACCENTS[0].second }
        return if (dark) Palette(
            dark = true,
            bg = 0xFF141210.toInt(), surface = 0xFF1E1B18.toInt(),
            surface2 = 0xFF2A2622.toInt(), border = 0xFF3A352F.toInt(),
            text = 0xFFF5EFE8.toInt(), muted = 0xFFB8AFA3.toInt(),
            accent = accent, onAccent = Color.WHITE,
            userBubble = accent, aiBubble = 0xFF26221E.toInt(),
            danger = 0xFFF87171.toInt(), ok = 0xFF4ADE80.toInt()
        ) else Palette(
            dark = false,
            bg = 0xFFFFF7F2.toInt(), surface = Color.WHITE,
            surface2 = 0xFFF3EDE6.toInt(), border = 0xFFE7DCD0.toInt(),
            text = 0xFF292019.toInt(), muted = 0xFF7A6F63.toInt(),
            accent = accent, onAccent = Color.WHITE,
            userBubble = accent, aiBubble = Color.WHITE,
            danger = 0xFFDC2626.toInt(), ok = 0xFF16A34A.toInt()
        )
    }

    fun applyWindow(act: Activity, p: Palette) {
      try {
        act.window.statusBarColor = p.bg
        act.window.navigationBarColor = p.bg
        if (Build.VERSION.SDK_INT >= 30) {
            val c = act.window.insetsController
            if (c != null) {
                val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                c.setSystemBarsAppearance(if (p.dark) 0 else mask, mask)
            }
        }
      } catch (e: Exception) { /* window sajawat optional hai */ }
    }

    fun dp(ctx: Context, v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(),
            ctx.resources.displayMetrics).toInt()

    fun rounded(color: Int, radiusDp: Float, ctx: Context, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.RECTANGLE
        g.setColor(color)
        g.cornerRadius = dp(ctx, radiusDp.toInt()).toFloat()
        if (strokeDp > 0) g.setStroke(dp(ctx, strokeDp), strokeColor)
        return g
    }

    /** Reference theme: teal -> violet gradient. */
    val GRADIENT = intArrayOf(0xFF14B8A6.toInt(), 0xFF3B82F6.toInt(), 0xFF7C3AED.toInt())

    fun gradient(radiusDp: Float, ctx: Context): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, GRADIENT)
        g.shape = GradientDrawable.RECTANGLE
        g.cornerRadius = dp(ctx, radiusDp.toInt()).toFloat()
        return g
    }

    fun gradientCircle(): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, GRADIENT)
        g.shape = GradientDrawable.OVAL
        return g
    }

    fun circle(color: Int): GradientDrawable {
        val g = GradientDrawable(); g.shape = GradientDrawable.OVAL; g.setColor(color); return g
    }

    fun text(ctx: Context, s: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(ctx)
        t.text = s; t.textSize = sizeSp; t.setTextColor(color)
        if (bold) t.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        t.setLineSpacing(0f, 1.15f)
        return t
    }

    fun primaryButton(ctx: Context, p: Palette, label: String): Button {
        val b = Button(ctx)
        b.text = label; b.isAllCaps = false; b.textSize = 16f
        b.setTextColor(p.onAccent)
        b.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        b.background = gradient(16f, ctx)
        pressAnim(b)
        b.stateListAnimator = null
        b.setPadding(dp(ctx, 20), dp(ctx, 12), dp(ctx, 20), dp(ctx, 12))
        return b
    }

    fun ghostButton(ctx: Context, p: Palette, label: String): Button {
        val b = Button(ctx)
        b.text = label; b.isAllCaps = false; b.textSize = 15f
        b.setTextColor(p.text)
        b.background = rounded(p.surface, 16f, ctx, p.border, 1)
        b.stateListAnimator = null
        b.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10))
        return b
    }

    fun chip(ctx: Context, p: Palette, label: String): TextView {
        val t = text(ctx, label, 14f, p.text)
        t.background = rounded(p.surface, 20f, ctx, p.border, 1)
        t.setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 8))
        t.isClickable = true; t.isFocusable = true
        pressAnim(t)
        return t
    }

    fun card(ctx: Context, p: Palette): LinearLayout {
        val l = LinearLayout(ctx)
        l.orientation = LinearLayout.VERTICAL
        l.background = rounded(p.surface, 20f, ctx, p.border, 1)
        l.elevation = dp(ctx, 2).toFloat()
        l.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 16))
        return l
    }

    /** Press par halka sa dabna — premium feel, function wahi. */
    fun pressAnim(v: View) {
        v.setOnTouchListener { view, ev ->
            when (ev.action) {
                android.view.MotionEvent.ACTION_DOWN ->
                    view.animate().scaleX(0.96f).scaleY(0.96f)
                        .setDuration(90).start()
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f)
                        .setDuration(140).start()
            }
            false
        }
    }

    fun row(ctx: Context): LinearLayout {
        val l = LinearLayout(ctx)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        return l
    }

    fun col(ctx: Context): LinearLayout {
        val l = LinearLayout(ctx)
        l.orientation = LinearLayout.VERTICAL
        return l
    }

    fun space(ctx: Context, hDp: Int): View {
        val v = View(ctx)
        v.layoutParams = LinearLayout.LayoutParams(1, dp(ctx, hDp))
        return v
    }

    fun hspace(ctx: Context, wDp: Int): View {
        val v = View(ctx)
        v.layoutParams = LinearLayout.LayoutParams(dp(ctx, wDp), 1)
        return v
    }

    fun lp(w: Int = LinearLayout.LayoutParams.MATCH_PARENT,
           h: Int = LinearLayout.LayoutParams.WRAP_CONTENT,
           weight: Float = 0f): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h, weight)
}
