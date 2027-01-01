package com.github.kr328.clash.design.view

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 小忆云梯 · 液态玻璃设计系统
 *
 * 视觉语言参考「6 种玻璃动效」：
 *  - 半透明磨砂底 + 边角高光描边 + 底部折边反光（窄边折射）
 *  - 深色壁纸下偏青蓝、浅色壁纸下偏暖白
 */
object LiquidPalette {
    const val BLUE = 0xFF2E8CF0.toInt()
    const val CYAN = 0xFF3FD8E8.toInt()
    const val TEAL = 0xFF15B5C4.toInt()
    const val GOLD = 0xFFF5C15C.toInt()
    const val RED = 0xFF7A1B1B.toInt()
    const val INK = 0xFF0A1420.toInt()

    private val nightCache = java.util.WeakHashMap<Context, Boolean>()

    fun isNight(context: Context): Boolean {
        nightCache[context]?.let { return it }
        // 以当前 Activity 实际套用的主题表面色为准，兼容应用内强制深色/浅色
        val surface = runCatching {
            val attrs = context.obtainStyledAttributes(intArrayOf(com.google.android.material.R.attr.colorSurface))
            try {
                attrs.getColor(0, 0)
            } finally {
                attrs.recycle()
            }
        }.getOrDefault(0)
        val night = if (surface != 0) {
            val luminance = (0.2126f * Color.red(surface) + 0.7152f * Color.green(surface) + 0.0722f * Color.blue(surface)) / 255f
            luminance < 0.45f
        } else {
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_MASK
        }
        nightCache[context] = night
        return night
    }

    fun primaryText(context: Context): Int =
        if (isNight(context)) 0xFFF3F8FF.toInt() else 0xFF172330.toInt()

    fun secondaryText(context: Context): Int =
        if (isNight(context)) 0xB8DCECFF.toInt() else 0xB0263444.toInt()

    fun accentFor(context: Context): Int =
        if (isNight(context)) 0xFF7CD4FF.toInt() else 0xFF2E8CF0.toInt()

    fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density
}

object LiquidGlassPainter {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val clipPath = Path()

    /**
     * 绘制一块液态玻璃面板。
     *
     * @param rect     目标区域
     * @param radius   圆角
     * @param night    是否深色模式
     * @param tint     可选强调色（玻璃染色）
     * @param intensity 高光强度（1f 为标准玻璃，>1f 更亮，0f 接近透明）
     * @param alpha    整体不透明度
     * @param borderAlpha 描边强度
     * @param fillScale 底色填充比例（1f 正常，0f 仅剩描边）
     */
    fun drawPanel(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        night: Boolean,
        tint: Int? = null,
        intensity: Float = 1f,
        alpha: Float = 1f,
        borderAlpha: Float = 1f,
        fillScale: Float = 1f,
        density: Float = 1f,
    ) {
        if (rect.width() <= 0f || rect.height() <= 0f || alpha <= 0.001f) return
        val safeRadius = radius.coerceAtMost(rect.height() / 2f)

        canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(rect, safeRadius, safeRadius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // 1. 磨砂底：自左上到右下的柔和渐变
        val baseAlpha = alpha * fillScale
        if (baseAlpha > 0.001f) {
            val start = if (night) Color.argb((0.22f * intensity * 255).toInt().coerceIn(0, 255), 255, 255, 255)
            else Color.argb((0.70f * intensity * 255).toInt().coerceIn(0, 255), 255, 255, 255)
            val center = if (night) Color.argb((0.055f * intensity * 255).toInt().coerceIn(0, 255), 255, 255, 255)
            else Color.argb((0.36f * intensity * 255).toInt().coerceIn(0, 255), 255, 255, 255)
            val end = if (night) Color.argb((0.15f * intensity * 255).toInt().coerceIn(0, 255), 255, 255, 255)
            else Color.argb((0.52f * intensity * 255).toInt().coerceIn(0, 255), 255, 255, 255)

            fillPaint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(start, center, end), floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
            )
            fillPaint.alpha = (baseAlpha * 255).toInt().coerceIn(0, 255)
            canvas.drawRect(rect, fillPaint)
            fillPaint.shader = null
            fillPaint.alpha = 255
        }

        // 2. 染色：从左下角弥散进来的品牌色光晕
        if (tint != null) {
            val cx = rect.left + rect.width() * 0.25f
            val cy = rect.bottom - rect.height() * 0.12f
            val glow = RadixGradientCache.get(
                cx, cy, max(rect.width(), rect.height()) * 0.95f,
                Color.argb((0.42f * alpha * 255).toInt().coerceIn(0, 255), Color.red(tint), Color.green(tint), Color.blue(tint)),
                Color.argb(0, Color.red(tint), Color.green(tint), Color.blue(tint))
            )
            fillPaint.shader = glow
            canvas.drawRect(rect, fillPaint)
            fillPaint.shader = null
        }

        // 3. 边角折光：底部窄边反光（把底下的纹理折弯的视觉暗示）
        if (baseAlpha > 0.001f) {
            val bandTop = rect.bottom - rect.height() * 0.36f
            val edgeStart = Color.argb(0, 255, 255, 255)
            val edgeEnd = Color.argb((0.18f * intensity * alpha * 255).toInt().coerceIn(0, 255), 255, 255, 255)
            fillPaint.shader = LinearGradient(
                0f, bandTop, 0f, rect.bottom,
                intArrayOf(edgeStart, edgeEnd), null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(rect.left, bandTop, rect.right, rect.bottom, fillPaint)
            fillPaint.shader = null
        }

        // 4. 左上角镜面高光
        if (baseAlpha > 0.001f) {
            val hx = rect.left + safeRadius * 0.9f
            val hy = rect.top + safeRadius * 0.4f
            fillPaint.shader = RadixGradientCache.get(
                hx, hy, max(safeRadius * 3.2f, rect.height() * 1.1f),
                Color.argb((0.30f * intensity * alpha * 255).toInt().coerceIn(0, 255), 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            )
            canvas.drawRect(rect, fillPaint)
            fillPaint.shader = null
        }

        canvas.restore()

        // 5. 描边：亮边在左上、暗边在右下，模拟玻璃边缘的折射高光
        val borderWidth = 1.15f * density
        if (borderAlpha > 0.001f) {
            val topAlpha = (((if (night) 0.88f else 0.95f) * borderAlpha) * 255f).toInt().coerceIn(0, 255)
            val midAlpha = ((0.10f * borderAlpha) * 255f).toInt().coerceIn(0, 255)
            val endAlpha = ((0.50f * borderAlpha) * 255f).toInt().coerceIn(0, 255)
            strokePaint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(
                    Color.argb(topAlpha, 255, 255, 255),
                    Color.argb(midAlpha, 255, 255, 255),
                    Color.argb(endAlpha, 255, 255, 255),
                ),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            strokePaint.strokeWidth = borderWidth
            val inset = borderWidth / 2f
            canvas.drawRoundRect(
                rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset,
                (safeRadius - inset).coerceAtLeast(0f), (safeRadius - inset).coerceAtLeast(0f),
                strokePaint
            )
            strokePaint.shader = null
        }
        if (!night) {
            strokePaint.shader = null
            strokePaint.color = Color.argb((0.10f * borderAlpha * 255).toInt().coerceIn(0, 255), 8, 20, 36)
            strokePaint.strokeWidth = 1f * density
            canvas.drawRoundRect(rect, safeRadius, safeRadius, strokePaint)
        }
    }

    /** 简单缓存 RadialGradient，避免每帧重新分配着色器带来的抖动。 */
    private object RadixGradientCache {
        private var lastKey: String? = null
        private var lastShader: RadialGradient? = null

        fun get(cx: Float, cy: Float, radius: Float, startColor: Int, endColor: Int): RadialGradient {
            val key = "${cx.toInt()}:${cy.toInt()}:${radius.toInt()}:$startColor:$endColor"
            if (key == lastKey && lastShader != null) return lastShader!!
            val shader = RadialGradient(cx, cy, radius.coerceAtLeast(1f), startColor, endColor, Shader.TileMode.CLAMP)
            lastKey = key
            lastShader = shader
            return shader
        }
    }
}

class LiquidGlassDrawable @JvmOverloads constructor(
    private val context: Context,
    private var radiusDp: Float = 20f,
    private var tint: Int? = null,
    private var intensity: Float = 1f,
    private var fillScale: Float = 1f,
) : Drawable() {
    private val rect = RectF()
    private var alphaValue: Int = 255

    fun setRadiusDp(value: Float) {
        radiusDp = value
        invalidateSelf()
    }

    fun setTintColor(value: Int?) {
        tint = value
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        rect.set(bounds)
        val density = context.resources.displayMetrics.density
        LiquidGlassPainter.drawPanel(
            canvas, rect, radiusDp * density,
            LiquidPalette.isNight(context), tint, intensity, alphaValue / 255f, 1f, fillScale
        )
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        // 不需要额外滤镜，保留接口
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

fun Context.liquidGlassDrawable(
    radiusDp: Float,
    tint: Int? = null,
    intensity: Float = 1f,
    fillScale: Float = 1f,
): LiquidGlassDrawable = LiquidGlassDrawable(this, radiusDp, tint, intensity, fillScale)

fun Context.liquidRippleDrawable(
    radiusDp: Float,
    tint: Int? = null,
    intensity: Float = 1f,
    fillScale: Float = 1f,
    rippleColor: Int = 0x2EFFFFFF,
): Drawable {
    val glass = LiquidGlassDrawable(this, radiusDp, tint, intensity, fillScale)
    val mask = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = LiquidPalette.dp(this@liquidRippleDrawable, radiusDp)
        setColor(Color.WHITE)
    }
    return RippleDrawable(ColorStateList.valueOf(rippleColor), glass, mask)
}

/** 给普通 View 套上一层液态玻璃背景。 */
fun View.applyLiquidGlassBackground(
    radiusDp: Float,
    tint: Int? = null,
    clickable: Boolean = false,
    intensity: Float = 1f,
    fillScale: Float = 1f,
) {
    background = if (clickable) {
        context.liquidRippleDrawable(radiusDp, tint, intensity, fillScale)
    } else {
        LiquidGlassDrawable(context, radiusDp, tint, intensity, fillScale)
    }
}

/** 给列表行类 View 在首次挂载时补上玻璃卡片的外边距（仅当布局未指定左右外边距时）。 */
fun View.ensureGlassRowMargins(horizontalDp: Float = 10f, verticalDp: Float = 5f) {
    val lp = layoutParams as? ViewGroup.MarginLayoutParams ?: return
    if (lp.leftMargin != 0 || lp.rightMargin != 0) return
    val density = context.resources.displayMetrics.density
    lp.leftMargin = (horizontalDp * density).toInt()
    lp.rightMargin = (horizontalDp * density).toInt()
    lp.topMargin = (verticalDp * density).toInt()
    lp.bottomMargin = (verticalDp * density).toInt()
    layoutParams = lp
}

/** 给图标染色（避免共享资源互相影响，先 mutate）。 */
fun Drawable?.tintLiquid(color: Int): Drawable? {
    return this?.mutate()?.apply { setTint(color) }
}

/** 简易弹簧积分器，用于「拉长—回弹」的物理动效。 */
class SpringParcel(
    var value: Float = 0f,
    var stiffness: Float = 380f,
    var dampingRatio: Float = 0.68f,
) {
    var target: Float = value
    var velocity: Float = 0f

    fun snapTo(v: Float, targetValue: Float = v) {
        value = v
        target = targetValue
        velocity = 0f
    }

    fun moveTo(v: Float) {
        target = v
    }

    fun step(dt: Float): Boolean {
        val damping = 2f * dampingRatio * sqrt(stiffness)
        val accel = -stiffness * (value - target) - damping * velocity
        velocity += accel * dt
        value += velocity * dt
        return abs(value - target) > 0.0006f || abs(velocity) > 0.002f
    }
}

/** 基于 Choreographer 的弹簧驱动 View 基类：子类只需在 onFrame 中推进各自的弹簧。 */
abstract class LiquidSpringView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback {
    private var animating = false
    private var lastFrameNs = 0L

    protected fun ensureAnimating() {
        if (!animating) {
            animating = true
            lastFrameNs = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    final override fun doFrame(frameTimeNanos: Long) {
        if (!animating) return
        val dt = if (lastFrameNs == 0L) 0.016f else ((frameTimeNanos - lastFrameNs) / 1_000_000_000f).coerceIn(0.004f, 0.032f)
        lastFrameNs = frameTimeNanos
        val keepGoing = onSpringFrame(dt)
        invalidate()
        if (keepGoing) {
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            animating = false
            lastFrameNs = 0L
        }
    }

    protected abstract fun onSpringFrame(dt: Float): Boolean

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        Choreographer.getInstance().removeFrameCallback(this)
        animating = false
        lastFrameNs = 0L
    }
}
