package com.ytdl.app

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class OnboardingActivity : AppCompatActivity() {

    private data class Step(
        val icon: String,
        val titleRes: Int,
        val descRes: Int
    )

    private val steps = listOf(
        Step("🔗", R.string.onboarding_step1_title, R.string.onboarding_step1_desc),
        Step("🎬", R.string.onboarding_step2_title, R.string.onboarding_step2_desc),
        Step("📂", R.string.onboarding_step3_title, R.string.onboarding_step3_desc)
    )

    companion object {
        private const val KEY_STEP = "onboarding_step"
    }

    private var currentStep = 0

    private lateinit var iconView: TextView
    private lateinit var titleView: TextView
    private lateinit var descView: TextView
    private lateinit var dotsView: TextView
    private lateinit var nextBtn: Button
    private lateinit var skipBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_onboarding)

        val root = findViewById<LinearLayout>(R.id.onboardingRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val padH = (24 * resources.displayMetrics.density).toInt()
            val padV = (20 * resources.displayMetrics.density).toInt()
            view.setPadding(bars.left + padH, bars.top + padV, bars.right + padH, bars.bottom + padV)
            insets
        }

        iconView = findViewById(R.id.onboardingIcon)
        titleView = findViewById(R.id.onboardingTitle)
        descView = findViewById(R.id.onboardingDesc)
        dotsView = findViewById(R.id.onboardingDots)
        nextBtn = findViewById(R.id.onboardingNextBtn)
        skipBtn = findViewById(R.id.onboardingSkipBtn)

        skipBtn.setOnClickListener { completeOnboarding() }
        nextBtn.setOnClickListener {
            if (currentStep < steps.lastIndex) {
                currentStep++
                renderStep()
            } else {
                completeOnboarding()
            }
        }

        currentStep = savedInstanceState?.getInt(KEY_STEP, 0)?.coerceIn(0, steps.lastIndex) ?: 0
        renderStep()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_STEP, currentStep)
    }

    private fun renderStep() {
        val step = steps[currentStep]
        iconView.text = step.icon
        titleView.setText(step.titleRes)
        descView.setText(step.descRes)
        dotsView.text = steps.indices.joinToString("  ") { index ->
            if (index == currentStep) "●" else "○"
        }
        nextBtn.setText(
            if (currentStep == steps.lastIndex) R.string.onboarding_get_started
            else R.string.onboarding_next
        )
    }

    private fun completeOnboarding() {
        AppSettings.setOnboardingCompleted(this, true)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
