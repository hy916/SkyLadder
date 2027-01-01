package com.github.kr328.clash.design.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Checkable

/**
 * 液态玻璃开关（对应视频第 4 个动效「液态玻璃开关」）
 *
 *  - 轻点圆钮：越过落点再弹回来（弹簧回弹）
 *  - 按住：白色圆钮鼓起、变透明成一颗玻璃珠，底下的槽边露出来
 *  - 拖动：蓝/灰分界跟着圆钮圆心走，颜色跟手；拖到半路松手，按圆心位置就近吸附
 */
class LiquidGlassSwitch @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LiquidSpringView(context, attrs, defStyleAttr), Checkable {

    fun interface OnCheckedChangeListener {
        fun onCheckedChanged(view: LiquidGlassSwitch, isChecked: Boolean)
    }

    private val density = context.resources.displayMetrics.density
    private val night = LiquidPalette.isNight(context)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var checkedState = false
    private var listener: OnCheckedChangeListener? = null

    // 0 = 关，1 = 开；拖动可短暂越界到 [-0.08, 1.08]
    private val posSpring = SpringParcel(0f, stiffness = 520f, dampingRatio = 0.56f)
    // 0 = 静止白圆钮，1 = 按住鼓起成玻璃
    private val pressSpring = SpringParcel(0f, stiffness = 620f, dampingRatio = 0.82f)

    private var touchActive = false
    private var dragging = false
    private var downX = 0f
    private var dragStartPos = 0f
    private var lastTouchX = 0f
    private var lastTouchTime = 0L
    private var dragVelocity = 0f

    private val trackRect = RectF()
    private val knobRect = RectF()
    private val clipPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val trackHeight = 26f * density
    private val trackInsetH = 3f * density
    private val trackInsetV = 5f * density
    private val knobRadiusBase = 11f * density

    init {
        isClickable = true
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        posSpring.snapTo(0f)
    }

    fun setOnCheckedChangeListener(l: OnCheckedChangeListener?) {
        listener = l
    }

    override fun isChecked(): Boolean = checkedState

    override fun setChecked(checked: Boolean) {
        if (checkedState == checked) return
        checkedState = checked
        posSpring.moveTo(if (checked) 1f else 0f)
        ensureAnimating()
        invalidate()
    }

    override fun toggle() {
        setChecked(!checkedState)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredW = (62f * density).toInt()
        val desiredH = (36f * density).toInt()
        setMeasuredDimension(
            resolveSize(desiredW, widthMeasureSpec),
            resolveSize(desiredH, heightMeasureSpec),
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        trackRect.set(
            trackInsetH,
            (h - trackHeight) / 2f,
            w - trackInsetH,
            (h + trackHeight) / 2f,
        )
    }

    private fun knobTravel(): Float {
        val r = knobRadiusBase
        return (trackRect.width() - 2f * r).coerceAtLeast(1f)
    }

    private fun knobCenterX(pos: Float): Float {
        return trackRect.left + knobRadiusBase + pos * knobTravel()
    }

    override fun onSpringFrame(dt: Float): Boolean {
        val posActive = posSpring.step(dt)
        val pressActive = pressSpring.step(dt)
        return posActive || pressActive
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                touchActive = true
                dragging = false
                downX = event.x
                lastTouchX = event.x
                lastTouchTime = event.eventTime
                dragVelocity = 0f
                dragStartPos = posSpring.value
                pressSpring.moveTo(1f)
                ensureAnimating()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!touchActive) return false
                val x = event.x
                val dx = x - downX
                val now = event.eventTime
                val dt = (now - lastTouchTime) / 1000f
                if (dt > 0f) {
                    val instant = (x - lastTouchX) / dt
                    dragVelocity = dragVelocity * 0.6f + instant * 0.4f
                }
                lastTouchX = x
                lastTouchTime = now

                if (!dragging && kotlin.math.abs(dx) > touchSlop) {
                    dragging = true
                    pressSpring.moveTo(1f)
                }
                if (dragging) {
                    val raw = dragStartPos + dx / knobTravel()
                    // 两端橡胶阻尼：越界越难拉
                    val clamped = when {
                        raw < 0f -> -rubber(raw)
                        raw > 1f -> 1f + rubber(raw - 1f)
                        else -> raw
                    }
                    posSpring.snapTo(clamped)
                    ensureAnimating()
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!touchActive) return false
                touchActive = false
                val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                val newChecked = if (dragging) {
                    !cancelled && posSpring.value > 0.5f
                } else {
                    !cancelled && !checkedState
                }
                val changed = newChecked != checkedState
                checkedState = newChecked
                posSpring.moveTo(if (checkedState) 1f else 0f)
                // 轻点/松开时给一点初速度，让「越过去再弹回来」更明显
                if (dragging) {
                    posSpring.velocity = (dragVelocity * 0.12f).coerceIn(-8f, 8f)
                }
                pressSpring.moveTo(0f)
                ensureAnimating()
                if (changed) {
                    listener?.onCheckedChanged(this, checkedState)
                } else {
                    performClick()
                }
                if (!dragging && !cancelled) performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun rubber(over: Float): Float {
        // tanh 风格软限幅，最多越界 0.09
        val k = 0.09f
        return k * (1f - kotlin.math.exp(-over / 0.22f))
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val pos = posSpring.value
        val press = pressSpring.value.coerceIn(0f, 1.15f)
        val progress = pos.coerceIn(0f, 1f)
        val radius = trackRect.height() / 2f

        // ---- 轨道底 ----
        clipPath.reset()
        clipPath.addRoundRect(trackRect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        // 关闭态：灰玻璃槽
        fillPaint.shader = null
        fillPaint.color = if (night) Color.argb(52, 255, 255, 255) else Color.argb(120, 140, 152, 168)
        canvas.drawRect(trackRect, fillPaint)

        // 开启态：品牌蓝渐变，分界线跟着圆钮圆心走
        val boundary = knobCenterX(pos)
        if (progress > 0.001f || pos > 0.001f) {
            val onStart = 0xFF56D4F2.toInt()
            val onEnd = 0xFF2E8CF0.toInt()
            fillPaint.shader = LinearGradient(
                trackRect.left, trackRect.top, trackRect.right, trackRect.bottom,
                onStart, onEnd, Shader.TileMode.CLAMP
            )
            canvas.drawRect(trackRect.left, trackRect.top, boundary, trackRect.bottom, fillPaint)
            fillPaint.shader = null
        }

        // 顶部内阴影：槽位的内凹感
        fillPaint.shader = LinearGradient(
            0f, trackRect.top, 0f, trackRect.top + trackRect.height() * 0.55f,
            Color.argb(52, 0, 0, 0), Color.argb(0, 0, 0, 0), Shader.TileMode.CLAMP
        )
        canvas.drawRect(trackRect, fillPaint)
        fillPaint.shader = null

        // 按住时：圆钮像一颗透镜，把分界线的颜色折弯、放大
        if (press > 0.02f) {
            val cx = boundary
            val cy = trackRect.centerY()
            fillPaint.shader = RadialGradient(
                cx, cy, knobRadiusBase * (1.9f + 0.5f * press),
                intArrayOf(
                    Color.argb((0.34f * press * 255).toInt().coerceIn(0, 255), 255, 255, 255),
                    Color.argb(0, 255, 255, 255),
                ),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, knobRadiusBase * (2.2f + 0.5f * press), fillPaint)
            fillPaint.shader = null
        }

        canvas.restore()

        // 槽边描边（按住时更明显）
        strokePaint.shader = null
        strokePaint.strokeWidth = 1.1f * density
        strokePaint.color = if (night) {
            Color.argb((0.30f + 0.35f * press).times(255).toInt().coerceIn(0, 255), 255, 255, 255)
        } else {
            Color.argb((0.30f + 0.30f * press).times(255).toInt().coerceIn(0, 255), 40, 56, 74)
        }
        canvas.drawRoundRect(trackRect, radius, radius, strokePaint)

        // ---- 圆钮 ----
        val cx = boundary
        val cy = trackRect.centerY()
        val r = knobRadiusBase * (1f + 0.30f * press)
        knobRect.set(cx - r, cy - r, cx + r, cy + r)

        // 投影
        shadowPaint.shader = RadialGradient(
            cx, cy + 1.5f * density, r * 1.22f,
            intArrayOf(Color.argb(70, 0, 10, 30), Color.argb(0, 0, 10, 30)),
            floatArrayOf(0.72f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy + 1.5f * density, r * 1.24f, shadowPaint)

        // 圆钮本体：按住时白色退掉 -> 透明玻璃珠
        val whiteAlpha = (1f - 0.74f * press).coerceIn(0.2f, 1f)
        fillPaint.shader = RadialGradient(
            cx - r * 0.35f, cy - r * 0.45f, r * 1.6f,
            intArrayOf(
                Color.argb((whiteAlpha * 255).toInt(), 255, 255, 255),
                Color.argb((whiteAlpha * 0.92f * 255).toInt(), 228, 236, 246),
            ),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.shader = null

        // 按住后的玻璃染色 + 弧面折射高光
        if (press > 0.02f) {
            val tint = if (progress > 0.15f) 0xFF48C8F0.toInt() else 0xFFB8C7D9.toInt()
            fillPaint.color = Color.argb((0.20f * press * 255).toInt().coerceIn(0, 255), Color.red(tint), Color.green(tint), Color.blue(tint))
            canvas.drawCircle(cx, cy, r, fillPaint)

            strokePaint.shader = null
            strokePaint.strokeWidth = 1.4f * density
            strokePaint.color = Color.argb((0.78f * press * 255).toInt().coerceIn(0, 255), 255, 255, 255)
            canvas.drawCircle(cx, cy, r - strokePaint.strokeWidth * 0.5f, strokePaint)

            // 左侧弧形亮边
            strokePaint.strokeWidth = 1.8f * density
            strokePaint.color = Color.argb((0.50f * press * 255).toInt().coerceIn(0, 255), 255, 255, 255)
            val arcRect = RectF(cx - r * 0.78f, cy - r * 0.78f, cx + r * 0.78f, cy + r * 0.78f)
            canvas.drawArc(arcRect, 150f, 80f, false, strokePaint)
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Switch"
        info.isCheckable = true
        info.isChecked = checkedState
    }
}
