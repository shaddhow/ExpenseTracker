package com.example.expensetracker

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.graphics.PathParser

/**
 * Animated SpendSnap logo view matching the Light & Dark SpendSnap splash spec:
 * 1) Rounded tile scale-in (Obsidian in light mode, Lime in dark mode)
 * 2) 4 viewfinder corner brackets stroke draw-in
 * 3) Center coin pop-in (Lime in light mode, Obsidian in dark mode)
 * 4) Taka (৳) glyph stroke draw-in
 * 5) Camera snap flash overlay
 */
class SplashLogoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val isDark = UserManager.isDarkMode(context)

    private val tileColor = if (isDark) 0xFFA3E635.toInt() else 0xFF121316.toInt()
    private val bracketColor = if (isDark) 0xFF121316.toInt() else 0xFFF8FAFC.toInt()
    private val coinColor = if (isDark) 0xFF121316.toInt() else 0xFFA3E635.toInt()
    private val glyphColor = if (isDark) 0xFFA3E635.toInt() else 0xFF121316.toInt()

    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tileColor
        style = Paint.Style.FILL
    }
    private val flashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        alpha = 0
    }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = bracketColor
        style = Paint.Style.STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val coinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = coinColor
        style = Paint.Style.FILL
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = glyphColor
        style = Paint.Style.STROKE
        strokeWidth = 1.55f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val tileRect = RectF(0f, 0f, 48f, 48f)

    private val bracketPaths = listOf(
        PathParser.createPathFromPathData("M10,17v-5a2,2 0,0 1,2 -2h5"),
        PathParser.createPathFromPathData("M31,10h5a2,2 0,0 1,2 2v5"),
        PathParser.createPathFromPathData("M38,31v5a2,2 0,0 1,-2 2h-5"),
        PathParser.createPathFromPathData("M17,38h-5a2,2 0,0 1,-2 -2v-5")
    )
    private val bracketMeasures = bracketPaths.map { PathMeasure(it, false) }
    private val bracketSegment = Path()

    private val glyphPaths = run {
        val m = Matrix().apply {
            postTranslate(-24.45f, -24.05f)
            postScale(1.12f, 1.12f)
            postTranslate(24f, 24f)
        }
        listOf(
            PathParser.createPathFromPathData(
                "M19.5,20.3C19.5,18.7 20.4,17.9 21.5,17.9C22.1,17.9 22.5,18.5 22.5,19.5V26C22.5,28.8 24.2,30.2 26.6,30.2C28.5,30.2 29.4,28.9 29.4,27.8C29.4,26.4 28.2,25.4 26.9,25.4C25.5,25.4 24.7,26.3 24.7,27.3C24.7,28.3 25.4,28.9 26.2,28.8"
            ).apply { transform(m) },
            PathParser.createPathFromPathData("M19.6,22.4H29.2").apply { transform(m) }
        )
    }
    private val glyphMeasures = glyphPaths.map { PathMeasure(it, false) }
    private val glyphSegment = Path()

    private var tileScale = 0.72f
    private var tileAlpha = 0f
    private var bracketProgress = 0f
    private var coinScale = 0f
    private var glyphProgress = 0f
    private var flashAlpha = 0f

    private val animators = mutableListOf<ValueAnimator>()

    fun startAnimation() {
        cancelAnimation()
        tileScale = 0.72f
        tileAlpha = 0f
        bracketProgress = 0f
        coinScale = 0f
        glyphProgress = 0f
        flashAlpha = 0f

        animators += ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 800L
            interpolator = DecelerateInterpolator(2.2f)
            addUpdateListener {
                val t = it.animatedValue as Float
                tileScale = 0.72f + 0.28f * t
                tileAlpha = t
                invalidate()
            }
            start()
        }

        animators += ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 450L
            duration = 600L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                bracketProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        animators += ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 950L
            duration = 550L
            interpolator = OvershootInterpolator(1.7f)
            addUpdateListener {
                coinScale = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        animators += ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 1300L
            duration = 700L
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener {
                glyphProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        animators += ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = 2000L
            duration = 550L
            addUpdateListener {
                val t = it.animatedValue as Float
                flashAlpha = if (t < 0.3f) (t / 0.3f) * 0.55f else ((1f - t) / 0.7f) * 0.55f
                invalidate()
            }
            start()
        }
    }

    fun cancelAnimation() {
        animators.forEach { it.cancel() }
        animators.clear()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val saveRoot = canvas.save()
        canvas.scale(tileScale, tileScale, w / 2f, h / 2f)
        canvas.scale(w / 48f, h / 48f)

        // 1. Tile
        tilePaint.alpha = (tileAlpha * 255).toInt().coerceIn(0, 255)
        canvas.drawRoundRect(tileRect, 14f, 14f, tilePaint)

        // 2. Viewfinder brackets
        if (bracketProgress > 0f) {
            bracketMeasures.forEach { pm ->
                bracketSegment.reset()
                pm.getSegment(0f, pm.length * bracketProgress, bracketSegment, true)
                canvas.drawPath(bracketSegment, bracketPaint)
            }
        }

        // 3. Center coin
        if (coinScale > 0f) {
            val saveCoin = canvas.save()
            canvas.scale(coinScale, coinScale, 24f, 24f)
            canvas.drawCircle(24f, 24f, 9f, coinPaint)
            canvas.restoreToCount(saveCoin)
        }

        // 4. Taka glyph
        if (glyphProgress > 0f) {
            glyphMeasures.forEach { pm ->
                glyphSegment.reset()
                pm.getSegment(0f, pm.length * glyphProgress, glyphSegment, true)
                canvas.drawPath(glyphSegment, glyphPaint)
            }
        }

        // 5. Camera snap flash
        if (flashAlpha > 0.01f) {
            flashPaint.alpha = (flashAlpha * 255).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(tileRect, 14f, 14f, flashPaint)
        }

        canvas.restoreToCount(saveRoot)
    }

    override fun onDetachedFromWindow() {
        cancelAnimation()
        super.onDetachedFromWindow()
    }
}
