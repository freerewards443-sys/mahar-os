package os.mahar.ai

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.random.Random

/**
 * Offline games — internet bilkul nahi chahiye.
 * Mahar Jump (mascot runner, tap = jump) + Snake (swipe/buttons).
 * High score phone par save rehta hai.
 */
class GamesActivity : Activity() {
    private lateinit var p: Ui.Palette
    private lateinit var gameBox: LinearLayout
    private var currentGame: View? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.palette(this)
        Ui.applyWindow(this, p)
        val root = Ui.col(this)
        root.setBackgroundColor(p.bg)
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16))
        val header = Ui.row(this)
        val back = Ui.text(this, "←", 24f, p.text, bold = true)
        back.setPadding(0, 0, Ui.dp(this, 14), 0)
        back.setOnClickListener { finish() }
        header.addView(back)
        header.addView(Ui.text(this, "🎮 Offline Games", 22f, p.text, bold = true))
        root.addView(header)
        root.addView(Ui.space(this, 6))
        root.addView(Ui.text(this,
            "Ye games bina internet ke chalte hain. Score phone par save rehta hai.",
            13f, p.muted))
        root.addView(Ui.space(this, 12))

        val tabs = Ui.row(this)
        val jumpBtn = Ui.chip(this, p, "🐱 Mahar Jump")
        val snakeBtn = Ui.chip(this, p, "🐍 Snake")
        jumpBtn.setOnClickListener { showGame(JumpView(this, p)) }
        snakeBtn.setOnClickListener { showGame(SnakeView(this, p)) }
        tabs.addView(jumpBtn)
        val lp = Ui.lp(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = Ui.dp(this, 10)
        tabs.addView(snakeBtn, lp)
        root.addView(tabs)
        root.addView(Ui.space(this, 12))

        gameBox = Ui.col(this)
        root.addView(gameBox, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        showGame(JumpView(this, p))
    }

    private fun showGame(view: View) {
        (currentGame as? GameView)?.stopGame()
        currentGame = view
        gameBox.removeAllViews()
        view.background = Ui.rounded(p.surface, 20f, this, p.border, 1)
        gameBox.addView(view, Ui.lp(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.MATCH_PARENT))
    }

    override fun onPause() {
        super.onPause()
        (currentGame as? GameView)?.stopGame()
    }

    interface GameView { fun stopGame() }

    companion object {
        fun highScore(ctx: Context, game: String): Int =
            ctx.getSharedPreferences("mahar_games", MODE_PRIVATE)
                .getInt("high_$game", 0)

        fun saveHighScore(ctx: Context, game: String, score: Int) {
            if (score > highScore(ctx, game)) {
                ctx.getSharedPreferences("mahar_games", MODE_PRIVATE)
                    .edit().putInt("high_$game", score).apply()
            }
        }
    }
}

/** Mahar Jump — mascot bhaagta hai, tap par jump, rukawat se bacho. */
class JumpView(ctx: Context, private val p: Ui.Palette) : View(ctx),
    GamesActivity.GameView {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var started = false
    private var gameOver = false
    private var score = 0
    private var catY = 0f
    private var velocity = 0f
    private var groundY = 0f
    private val obstacles = mutableListOf<Float>()
    private var speed = 9f
    private var frame = 0

    private val loop = object : Runnable {
        override fun run() {
            if (!running) return
            step()
            invalidate()
            handler.postDelayed(this, 16)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        groundY = h * 0.78f
        if (!started) catY = groundY
    }

    private fun reset() {
        score = 0; obstacles.clear(); speed = 9f; frame = 0
        catY = groundY; velocity = 0f; gameOver = false; started = true
    }

    private fun step() {
        if (!started || gameOver) return
        frame++
        if (frame % 6 == 0) score++
        speed = 9f + score / 120f
        // Gravity
        velocity += 1.6f
        catY += velocity
        if (catY >= groundY) { catY = groundY; velocity = 0f }
        // Obstacles
        if (obstacles.isEmpty() || obstacles.last() < width - 320 - Random.nextInt(220)) {
            obstacles.add(width.toFloat() + 40)
        }
        val catX = width * 0.18f
        val catSize = Ui.dp(context, 46).toFloat()
        val moved = obstacles.map { it - speed }.filter { it > -60 }
        obstacles.clear()
        obstacles.addAll(moved)
        // Collision: rukawat cat ke paas aur cat zameen ke qareeb
        val obsH = Ui.dp(context, 44).toFloat()
        for (x in obstacles) {
            if (x < catX + catSize * 0.7f && x + 34 > catX &&
                catY > groundY - obsH + 14) {
                gameOver = true
                GamesActivity.saveHighScore(context, "jump", score)
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Aasmaan gradient jaisa halka rang + zameen
        paint.color = p.surface2
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = p.accent
        canvas.drawRect(0f, groundY + Ui.dp(context, 46), width.toFloat(),
            height.toFloat(), paint)
        // Score
        paint.color = p.text
        paint.textSize = Ui.dp(context, 20).toFloat()
        paint.isFakeBoldText = true
        canvas.drawText("Score: $score   Best: " +
            max(score, GamesActivity.highScore(context, "jump")),
            Ui.dp(context, 18).toFloat(), Ui.dp(context, 36).toFloat(), paint)
        // Mascot (gol chehra + kaan) — canvas par simple cute shakl
        val catX = width * 0.18f
        val s = Ui.dp(context, 46).toFloat()
        paint.color = 0xFF14B8A6.toInt()
        // Kaan
        canvas.drawCircle(catX + 8, catY + 6, 11f, paint)
        canvas.drawCircle(catX + s - 8, catY + 6, 11f, paint)
        canvas.drawRoundRect(RectF(catX, catY, catX + s, catY + s),
            16f, 16f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(catX + s * 0.35f, catY + s * 0.45f, 6f, paint)
        canvas.drawCircle(catX + s * 0.65f, catY + s * 0.45f, 6f, paint)
        paint.color = 0xFF7C3AED.toInt()
        canvas.drawCircle(catX + s * 0.5f, catY + s * 0.68f, 5f, paint)
        // Rukawatein
        paint.color = 0xFFEF4444.toInt()
        for (x in obstacles) {
            val obsH = Ui.dp(context, 44).toFloat()
            canvas.drawRoundRect(
                RectF(x, groundY + s - obsH, x + 34, groundY + s), 8f, 8f, paint)
        }
        paint.color = p.text
        paint.textAlign = Paint.Align.CENTER
        when {
            !started -> {
                paint.textSize = Ui.dp(context, 22).toFloat()
                canvas.drawText("🐱 Mahar Jump", width / 2f, height * 0.4f, paint)
                paint.textSize = Ui.dp(context, 16).toFloat()
                paint.isFakeBoldText = false
                canvas.drawText("Tap karo — game shuru, phir tap = jump",
                    width / 2f, height * 0.4f + Ui.dp(context, 34), paint)
            }
            gameOver -> {
                paint.textSize = Ui.dp(context, 24).toFloat()
                canvas.drawText("Game Over! Score: $score", width / 2f,
                    height * 0.4f, paint)
                paint.textSize = Ui.dp(context, 16).toFloat()
                paint.isFakeBoldText = false
                canvas.drawText("Dobara khelne ke liye tap karo",
                    width / 2f, height * 0.4f + Ui.dp(context, 34), paint)
            }
        }
        paint.textAlign = Paint.Align.LEFT
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            when {
                !started || gameOver -> {
                    reset()
                    if (!running) { running = true; handler.post(loop) }
                }
                catY >= groundY - 2 -> velocity = -26f
            }
            invalidate()
            return true
        }
        return super.onTouchEvent(event)
    }

    override fun stopGame() {
        running = false
        handler.removeCallbacks(loop)
    }

    override fun onDetachedFromWindow() {
        stopGame()
        super.onDetachedFromWindow()
    }
}

/** Snake — swipe ya screen ke kinare tap kar ke direction badlo. */
class SnakeView(ctx: Context, private val p: Ui.Palette) : View(ctx),
    GamesActivity.GameView {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handler = Handler(Looper.getMainLooper())
    private val cols = 18
    private val rows = 24
    private var snake = mutableListOf<Pair<Int, Int>>()
    private var dir = 1 to 0
    private var nextDir = 1 to 0
    private var food = 12 to 12
    private var score = 0
    private var started = false
    private var gameOver = false
    private var running = false
    private var downX = 0f
    private var downY = 0f

    private val loop = object : Runnable {
        override fun run() {
            if (!running) return
            step()
            invalidate()
            handler.postDelayed(this, 170)
        }
    }

    private fun reset() {
        snake = mutableListOf(8 to 12, 7 to 12, 6 to 12)
        dir = 1 to 0; nextDir = dir
        score = 0; gameOver = false; started = true
        placeFood()
    }

    private fun placeFood() {
        do {
            food = Random.nextInt(cols) to Random.nextInt(rows)
        } while (snake.contains(food))
    }

    private fun step() {
        if (!started || gameOver) return
        dir = nextDir
        val head = (snake.first().first + dir.first) to
            (snake.first().second + dir.second)
        if (head.first !in 0 until cols || head.second !in 0 until rows ||
            snake.contains(head)) {
            gameOver = true
            GamesActivity.saveHighScore(context, "snake", score)
            return
        }
        snake.add(0, head)
        if (head == food) {
            score += 10
            placeFood()
        } else {
            snake.removeAt(snake.size - 1)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.color = p.surface2
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        val cell = minOf(width / cols, (height - Ui.dp(context, 60)) / rows)
            .toFloat()
        val ox = (width - cell * cols) / 2
        val oy = Ui.dp(context, 54).toFloat()
        paint.color = p.text
        paint.textSize = Ui.dp(context, 20).toFloat()
        paint.isFakeBoldText = true
        canvas.drawText("Score: $score   Best: " +
            max(score, GamesActivity.highScore(context, "snake")),
            Ui.dp(context, 18).toFloat(), Ui.dp(context, 36).toFloat(), paint)
        // Khana
        paint.color = 0xFFEF4444.toInt()
        canvas.drawCircle(ox + food.first * cell + cell / 2,
            oy + food.second * cell + cell / 2, cell * 0.38f, paint)
        // Saanp
        for ((i, seg) in snake.withIndex()) {
            paint.color = if (i == 0) 0xFF0D9488.toInt() else 0xFF14B8A6.toInt()
            canvas.drawRoundRect(RectF(
                ox + seg.first * cell + 2, oy + seg.second * cell + 2,
                ox + (seg.first + 1) * cell - 2, oy + (seg.second + 1) * cell - 2),
                8f, 8f, paint)
        }
        paint.color = p.text
        paint.textAlign = Paint.Align.CENTER
        when {
            !started -> {
                paint.textSize = Ui.dp(context, 22).toFloat()
                canvas.drawText("🐍 Snake", width / 2f, height * 0.42f, paint)
                paint.textSize = Ui.dp(context, 16).toFloat()
                paint.isFakeBoldText = false
                canvas.drawText("Tap karo — swipe se direction badlo",
                    width / 2f, height * 0.42f + Ui.dp(context, 34), paint)
            }
            gameOver -> {
                paint.textSize = Ui.dp(context, 24).toFloat()
                canvas.drawText("Game Over! Score: $score", width / 2f,
                    height * 0.42f, paint)
                paint.textSize = Ui.dp(context, 16).toFloat()
                paint.isFakeBoldText = false
                canvas.drawText("Dobara khelne ke liye tap karo",
                    width / 2f, height * 0.42f + Ui.dp(context, 34), paint)
            }
        }
        paint.textAlign = Paint.Align.LEFT
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y
                if (!started || gameOver) {
                    reset()
                    if (!running) { running = true; handler.post(loop) }
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (max(kotlin.math.abs(dx), kotlin.math.abs(dy)) > 40) {
                    val wanted = if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        (if (dx > 0) 1 else -1) to 0
                    } else {
                        0 to (if (dy > 0) 1 else -1)
                    }
                    // Ulti direction me foran nahi murr sakta
                    if (wanted.first != -dir.first || wanted.second != -dir.second) {
                        nextDir = wanted
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun stopGame() {
        running = false
        handler.removeCallbacks(loop)
    }

    override fun onDetachedFromWindow() {
        stopGame()
        super.onDetachedFromWindow()
    }
}
