package com.ytdl.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class OnboardingActivity : AppCompatActivity() {

    private data class Step(
        val iconRes: Int,
        val titleRes: Int,
        val descRes: Int
    )

    companion object {
        private const val KEY_STEP = "onboarding_step"
    }

    private val steps = listOf(
        Step(R.drawable.ic_nav_download, R.string.onboarding_step1_title, R.string.onboarding_step1_desc),
        Step(R.drawable.ic_nav_queue, R.string.onboarding_step2_title, R.string.onboarding_step2_desc),
        Step(R.drawable.ic_nav_library, R.string.onboarding_step3_title, R.string.onboarding_step3_desc)
    )

    private var currentStep = 0

    private lateinit var stepCounterView: TextView
    private lateinit var iconView: ImageView
    private lateinit var titleView: TextView
    private lateinit var descView: TextView
    private lateinit var dots: List<View>
    private lateinit var nextBtn: Button
    private lateinit var skipBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_onboarding)

        val isNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }

        val root = findViewById<LinearLayout>(R.id.onboardingRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val padH = (20 * resources.displayMetrics.density).toInt()
            val padV = (16 * resources.displayMetrics.density).toInt()
            view.setPadding(bars.left + padH, bars.top + padV, bars.right + padH, bars.bottom + padV)
            insets
        }

        stepCounterView = findViewById(R.id.onboardingStepCounter)
        iconView = findViewById(R.id.onboardingIcon)
        titleView = findViewById(R.id.onboardingTitle)
        descView = findViewById(R.id.onboardingDesc)
        dots = listOf(
            findViewById(R.id.onboardingDot1),
            findViewById(R.id.onboardingDot2),
            findViewById(R.id.onboardingDot3)
        )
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
        val density = resources.displayMetrics.density
        stepCounterView.text = getString(R.string.onboarding_step_counter, currentStep + 1, steps.size)
        iconView.setImageResource(step.iconRes)
        titleView.setText(step.titleRes)
        descView.setText(step.descRes)

        dots.forEachIndexed { index, dot ->
            val active = index == currentStep
            dot.setBackgroundResource(
                if (active) R.drawable.bg_indicator_active else R.drawable.bg_indicator_inactive
            )
            val params = dot.layoutParams
            params.width = ((if (active) 22 else 8) * density).toInt()
            dot.layoutParams = params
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
