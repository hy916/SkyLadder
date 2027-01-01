package com.github.kr328.clash.design.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.annotation.AttrRes
import androidx.annotation.StyleRes

/**
 * 悬浮玻璃顶栏（对应视频第 5 个动效「浏览器悬浮地址栏」）
 *
 *  - 常态：一条悬浮在壁纸上的玻璃胶囊
 *  - 页面滚动后：两侧先往中间靠拢，栏身同时变窄、往下沉，收成一条更短的玻璃胶囊
 */
class ActivityBarLayout @JvmOverloads constructor(
    context: Context,
    attributeSet: AttributeSet? = null,
    @AttrRes defStyleAttr: Int = 0,
    @StyleRes defStyleRes: Int = 0
) : FrameLayout(context, attributeSet, defStyleAttr, defStyleRes) {
    private val density = context.resources.displayMetrics.density
    private val night = LiquidPalette.isNight(context)
    private val glassRect = RectF()
    private var condense = 0f
    private var animator: ValueAnimator? = null

    /** 是否已收窄（页面发生滚动时置为 true）。 */
    var condensed: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            animateCondense(if (value) 1f else 0f)
        }

    private var contentAlpha: Float = 1f
        set(value) {
            field = value
            for (i in 0 until childCount) {
                getChildAt(i)?.alpha = value
            }
        }

    init {
        alpha = 1f
        background = null
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    private fun animateCondense(target: Float) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(condense, target).apply {
            duration = 280L
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener {
                condense = it.animatedValue as Float
                contentAlpha = 1f - 0.18f * condense
                invalidate()
            }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        contentAlpha = 1f - 0.18f * condense
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val marginExpand = 12f * density
        val pullIn = 54f * density * condense
        val top = paddingTop + 4f * density + 4f * density * condense
        val bottom = h - 6f * density - 4f * density * condense
        val left = marginExpand + pullIn
        val right = w - marginExpand - pullIn
        if (right - left < 40f * density) return

        glassRect.set(left, top, right, bottom)
        val radius = glassRect.height() / 2f
        LiquidGlassPainter.drawPanel(
            canvas, glassRect, radius, night,
            tint = if (night) 0xFF2677D9.toInt() else 0xFF5AA7FF.toInt(),
            intensity = 1.06f + 0.10f * condense,
            alpha = 1f - 0.15f * condense,
            borderAlpha = 1f,
            density = density,
        )
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        super.dispatchTouchEvent(ev)

        return true
    }
}
