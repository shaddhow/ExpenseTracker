package com.example.expensetracker

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ScrollView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.max

/**
 * Edge-to-edge helper.
 *
 * Android 15+ draws the app behind the status bar, gesture bar, and keyboard.
 * This adds those inset sizes as padding and automatically scrolls the focused
 * input field above the keyboard when it opens or focus moves.
 */
fun View.applySystemBarInsets(top: Boolean = true, bottom: Boolean = true) {
    val startLeft = paddingLeft
    val startTop = paddingTop
    val startRight = paddingRight
    val startBottom = paddingBottom
    val extraClearance = (24 * resources.displayMetrics.density).toInt()
    var imeOpen = false

    fun scrollToFocused() {
        if (!imeOpen) return
        val focused = findFocus() ?: return
        val scroll = (this as? ScrollView) ?: findFirstScrollView(this)
        if (scroll != null) {
            val rect = Rect(0, 0, focused.width, focused.height + extraClearance)
            try {
                scroll.offsetDescendantRectToMyCoords(focused, rect)
            } catch (_: IllegalArgumentException) {
                return
            }
            val visibleTop = scroll.scrollY + scroll.paddingTop
            val visibleBottom = scroll.scrollY + scroll.height - scroll.paddingBottom
            if (rect.bottom > visibleBottom) {
                scroll.smoothScrollBy(0, rect.bottom - visibleBottom)
            } else if (rect.top < visibleTop) {
                scroll.smoothScrollBy(0, rect.top - visibleTop)
            }
        } else {
            val rect = Rect(0, 0, focused.width, focused.height + extraClearance)
            focused.requestRectangleOnScreen(rect, false)
        }
    }

    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
        view.setPadding(
            startLeft + bars.left,
            startTop + if (top) bars.top else 0,
            startRight + bars.right,
            startBottom + if (bottom) max(bars.bottom, keyboard.bottom) else 0
        )

        imeOpen = keyboard.bottom > bars.bottom
        if (imeOpen) {
            // Run after layout updates ScrollView paddingBottom so visibleBottom is accurate.
            view.post { scrollToFocused() }
            view.postDelayed({ scrollToFocused() }, 120L)
        }
        insets
    }

    val focusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
        if (imeOpen && newFocus != null) {
            post { scrollToFocused() }
        }
    }
    viewTreeObserver.addOnGlobalFocusChangeListener(focusListener)

    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            ViewCompat.requestApplyInsets(v)
        }

        override fun onViewDetachedFromWindow(v: View) {
            v.viewTreeObserver.removeOnGlobalFocusChangeListener(focusListener)
        }
    })

    if (isAttachedToWindow) {
        ViewCompat.requestApplyInsets(this)
    }
}

private fun findFirstScrollView(root: View): ScrollView? {
    if (root is ScrollView) return root
    if (root is ViewGroup) {
        for (i in 0 until root.childCount) {
            findFirstScrollView(root.getChildAt(i))?.let { return it }
        }
    }
    return null
}
