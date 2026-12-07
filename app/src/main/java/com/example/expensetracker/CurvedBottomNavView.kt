package com.example.expensetracker

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import kotlin.math.pow

/**
 * Floating 36dp-rounded pill bottom navigation bar with a raised 56dp lime active puck
 * and translucent lime halo ring, matching the HTML design.
 */
class CurvedBottomNavView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private class Item(@DrawableRes val icon: Int, val label: String)

    private val items = listOf(
        Item(R.drawable.ic_nav_home, "Home"),
        Item(R.drawable.ic_nav_history, "History"),
        Item(R.drawable.ic_nav_analytics, "Analytics"),
        Item(R.drawable.ic_nav_profile, "Profile")
    )

    // Even 4-column grid matching CSS grid-template-columns: repeat(4, 1fr)
    private val centerFractions = floatArrayOf(0.125f, 0.375f, 0.625f, 0.875f)

    var onItemSelected: ((Int) -> Unit)? = null
    var onItemReselected: ((Int) -> Unit)? = null

    var selectedIndex = 0
        private set

    private val density = resources.displayMetrics.density
    private fun dp(value: Float) = value * density

    private val barHeight = dp(72f)
    private val topSpace = dp(22f)
    private val bottomSpace = dp(10f)
    private val cornerRadius = dp(36f)
    private val puckSize = dp(56f)
    private val puckRaise = dp(16f)
    private val iconSize = dp(24f).toInt()
    private val tabHitWidth = dp(64f)
    private val tabHeight = dp(52f)

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.nav_bar)
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = ContextCompat.getColor(context, R.color.nav_bar_stroke)
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        val isDark = UserManager.isDarkMode(context)
        color = if (isDark) Color.argb(110, 0, 0, 0) else Color.argb(26, 15, 23, 42)
        maskFilter = BlurMaskFilter(dp(14f), BlurMaskFilter.Blur.NORMAL)
    }
    private val limeColor = ContextCompat.getColor(context, R.color.lime)
    private val haloRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(6f)
        color = Color.argb(64, Color.red(limeColor), Color.green(limeColor), Color.blue(limeColor))
    }

    private val barRect = RectF()
    private val tabViews = ArrayList<ImageView>()
    private val puck = FrameLayout(context)
    private val puckIcon = ImageView(context)

    private var puckX = 0f
    private var animator: ValueAnimator? = null
    private val cubicEaseOut = TimeInterpolator { t -> 1f - (1f - t).pow(3) }

    private val inactiveTint = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.nav_icon_inactive))
    private val activeTint = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.nav_icon_active))

    init {
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(false)

        items.forEachIndexed { index, item ->
            val padH = ((tabHitWidth - iconSize) / 2).toInt()
            val padV = ((tabHeight - iconSize) / 2).toInt()
            val tab = ImageView(context).apply {
                setImageResource(item.icon)
                imageTintList = inactiveTint
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(padH, padV, padH, padV)
                contentDescription = item.label
                isClickable = true
                isFocusable = true
                background = null
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onTabClicked(index)
                }
            }
            tabViews.add(tab)
            addView(tab, LayoutParams(0, 0))
        }

        puck.apply {
            setBackgroundResource(R.drawable.bg_nav_puck)
            elevation = dp(4f)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        puckIcon.apply {
            setImageResource(items[0].icon)
            imageTintList = activeTint
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        puck.addView(puckIcon, LayoutParams(iconSize, iconSize, Gravity.CENTER))
        addView(puck, LayoutParams(puckSize.toInt(), puckSize.toInt()))

        updateTabIconVisibility(animate = false)
    }

    fun select(index: Int, animate: Boolean = true, notify: Boolean = false) {
        require(index in items.indices) { "Tab index out of range: $index" }
        val changed = index != selectedIndex
        selectedIndex = index
        puckIcon.setImageResource(items[index].icon)
        updateTabIconVisibility(animate)

        if (width > 0) {
            movePuckTo(width * centerFractions[index], animate)
        }
        if (notify && changed) onItemSelected?.invoke(index)
    }

    private fun onTabClicked(index: Int) {
        if (index == selectedIndex) {
            onItemReselected?.invoke(index)
            return
        }
        select(index, animate = true, notify = true)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val totalHeight = (topSpace + barHeight + bottomSpace).toInt()
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(totalHeight, MeasureSpec.EXACTLY))
        val tabSpecW = MeasureSpec.makeMeasureSpec(tabHitWidth.toInt(), MeasureSpec.EXACTLY)
        val tabSpecH = MeasureSpec.makeMeasureSpec(tabHeight.toInt(), MeasureSpec.EXACTLY)
        tabViews.forEach { it.measure(tabSpecW, tabSpecH) }
        val puckSpec = MeasureSpec.makeMeasureSpec(puckSize.toInt(), MeasureSpec.EXACTLY)
        puck.measure(puckSpec, puckSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val w = right - left
        val tabTop = (topSpace + (barHeight - tabHeight) / 2f).toInt()
        tabViews.forEachIndexed { index, tab ->
            val cx = w * centerFractions[index]
            val l = (cx - tabHitWidth / 2).toInt()
            tab.layout(l, tabTop, l + tabHitWidth.toInt(), tabTop + tabHeight.toInt())
        }
        val puckTop = (topSpace - puckRaise).toInt()
        puck.layout(0, puckTop, puckSize.toInt(), puckTop + puckSize.toInt())
        if (puckX == 0f && w > 0) {
            puckX = w * centerFractions[selectedIndex]
        }
        positionPuck()
    }

    private fun movePuckTo(target: Float, animate: Boolean) {
        animator?.cancel()
        if (!animate) {
            puckX = target
            positionPuck()
            invalidate()
            return
        }
        val start = puckX
        animator = ValueAnimator.ofFloat(start, target).apply {
            duration = 280L
            interpolator = cubicEaseOut
            addUpdateListener {
                puckX = it.animatedValue as Float
                positionPuck()
                invalidate()
            }
            start()
        }
        puckIcon.animate().cancel()
        puckIcon.scaleX = 0.78f
        puckIcon.scaleY = 0.78f
        puckIcon.animate().scaleX(1f).scaleY(1f).setDuration(240L)
            .setInterpolator(OvershootInterpolator(1.5f)).start()
    }

    private fun positionPuck() {
        puck.translationX = puckX - puckSize / 2
    }

    private fun updateTabIconVisibility(animate: Boolean) {
        tabViews.forEachIndexed { index, tab ->
            val target = if (index == selectedIndex) 0f else 1f
            tab.isSelected = index == selectedIndex
            if (animate) {
                tab.animate().alpha(target).setDuration(140L).start()
            } else {
                tab.animate().cancel()
                tab.alpha = target
            }
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (width > 0) {
            barRect.set(0f, topSpace, width.toFloat(), topSpace + barHeight)

            // Soft diffused shadow below the floating pill
            canvas.save()
            canvas.translate(0f, dp(4f))
            canvas.drawRoundRect(barRect, cornerRadius, cornerRadius, shadowPaint)
            canvas.restore()

            // Pill surface + 1dp subtle border
            canvas.drawRoundRect(barRect, cornerRadius, cornerRadius, barPaint)
            canvas.drawRoundRect(barRect, cornerRadius, cornerRadius, strokePaint)

            // Translucent lime halo ring around the raised puck (drawn before children so puck sits cleanly inside)
            val puckCenterY = topSpace - puckRaise + puckSize / 2f
            canvas.drawCircle(puckX, puckCenterY, puckSize / 2f + dp(3f), haloRingPaint)
        }
        super.dispatchDraw(canvas)
    }
}
