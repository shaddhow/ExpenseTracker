package com.example.expensetracker

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class SplashActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private var navigated = false
    private lateinit var splashLogo: SplashLogoView
    private val animators = mutableListOf<ValueAnimator>()

    private val navigateRunnable = Runnable { goToNextScreen() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        val root = findViewById<View>(R.id.splashRoot)
        root.applySystemBarInsets()
        root.setOnClickListener { goToNextScreen() }

        splashLogo = findViewById(R.id.splashLogo)
        splashLogo.startAnimation()

        // Breathing glow
        val glow = findViewById<View>(R.id.splashGlow)
        animators += ValueAnimator.ofFloat(0.65f, 1f).apply {
            duration = 1800L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val v = it.animatedValue as Float
                glow.alpha = v
                val scale = 1f + (v - 0.65f) * 0.35f
                glow.scaleX = scale
                glow.scaleY = scale
            }
            start()
        }

        // Expanding pulse rings
        animateRing(findViewById(R.id.ring1), 1150L)
        animateRing(findViewById(R.id.ring2), 1650L)

        // Staggered letter-by-letter "SpendSnap" (dual-tone)
        val titleContainer = findViewById<LinearLayout>(R.id.titleContainer)
        val density = resources.displayMetrics.density
        val titleColor = ContextCompat.getColor(this, R.color.text_primary)
        val snapColor = ContextCompat.getColor(this, R.color.accent_text)
        val appTitle = getString(R.string.app_name)
        appTitle.forEachIndexed { index, ch ->
            val isSnapPart = index >= 5
            val letter = TextView(this).apply {
                text = ch.toString()
                textSize = 30f
                letterSpacing = -0.025f
                typeface = android.graphics.Typeface.create(
                    if (isSnapPart) "sans-serif-medium" else "sans-serif-black",
                    android.graphics.Typeface.NORMAL
                )
                setTextColor(if (isSnapPart) snapColor else titleColor)
                alpha = 0f
                translationY = 14f * density
            }
            titleContainer.addView(letter)
            letter.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(1100L + index * 50L)
                .setDuration(550L)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        }

        // Tagline + version rise
        findViewById<View>(R.id.tvSplashTagline).apply {
            translationY = 8f * density
            animate().alpha(1f).translationY(0f).setStartDelay(1750L).setDuration(600L).start()
        }
        findViewById<View>(R.id.tvSplashVersion).apply {
            translationY = 8f * density
            animate().alpha(1f).translationY(0f).setStartDelay(1950L).setDuration(600L).start()
        }

        // Loader bar progress (0 -> 100)
        val loader = findViewById<ProgressBar>(R.id.splashLoader)
        animators += ObjectAnimator.ofInt(loader, "progress", 0, 100).apply {
            startDelay = 500L
            duration = 2500L
            interpolator = DecelerateInterpolator(1.3f)
            start()
        }

        handler.postDelayed(navigateRunnable, 3200L)
    }

    private fun animateRing(ring: View, delay: Long) {
        animators += ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = delay
            duration = 1600L
            repeatCount = 1
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener {
                val p = it.animatedValue as Float
                val s = 1f + p * 0.75f
                ring.scaleX = s
                ring.scaleY = s
                ring.alpha = (1f - p) * 0.55f
            }
            start()
        }
    }

    private fun goToNextScreen() {
        if (navigated) return
        navigated = true
        handler.removeCallbacks(navigateRunnable)

        val next = if (UserManager.isFirstTime(this)) {
            WelcomeActivity::class.java
        } else {
            MainActivity::class.java
        }
        startActivity(Intent(this, next))
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(navigateRunnable)
        splashLogo.cancelAnimation()
        animators.forEach { it.cancel() }
        animators.clear()
        super.onDestroy()
    }
}
