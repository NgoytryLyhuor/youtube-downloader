package com.ytdl.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Animated Christmas Winter Wonderland background:
 * twilight gradient, aurora & hearth glow, snow-dusted pine trees,
 * twinkling fairy lights garland, and smooth 60fps falling snow.
 */
class XmasSnowBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private enum class FlakeKind { DOT, BOKEH, CRYSTAL }

    private data class SnowFlake(
        var x: Float,
        var y: Float,
        val radius: Float,
        val speedY: Float,
        val swayAmp: Float,
        val swayFreq: Float,
        var phase: Float,
        var rotation: Float,
        val rotSpeed: Float,
        val alpha: Int,
        val kind: FlakeKind
    )

    private data class FairyLight(
        val xRatio: Float,
        val color: Int,
        val phaseOffset: Float
    )

    private val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val auroraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hearthPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hillBackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D91B3F60") }
    private val hillFrontPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val treePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val treeSnowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4DFFFFFF") }
    private val wirePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#5994A3B8")
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val lightHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lightBulbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val snowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val crystalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val wirePath = Path()
    private val treePath = Path()

    private val flakes = mutableListOf<SnowFlake>()
    private val fairyLights = listOf(
        FairyLight(0.08f, Color.parseColor("#F4C95D"), 0.0f),
        FairyLight(0.21f, Color.parseColor("#E63946"), 1.1f),
        FairyLight(0.35f, Color.parseColor("#38BDF8"), 2.2f),
        FairyLight(0.50f, Color.parseColor("#F4C95D"), 3.3f),
        FairyLight(0.65f, Color.parseColor("#52B788"), 4.4f),
        FairyLight(0.79f, Color.parseColor("#E63946"), 5.5f),
        FairyLight(0.92f, Color.parseColor("#F4C95D"), 0.6f)
    )

    // Pre-rendered once so onDraw() does not allocate shaders or parse colors every frame.
    private val haloBitmaps = fairyLights.map { createHaloBitmap(it.color) }
    private val haloRect = RectF()
    private val bokehColor = Color.parseColor("#E0F2FE")
    private val crystalColor = Color.parseColor("#E0F2FE")
    private val treeColors = intArrayOf(
        Color.parseColor("#BF13324D"),
        Color.parseColor("#BF194061")
    )
    private val treeTiers = arrayOf(
        floatArrayOf(0f, 0.58f, 0.42f),
        floatArrayOf(0.25f, 0.80f, 0.44f),
        floatArrayOf(0.52f, 1.0f, 0.48f)
    )

    private var lastFrameNanos = 0L
    private var elapsedSec = 0f
    private var isAnimating = false
    private var snowEnabled = true

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!isAnimating) return
            val now = System.nanoTime()
            val dt = if (lastFrameNanos == 0L) 0.016f else ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastFrameNanos = now
            elapsedSec += dt
            updateSnow(dt)
            invalidate()
            postOnAnimation(this)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (windowVisibility == VISIBLE) startAnimationLoop()
    }

    override fun onDetachedFromWindow() {
        stopAnimationLoop()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        // Stops the 60 fps loop while the app is in the background (screen off, recents, etc.).
        if (visibility == VISIBLE) startAnimationLoop() else stopAnimationLoop()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) startAnimationLoop() else stopAnimationLoop()
    }

    private fun startAnimationLoop() {
        if (!snowEnabled) return
        if (isAnimating || !isAttachedToWindow || windowVisibility != VISIBLE || visibility != VISIBLE) {
            return
        }
        isAnimating = true
        lastFrameNanos = 0L
        postOnAnimation(frameRunnable)
    }

    /**
     * Battery saver toggle. Disabling freezes the scene (no 60 fps loop) while keeping
     * the drawn winter background visible; enabling resumes right where it stopped.
     */
    fun setSnowEnabled(enabled: Boolean) {
        if (snowEnabled == enabled) return
        snowEnabled = enabled
        if (enabled) {
            startAnimationLoop()
        } else {
            stopAnimationLoop()
            invalidate()
        }
    }

    private fun stopAnimationLoop() {
        isAnimating = false
        removeCallbacks(frameRunnable)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        skyPaint.shader = LinearGradient(
            0f, 0f, w * 0.2f, h.toFloat(),
            intArrayOf(
                Color.parseColor("#071324"),
                Color.parseColor("#0F2744"),
                Color.parseColor("#183B5E"),
                Color.parseColor("#214A6E")
            ),
            floatArrayOf(0f, 0.45f, 0.8f, 1f),
            Shader.TileMode.CLAMP
        )

        auroraPaint.shader = RadialGradient(
            w * 0.72f, h * 0.08f, w * 0.55f,
            intArrayOf(Color.parseColor("#2E38BDF8"), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )

        hearthPaint.shader = RadialGradient(
            w * 0.12f, h * 0.86f, w * 0.5f,
            intArrayOf(Color.parseColor("#24E63946"), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )

        hillFrontPaint.shader = LinearGradient(
            0f, h * 0.82f, 0f, h.toFloat(),
            Color.parseColor("#38E0F2FE"),
            Color.parseColor("#A616324F"),
            Shader.TileMode.CLAMP
        )

        initFlakes(w.toFloat(), h.toFloat())
    }

    private fun initFlakes(w: Float, h: Float) {
        flakes.clear()
        val rng = Random(2026)
        repeat(42) { idx ->
            val kind = when {
                idx % 7 == 0 -> FlakeKind.CRYSTAL
                idx % 5 == 0 -> FlakeKind.BOKEH
                else -> FlakeKind.DOT
            }
            val radius = when (kind) {
                FlakeKind.CRYSTAL -> rng.nextFloat() * 5f + 7f
                FlakeKind.BOKEH -> rng.nextFloat() * 8f + 10f
                FlakeKind.DOT -> rng.nextFloat() * 2.8f + 1.8f
            }
            val speedY = when (kind) {
                FlakeKind.BOKEH -> rng.nextFloat() * 18f + 16f
                FlakeKind.CRYSTAL -> rng.nextFloat() * 28f + 26f
                FlakeKind.DOT -> rng.nextFloat() * 42f + 32f
            }
            val alpha = when (kind) {
                FlakeKind.BOKEH -> rng.nextInt(18, 36)
                FlakeKind.CRYSTAL -> rng.nextInt(110, 175)
                FlakeKind.DOT -> rng.nextInt(120, 220)
            }
            flakes.add(
                SnowFlake(
                    x = rng.nextFloat() * w,
                    y = rng.nextFloat() * h,
                    radius = radius,
                    speedY = speedY,
                    swayAmp = rng.nextFloat() * 16f + 8f,
                    swayFreq = rng.nextFloat() * 1.1f + 0.6f,
                    phase = rng.nextFloat() * (2f * PI.toFloat()),
                    rotation = rng.nextFloat() * 360f,
                    rotSpeed = (if (idx % 2 == 0) 1f else -1f) * (rng.nextFloat() * 28f + 14f),
                    alpha = alpha,
                    kind = kind
                )
            )
        }
    }

    private fun updateSnow(dt: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        for (f in flakes) {
            f.y += f.speedY * dt
            f.phase += f.swayFreq * dt
            f.rotation = (f.rotation + f.rotSpeed * dt) % 360f
            if (f.y - f.radius > h) {
                f.y = -f.radius * 2f
                f.x = ((f.x + w * 0.37f) % w)
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // 1. Sky & Glows
        canvas.drawRect(0f, 0f, w, h, skyPaint)
        canvas.drawCircle(w * 0.72f, h * 0.08f, w * 0.55f, auroraPaint)
        canvas.drawCircle(w * 0.12f, h * 0.86f, w * 0.5f, hearthPaint)

        // 2. Snowy Hills & Pine Trees at bottom
        canvas.drawOval(-w * 0.25f, h * 0.80f, w * 0.95f, h * 1.06f, hillBackPaint)
        drawPineTree(canvas, w * 0.12f, h * 0.77f, w * 0.17f, h * 0.11f, treeColors[0])
        drawPineTree(canvas, w * 0.23f, h * 0.80f, w * 0.13f, h * 0.085f, treeColors[1])
        drawPineTree(canvas, w * 0.87f, h * 0.76f, w * 0.18f, h * 0.12f, treeColors[0])
        drawPineTree(canvas, w * 0.76f, h * 0.80f, w * 0.13f, h * 0.085f, treeColors[1])
        canvas.drawOval(w * 0.05f, h * 0.835f, w * 1.25f, h * 1.08f, hillFrontPaint)

        // 3. Twinkling Fairy Lights Garland along top
        val baseTop = paddingTop.toFloat().coerceAtLeast(h * 0.025f)
        wirePath.reset()
        wirePath.moveTo(0f, baseTop + 8f)
        wirePath.quadTo(w * 0.25f, baseTop + 34f, w * 0.50f, baseTop + 14f)
        wirePath.quadTo(w * 0.75f, baseTop - 2f, w, baseTop + 18f)
        canvas.drawPath(wirePath, wirePaint)

        for ((index, light) in fairyLights.withIndex()) {
            val t = light.xRatio
            val lx = w * t
            val ly = if (t < 0.5f) {
                val u = t * 2f
                (1 - u) * (1 - u) * (baseTop + 8f) + 2 * (1 - u) * u * (baseTop + 34f) + u * u * (baseTop + 14f)
            } else {
                val u = (t - 0.5f) * 2f
                (1 - u) * (1 - u) * (baseTop + 14f) + 2 * (1 - u) * u * (baseTop - 2f) + u * u * (baseTop + 18f)
            }

            val pulse = 0.5f + 0.5f * sin(elapsedSec * 2.1f + light.phaseOffset)
            val haloRadius = 16f + 12f * pulse
            lightHaloPaint.alpha = (90 + 140 * pulse).toInt().coerceIn(0, 255)
            haloRect.set(lx - haloRadius, ly - haloRadius, lx + haloRadius, ly + haloRadius)
            canvas.drawBitmap(haloBitmaps[index], null, haloRect, lightHaloPaint)

            lightBulbPaint.color = light.color
            lightBulbPaint.alpha = (180 + 75 * pulse).toInt().coerceIn(0, 255)
            canvas.drawCircle(lx, ly, 4.5f + 1.5f * pulse, lightBulbPaint)
        }

        // 4. Falling Snow & Crystal Snowflakes
        for (f in flakes) {
            val drawX = f.x + sin(f.phase) * f.swayAmp
            when (f.kind) {
                FlakeKind.DOT -> {
                    snowPaint.color = Color.WHITE
                    snowPaint.alpha = f.alpha
                    canvas.drawCircle(drawX, f.y, f.radius, snowPaint)
                }
                FlakeKind.BOKEH -> {
                    snowPaint.color = bokehColor
                    snowPaint.alpha = f.alpha
                    canvas.drawCircle(drawX, f.y, f.radius, snowPaint)
                }
                FlakeKind.CRYSTAL -> {
                    crystalPaint.color = crystalColor
                    crystalPaint.alpha = f.alpha
                    crystalPaint.strokeWidth = (f.radius * 0.16f).coerceAtLeast(1.8f)
                    canvas.save()
                    canvas.translate(drawX, f.y)
                    canvas.rotate(f.rotation)
                    val r = f.radius
                    val dx = r * 0.866f
                    val dy = r * 0.5f
                    canvas.drawLine(0f, -r, 0f, r, crystalPaint)
                    canvas.drawLine(-dx, -dy, dx, dy, crystalPaint)
                    canvas.drawLine(dx, -dy, -dx, dy, crystalPaint)
                    canvas.restore()
                }
            }
        }
    }

    private fun drawPineTree(canvas: Canvas, cx: Float, topY: Float, w: Float, h: Float, color: Int) {
        treePaint.color = color
        for (t in treeTiers) {
            val ty = topY + h * t[0]
            val tw = w * t[1]
            val th = h * t[2]
            treePath.reset()
            treePath.moveTo(cx, ty)
            treePath.lineTo(cx - tw / 2f, ty + th)
            treePath.lineTo(cx + tw / 2f, ty + th)
            treePath.close()
            canvas.drawPath(treePath, treePaint)

            // Snow cap tip
            treePath.reset()
            treePath.moveTo(cx, ty)
            treePath.lineTo(cx - tw * 0.22f, ty + th * 0.36f)
            treePath.lineTo(cx + tw * 0.22f, ty + th * 0.36f)
            treePath.close()
            canvas.drawPath(treePath, treeSnowPaint)
        }
    }

    private fun createHaloBitmap(color: Int): Bitmap {
        val size = 64
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(
            size / 2f, size / 2f, size / 2f,
            intArrayOf(
                Color.argb(210, Color.red(color), Color.green(color), Color.blue(color)),
                Color.TRANSPARENT
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        return bitmap
    }
}
