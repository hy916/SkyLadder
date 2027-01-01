package com.github.kr328.clash.design.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.github.kr328.clash.design.R
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * 小忆云梯 · 灵动岛状态胶囊（对应视频第 6 个动效「灵动岛来电」）
 *
 *  - 收起时是一颗纯黑胶囊；点一下从中间向两侧撑开成玻璃面板
 *  - 越展开越透出底下的壁纸，圆角边上才出现细细的反光
 *  - 左边品牌头像与状态文字先出现，右边两颗圆钮晚一拍弹出来
 *  - 按住圆钮会缩小，松手整片玻璃收回去并执行对应动作
 */
class LiquidIslandStatusCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LiquidSpringView(context, attrs, defStyleAttr) {

    private val density = context.resources.displayMetrics.density
    private val night = LiquidPalette.isNight(context)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val expand = SpringParcel(0f, stiffness = 310f, dampingRatio = 0.68f)
    private val buttonPress = SpringParcel(0f, stiffness = 620f, dampingRatio = 0.80f)

    var running: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
                if (running) ensureAnimating()
            }
        }

    var text: CharSequence? = null
        set(value) {
            field = value
            invalidate()
        }

    var subtext: CharSequence? = null
        set(value) {
            field = value
            invalidate()
        }

    var onToggle: (() -> Unit)? = null
    var onOpenProxy: (() -> Unit)? = null

    private val collapsedRect = RectF()
    private val panelRect = RectF()
    private val currentRect = RectF()
    private val btnRect = RectF()
    private val avatarRect = RectF()
    private val clipPath = Path()

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13.5f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11f * density
    }
    private val bigTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 15.5f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val markDrawable: Drawable? = context.getDrawable(R.drawable.ic_xiaoyi_mark)?.mutate()
    private val powerDrawable: Drawable? = context.getDrawable(R.drawable.ic_baseline_power)?.mutate()
    private val appsDrawable: Drawable? = context.getDrawable(R.drawable.ic_baseline_apps)?.mutate()

    private val collapsedW = 152f * density
    private val collapsedH = 44f * density
    private val panelMarginH = 14f * density
    private val panelH = 112f * density
    private val avatarSize = 40f * density
    private val buttonSize = 44f * density

    private var touchActive = false
    private var pressedButton = -1
    private var downX = 0f
    private var downY = 0f
    private var pulseTime = 0f
    private var actionFired = false

    private val handler = Handler(Looper.getMainLooper())
    private val longPressCollapse = Runnable {
        if (pressedButton >= 0) {
            actionFired = true
            collapse()
        }
    }

    init {
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = (panelH + 24f * density).toInt()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(desiredH, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val cx = w / 2f
        val cy = h / 2f
        collapsedRect.set(cx - collapsedW / 2f, cy - collapsedH / 2f, cx + collapsedW / 2f, cy + collapsedH / 2f)
        val top = (h - panelH) / 2f
        panelRect.set(panelMarginH, top, w - panelMarginH, top + panelH)
    }

    fun expand() {
        expand.moveTo(1f)
        expand.velocity = 1.5f
        ensureAnimating()
    }

    fun collapse() {
        handler.removeCallbacks(longPressCollapse)
        pressedButton = -1
        buttonPress.moveTo(0f)
        expand.moveTo(0f)
        ensureAnimating()
    }

    override fun onSpringFrame(dt: Float): Boolean {
        val a = expand.step(dt)
        val b = buttonPress.step(dt)
        if (running) {
            pulseTime += dt
            if (pulseTime > 10f) pulseTime = 0f
        }
        return a || b || running
    }

    private fun isExpanded(): Boolean = expand.target > 0.5f

    private fun buttonCenter(index: Int): Pair<Float, Float> {
        val cy = panelRect.centerY()
        val secondX = panelRect.right - 20f * density - buttonSize / 2f
        val firstX = secondX - buttonSize - 12f * density
        return (if (index == 0) firstX else secondX) to cy
    }

    private fun hitButton(x: Float, y: Float): Int {
        if (expand.value < 0.7f) return -1
        for (i in 0..1) {
            val (bx, by) = buttonCenter(i)
            if (hypot(x - bx, y - by) <= buttonSize * 0.62f) return i
        }
        return -1
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                actionFired = false
                if (!isExpanded()) {
                    touchActive = true
                    // 收起态轻点任意位置都可展开
                    return true
                }
                val hit = hitButton(event.x, event.y)
                if (hit >= 0) {
                    touchActive = true
                    pressedButton = hit
                    buttonPress.moveTo(1f)
                    ensureAnimating()
                    handler.postDelayed(longPressCollapse, 320L)
                } else {
                    // 点面板空白处直接收回
                    touchActive = false
                    if (currentRect.contains(event.x, event.y)) {
                        collapse()
                    } else {
                        collapse()
                    }
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!touchActive) return true
                if (isExpanded() && pressedButton >= 0) {
                    val hit = hitButton(event.x, event.y)
                    if (hit != pressedButton) {
                        pressedButton = hit
                        buttonPress.moveTo(0f)
                        handler.removeCallbacks(longPressCollapse)
                    }
                } else if (!isExpanded()) {
                    if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                        touchActive = false
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressCollapse)
                val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                if (!touchActive) return true
                touchActive = false
                if (!isExpanded()) {
                    if (!cancelled && !actionFired) expand()
                    return true
                }
                val idx = pressedButton
                pressedButton = -1
                buttonPress.moveTo(0f)
                ensureAnimating()
                if (!cancelled && idx >= 0 && !actionFired && hitButton(event.x, event.y) == idx) {
                    actionFired = true
                    val action = if (idx == 0) onToggle else onOpenProxy
                    handler.postDelayed({
                        action?.invoke()
                        collapse()
                    }, 70L)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(longPressCollapse)
    }

    override fun onDraw(canvas: Canvas) {
        if (collapsedRect.width() <= 0f) return
        val e = expand.value.coerceIn(0f, 1.08f)

        // 胶囊 -> 面板 的形变
        currentRect.set(
            collapsedRect.left + (panelRect.left - collapsedRect.left) * e,
            collapsedRect.top + (panelRect.top - collapsedRect.top) * e,
            collapsedRect.right + (panelRect.right - collapsedRect.right) * e,
            collapsedRect.bottom + (panelRect.bottom - collapsedRect.bottom) * e,
        )
        val radius = (collapsedH / 2f) + (34f * density - collapsedH / 2f) * e.coerceIn(0f, 1f)
        val cx = currentRect.centerX()
        val cy = currentRect.centerY()

        // 1. 黑色胶囊底：越展开越淡
        val blackAlpha = (1f - 0.68f * e.coerceIn(0f, 1f)).coerceIn(0f, 1f)
        paint.color = Color.argb((blackAlpha * 255).toInt(), 5, 8, 13)
        canvas.drawRoundRect(currentRect, radius, radius, paint)

        // 2. 展开后叠上的玻璃层与圆角细反光
        val accent = if (running) 0xFF2EA8D8.toInt() else 0xFF5B6D88.toInt()
        if (e > 0.02f) {
            LiquidGlassPainter.drawPanel(
                canvas, currentRect, radius, night,
                tint = accent,
                intensity = 1.22f,
                alpha = (e * 1.25f).coerceIn(0f, 1f),
                borderAlpha = (e * 1.35f).coerceIn(0f, 1f),
                fillScale = (0.25f + 0.75f * e).coerceIn(0f, 1f),
                density = density
            )
        } else {
            // 收起时也给一条极细的暗边，避免黑胶囊和深色壁纸糊在一起
            paint.color = Color.argb(46, 255, 255, 255)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f * density
            canvas.drawRoundRect(currentRect, radius, radius, paint)
            paint.style = Paint.Style.FILL
        }

        // 3. 收起态内容
        val collapsedAlpha = (1f - e * 2.6f).coerceIn(0f, 1f)
        if (collapsedAlpha > 0.01f) {
            val title = text?.toString() ?: ""
            titlePaint.color = Color.WHITE
            titlePaint.alpha = (collapsedAlpha * 255).toInt().coerceIn(0, 255)
            titlePaint.textAlign = Paint.Align.LEFT
            val dotR = 4f * density
            val textW = titlePaint.measureText(title)
            val waveW = if (running) 22f * density else 0f
            val totalW = dotR * 2 + 8f * density + textW + waveW
            val startX = cx - totalW / 2f
            val dotColor = if (running) 0xFF4BE0F0.toInt() else 0xFF8A97A8.toInt()
            paint.color = Color.argb((collapsedAlpha * 255).toInt(), Color.red(dotColor), Color.green(dotColor), Color.blue(dotColor))
            canvas.drawCircle(startX + dotR, cy, dotR, paint)
            if (running) {
                // 呼吸光晕
                val pulse = (kotlin.math.sin(pulseTime * 3.2f) + 1f) / 2f
                paint.color = Color.argb(((1f - pulse) * 90 * collapsedAlpha).toInt().coerceIn(0, 255), Color.red(dotColor), Color.green(dotColor), Color.blue(dotColor))
                canvas.drawCircle(startX + dotR, cy, dotR * (1.4f + pulse * 1.1f), paint)
            }
            val baseline = cy - (titlePaint.descent() + titlePaint.ascent()) / 2f
            canvas.drawText(title, startX + dotR * 2 + 8f * density, baseline, titlePaint)
            if (running) {
                // 灵动岛声波小竖条
                val waveLeft = startX + totalW - waveW
                val barW = 2.6f * density
                for (i in 0 until 4) {
                    val phase = pulseTime * (4.2f + i * 0.7f) + i * 0.9f
                    val amp = (kotlin.math.sin(phase) * 0.5f + 0.5f)
                    val barH = (4f + 12f * amp) * density
                    paint.color = Color.argb((collapsedAlpha * 230).toInt().coerceIn(0, 255), 122, 228, 255)
                    val bx = waveLeft + i * (barW + 2f * density)
                    canvas.drawRoundRect(bx, cy - barH / 2f, bx + barW, cy + barH / 2f, barW / 2f, barW / 2f, paint)
                }
            }
        }

        // 4. 展开态内容
        if (e > 0.30f) {
            // 4.1 左侧：品牌头像 + 状态文字（先出现）
            val revealA = ((e - 0.34f) / 0.34f).coerceIn(0f, 1f)
            val aAlpha = (revealA * 255).toInt().coerceIn(0, 255)
            val avatarLeft = panelRect.left + 18f * density
            val avatarTop = cy - avatarSize / 2f
            avatarRect.set(avatarLeft, avatarTop, avatarLeft + avatarSize, avatarTop + avatarSize)

            canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(avatarRect, avatarSize / 2f, avatarSize / 2f, Path.Direction.CW)
            canvas.clipPath(clipPath)
            markDrawable?.let { d ->
                d.setBounds(avatarRect.left.toInt(), avatarRect.top.toInt(), avatarRect.right.toInt(), avatarRect.bottom.toInt())
                d.alpha = aAlpha
                d.draw(canvas)
            }
            canvas.restore()
            // 头像描边
            paint.color = Color.argb((aAlpha * 0.5f).toInt(), 255, 255, 255)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f * density
            canvas.drawRoundRect(avatarRect, avatarSize / 2f, avatarSize / 2f, paint)
            paint.style = Paint.Style.FILL

            val textLeft = avatarLeft + avatarSize + 12f * density
            val buttonsLeft = panelRect.right - 20f * density - buttonSize * 2f - 12f * density - 8f * density
            canvas.save()
            canvas.clipRect(textLeft, panelRect.top, buttonsLeft, panelRect.bottom)
            val titleText = text?.toString() ?: ""
            bigTitlePaint.color = Color.argb(aAlpha, 255, 255, 255)
            bigTitlePaint.textAlign = Paint.Align.LEFT
            val titleY = cy - 4f * density
            canvas.drawText(titleText, textLeft, titleY, bigTitlePaint)
            val subText = subtext?.toString() ?: ""
            smallPaint.color = Color.argb((aAlpha * 0.72f).toInt().coerceIn(0, 255), 226, 238, 250)
            smallPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(subText, textLeft, titleY + 18f * density, smallPaint)
            canvas.restore()

            // 4.2 右侧：两颗圆钮（晚一拍，带一点回弹地弹出来）
            val press = buttonPress.value.coerceIn(0f, 1f)
            for (i in 0..1) {
                val startAt = if (i == 0) 0.58f else 0.68f
                val revealB = ((e - startAt) / 0.26f).coerceIn(0f, 1f)
                if (revealB <= 0.01f) continue
                val overshoot = easeOutBack(revealB)
                val scale = (overshoot * (1f - 0.16f * press)).coerceIn(0f, 1.15f)
                val (bx, by) = buttonCenter(i)
                val r = buttonSize / 2f * scale
                if (r <= 0.5f) continue
                val bAlpha = (revealB * 255).toInt().coerceIn(0, 255)

                // 圆形按钮底
                if (i == 0) {
                    val startColor = if (running) 0xFFFF7A6B.toInt() else 0xFF35A8FF.toInt()
                    val endColor = if (running) 0xFFE0465A.toInt() else 0xFF2569F0.toInt()
                    paint.shader = LinearGradient(bx - r, by - r, bx + r, by + r, startColor, endColor, Shader.TileMode.CLAMP)
                    paint.alpha = bAlpha
                    canvas.drawCircle(bx, by, r, paint)
                    paint.shader = null
                    paint.alpha = 255
                } else {
                    LiquidGlassPainter.drawPanel(
                        canvas, RectF(bx - r, by - r, bx + r, by + r), r, night,
                        tint = null, intensity = 1.5f, alpha = revealB, borderAlpha = revealB * 1.2f, density = density
                    )
                    paint.color = Color.argb((60 * revealB).toInt(), 255, 255, 255)
                    canvas.drawCircle(bx, by, r, paint)
                }
                // 按钮内图标
                val icon = if (i == 0) powerDrawable else appsDrawable
                val iconSize = buttonSize * 0.48f * scale
                icon?.let {
                    btnRect.set(bx - iconSize / 2f, by - iconSize / 2f, bx + iconSize / 2f, by + iconSize / 2f)
                    it.setBounds(btnRect.left.toInt(), btnRect.top.toInt(), btnRect.right.toInt(), btnRect.bottom.toInt())
                    it.setTint(Color.WHITE)
                    it.alpha = bAlpha
                    it.draw(canvas)
                }
                // 细描边
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1f * density
                paint.color = Color.argb((110 * revealB).toInt(), 255, 255, 255)
                canvas.drawCircle(bx, by, r - 0.5f * density, paint)
                paint.style = Paint.Style.FILL
            }
        }
    }

    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val x = t - 1f
        return 1f + c3 * x * x * x + c1 * x * x
    }
}
