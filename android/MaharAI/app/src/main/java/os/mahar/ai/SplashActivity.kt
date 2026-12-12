package os.mahar.ai

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout

class SplashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = Ui.palette(this)
        Ui.applyWindow(this, p)
        val root = Ui.col(this)
        root.setBackgroundColor(p.bg)
        root.gravity = Gravity.CENTER
        root.setPadding(Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32))

        val mascot = MascotView(this)
        root.addView(mascot, LinearLayout.LayoutParams(Ui.dp(this, 190), Ui.dp(this, 190)))
        root.addView(Ui.space(this, 18))
        val title = Ui.text(this, "Mahar AI", 36f, p.text, bold = true)
        title.gravity = Gravity.CENTER
        root.addView(title)
        root.addView(Ui.space(this, 6))
        val sub = Ui.text(this, "Tumhara apna mobile assistant", 16f, p.muted)
        sub.gravity = Gravity.CENTER
        root.addView(sub)
        setContentView(root)

        // Send jaisi pop animation
        mascot.scaleX = 0.6f; mascot.scaleY = 0.6f; mascot.alpha = 0f
        mascot.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(650)
            .setInterpolator(OvershootInterpolator(1.6f)).start()
        title.alpha = 0f; title.translationY = Ui.dp(this, 16).toFloat()
        title.animate().alpha(1f).translationY(0f).setStartDelay(250).setDuration(450).start()
        sub.alpha = 0f
        sub.animate().alpha(1f).setStartDelay(450).setDuration(450).start()

        Handler(Looper.getMainLooper()).postDelayed({
            // Kuch bhi fail ho, API-key screen par lazmi pohncho
            val next = try {
                // Key save hai to seedha Main — onboarding dobara kabhi nahi,
                // chahe permissions wala step adhoora chhoda ho.
                if (Prefs.shouldShowOnboarding(Prefs.hasAnyKey(this)))
                    OnboardingActivity::class.java else MainActivity::class.java
            } catch (e: Exception) { OnboardingActivity::class.java }
            try { startActivity(Intent(this, next)) } catch (e: Exception) {
                try { startActivity(Intent(this, OnboardingActivity::class.java)) }
                catch (e2: Exception) { }
            }
            finish()
        }, 1600)
    }
}
