package com.example.ohmsistor

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

@SuppressLint("CustomSplashScreen")
class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Fullscreen tanpa status bar
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_FULLSCREEN
                )

        setContentView(R.layout.activity_splash)

        // Gunakan tipe yang tepat sesuai XML
        val logo       = findViewById<View>(R.id.splashLogo)
        val appName    = findViewById<TextView>(R.id.splashAppName)
        val tagline    = findViewById<TextView>(R.id.splashTagline)
        val accentLine = findViewById<View>(R.id.accentLine)
        val dots       = findViewById<LinearLayout>(R.id.loadingDots)  // LinearLayout, bukan View

        val dot1 = findViewById<View>(R.id.dot1)
        val dot2 = findViewById<View>(R.id.dot2)
        val dot3 = findViewById<View>(R.id.dot3)

        // Set awal scale logo untuk efek bounce
        logo.scaleX = 0.5f
        logo.scaleY = 0.5f

        // 1. Logo muncul dengan bounce (overshoot)
        logo.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(200)
            .setDuration(600)
            .setInterpolator(OvershootInterpolator(1.2f))
            .start()

        // 2. Nama app fade + slide up
        appName.translationY = 30f
        appName.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(700)
            .setDuration(500)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()

        // 3. Tagline
        tagline.translationY = 20f
        tagline.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(900)
            .setDuration(400)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()

        // 4. Accent line
        accentLine.animate()
            .alpha(1f)
            .setStartDelay(1100)
            .setDuration(400)
            .start()

        // 5. Loading dots
        dots.animate()
            .alpha(1f)
            .setStartDelay(1300)
            .setDuration(800)
            .withEndAction { animateDots(dot1, dot2, dot3) }
            .start()

        // 6. Pindah ke MainActivity setelah 2.8 detik
        logo.postDelayed({
            startActivity(Intent(this, MainActivity::class.java))
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }, 2800)
    }

    private fun animateDots(dot1: View, dot2: View, dot3: View) {
        fun pulseDot(dot: View, delay: Long) {
            dot.animate()
                .scaleX(1.4f)
                .scaleY(1.4f)
                .alpha(1f)
                .setStartDelay(delay)
                .setDuration(300)
                .withEndAction {
                    dot.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(0.4f)
                        .setDuration(300)
                        .start()
                }
                .start()
        }

        val runnable = object : Runnable {
            override fun run() {
                pulseDot(dot1, 0)
                pulseDot(dot2, 200)
                pulseDot(dot3, 400)
                dot1.postDelayed(this, 900)
            }
        }
        dot1.post(runnable)
    }
}