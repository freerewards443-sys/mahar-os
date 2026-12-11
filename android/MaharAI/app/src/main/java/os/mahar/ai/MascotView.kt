package os.mahar.ai

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.PI
import kotlin.math.sin

/**
 * Mahar AI ka apna original robot-cat mascot (generated artwork,
 * drawable/mascot_round) — bobbing, halki si scale aur palak jaisi
 * squeeze animation ke saath. Browser/M-globe branding bilkul nahi.
 */
class MascotView(ctx: Context) : FrameLayout(ctx) {
    private val img = ImageView(ctx)
    private var animator: ValueAnimator? = null
    var waving = true

    init {
        img.setImageResource(R.drawable.mascot_round)
        img.scaleType = ImageView.ScaleType.FIT_CENTER
        addView(img, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2600
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                val bob = sin(t * 2f * PI.toFloat())
                img.translationY = bob * height * 0.035f
                val sc = 1f + bob * 0.02f
                img.scaleX = sc
                // palak jhapakna: har cycle ke aakhir me halki squeeze
                val blink = if ((t % 0.5f) > 0.46f) 0.94f else 1f
                img.scaleY = sc * blink
                img.rotation = if (waving) sin(t * 4f * PI.toFloat()) * 2.5f else 0f
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel(); animator = null
        super.onDetachedFromWindow()
    }
}

/** Typing dots — AI soch raha hai wali animation. */
class TypingDotsView(ctx: Context, private val color: Int) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private var animator: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1100; repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() { animator?.cancel(); super.onDetachedFromWindow() }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        setMeasuredDimension(Ui.dp(context, 56), Ui.dp(context, 22))
    }

    override fun onDraw(canvas: Canvas) {
        paint.color = color
        for (i in 0..2) {
            val phase = ((t + i * 0.18f) % 1f)
            val lift = sin(phase * PI.toFloat()) * Ui.dp(context, 5)
            paint.alpha = (90 + 165 * sin(phase * PI.toFloat())).toInt().coerceIn(0, 255)
            canvas.drawCircle(
                Ui.dp(context, 10 + i * 18).toFloat(),
                height / 2f + Ui.dp(context, 3) - lift,
                Ui.dp(context, 5).toFloat(), paint)
        }
        paint.alpha = 255
    }
}

/** Lazy-loading skeleton shimmer — history load hotay waqt chamakti patti. */
class SkeletonView(ctx: Context, private val base: Int, private val shine: Int) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private var animator: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1300; repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() { animator?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val rows = listOf(0.85f, 0.55f, 0.70f, 0.40f)
        var y = Ui.dp(context, 6).toFloat()
        for ((idx, frac) in rows.withIndex()) {
            val hgt = Ui.dp(context, 16).toFloat()
            val wdt = width * frac
            val x = if (idx % 2 == 0) 0f else width - wdt
            paint.color = base
            canvas.drawRoundRect(RectF(x, y, x + wdt, y + hgt), hgt / 2, hgt / 2, paint)
            // shimmer sweep
            val sx = x - wdt * 0.4f + (t * 1.6f) * wdt
            paint.color = shine
            canvas.save()
            canvas.clipRect(RectF(x, y, x + wdt, y + hgt))
            canvas.drawRoundRect(RectF(sx, y, sx + wdt * 0.35f, y + hgt), hgt / 2, hgt / 2, paint)
            canvas.restore()
            y += hgt + Ui.dp(context, 14)
        }
    }
}
