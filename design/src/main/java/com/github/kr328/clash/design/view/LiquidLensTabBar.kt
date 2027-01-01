package com.github.kr328.clash.design.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.min

/**
 * 液态玻璃镜片标签栏（对应视频第 3 个动效「相机滤镜滑选」）
 *
 *  - 镜片滑过文字时，镜内笔画放大并变成金色，镜外保持原色，亮边可以停在半个字中间
 *  - 按住镜片先鼓起来；拖动越快镜片越扁越长；松手吸附到最近标签并回弹
 *  - 支持 ViewPager 联动：外部切换页面时镜片也会滑过去
 */
class LiquidLensTabBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LiquidSpringView(context, attrs, defStyleAttr) {

    fun interface OnTabSelectedListener {
        fun onTabSelected(index: Int)
    }

    private val density = context.resources.displayMetrics.density
    private val night = LiquidPalette.isNight(context)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var titles: List<CharSequence> = emptyList()
    private var selectedIndex = 0
    private var listener: OnTabSelectedListener? = null

    private val lensX = SpringParcel(0f, stiffness = 430f, dampingRatio = 0.62f)
    private val stretch = SpringParcel(1f, stiffness = 540f, dampingRatio = 0.50f)
    private val press = SpringParcel(0f, stiffness = 680f, dampingRatio = 0.86f)

    private var touchActive = false
    private var dragging = false
    private var downX = 0f
    private var downLensX = 0f
    private var lastX = 0f
    private var lastTime = 0L
    private var velocityX = 0f

    private val dockRect = RectF()
    private val lensRect = RectF()
    private val clipPath = Path()
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textSizes = mutableListOf<Float>()

    private val marginH = 16f * density
    private val marginV = 5f * density
    private val dockHeight = 44f * density
    private val baseTextSize = 13.5f * density

    init {
        isClickable = true
    }

    fun setTitles(list: List<String>) {
        titles = list
        selectedIndex = selectedIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        requestLayout()
        invalidate()
    }

    fun setOnTabSelectedListener(l: OnTabSelectedListener?) {
        listener = l
    }

    fun select(index: Int, animate: Boolean = true) {
        if (titles.isEmpty()) return
        val coerced = index.coerceIn(0, titles.lastIndex)
        selectedIndex = coerced
        if (animate) {
            lensX.moveTo(slotCenter(coerced))
            stretch.moveTo(1f)
            ensureAnimating()
        } else {
            lensX.snapTo(slotCenter(coerced))
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = (dockHeight + marginV * 2f).toInt()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(desiredH, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        dockRect.set(marginH, marginV, w - marginH, h - marginV)
        recomputeTextSizes()
        if (titles.isNotEmpty()) lensX.snapTo(slotCenter(selectedIndex))
    }

    private fun recomputeTextSizes() {
        textSizes.clear()
        val slotW = slotWidth()
        for (t in titles) {
            selectedPaint.textSize = baseTextSize
            val width = selectedPaint.measureText(t.toString())
            val fit = if (width > slotW * 0.82f) baseTextSize * (slotW * 0.82f / width) else baseTextSize
            textSizes.add(fit.coerceAtLeast(10f * density))
        }
    }

    private fun slotWidth(): Float = if (titles.isEmpty()) dockRect.width() else dockRect.width() / titles.size

    private fun slotCenter(index: Int): Float = dockRect.left + slotWidth() * (index + 0.5f)

    private fun nearestIndex(x: Float): Int {
        if (titles.isEmpty()) return 0
        var best = 0
        var bestDist = Float.MAX_VALUE
        for (i in titles.indices) {
            val d = abs(x - slotCenter(i))
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    override fun onSpringFrame(dt: Float): Boolean {
        val a = lensX.step(dt)
        val b = stretch.step(dt)
        val c = press.step(dt)
        return a || b || c
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (titles.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                touchActive = true
                dragging = false
                downX = event.x
                downLensX = lensX.value
                lastX = event.x
                lastTime = event.eventTime
                velocityX = 0f
                press.moveTo(1f)
                ensureAnimating()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!touchActive) return false
                val x = event.x
                val dx = x - downX
                val now = event.eventTime
                val dt = (now - lastTime) / 1000f
                if (dt > 0f) {
                    val instant = (x - lastX) / dt
                    velocityX = velocityX * 0.55f + instant * 0.45f
                }
                lastX = x
                lastTime = now
                if (!dragging && abs(dx) > touchSlop) dragging = true
                if (dragging) {
                    val minC = dockRect.left + 14f * density
                    val maxC = dockRect.right - 14f * density
                    val raw = downLensX + dx
                    val clamped = when {
                        raw < minC -> minC - rubber(minC - raw)
                        raw > maxC -> maxC + rubber(raw - maxC)
                        else -> raw
                    }
                    lensX.snapTo(clamped)
                    // 往右拖镜片变扁（宽而矮），回拉收窄
                    val flat = 1f + (abs(velocityX) * 0.00045f).coerceIn(0f, 0.45f)
                    stretch.snapTo(flat)
                    ensureAnimating()
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!touchActive) return false
                touchActive = false
                val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                press.moveTo(0f)
                stretch.moveTo(1f)
                if (!cancelled) {
                    val target = if (dragging) nearestIndex(lensX.value) else nearestIndex(event.x)
                    val changed = target != selectedIndex
                    selectedIndex = target
                    lensX.moveTo(slotCenter(target))
                    lensX.velocity = (velocityX * 0.10f).coerceIn(-7f, 7f)
                    if (changed) listener?.onTabSelected(target)
                    if (!dragging) performClick()
                } else {
                    lensX.moveTo(slotCenter(selectedIndex))
                }
                ensureAnimating()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun rubber(over: Float): Float =
        0.08f * density * (1f - kotlin.math.exp(-over / (0.28f * density)))

    override fun onDraw(canvas: Canvas) {
        if (titles.isEmpty() || dockRect.width() <= 0f) return
        if (textSizes.size != titles.size) recomputeTextSizes()

        val dockRadius = dockRect.height() / 2f
        val s = stretch.value.coerceIn(0.85f, 1.55f)
        val p = press.value.coerceIn(0f, 1.15f)

        // 底座：一层薄玻璃
        LiquidGlassPainter.drawPanel(
            canvas, dockRect, dockRadius, night,
            tint = 0xFF1FA9C9.toInt(), intensity = 0.85f, density = density
        )

        val slotW = slotWidth()
        val cy = dockRect.centerY()
        val baseLensW = slotW * 0.92f
        val baseLensH = dockRect.height() - 8f * density
        val lensW = baseLensW * s
        val lensH = baseLensH * (1f - 0.18f * (s - 1f)) * (1f + 0.06f * p)
        val cx = lensX.value.coerceIn(dockRect.left + lensW / 2f - 4f * density, dockRect.right - lensW / 2f + 4f * density)
        lensRect.set(cx - lensW / 2f, cy - lensH / 2f, cx + lensW / 2f, cy + lensH / 2f)

        val lensActive = nearestIndex(lensX.value)
        val lensTextColor = if (night) LiquidPalette.GOLD else 0xFFB26A00.toInt()
        val primary = LiquidPalette.primaryText(context)
        val secondary = LiquidPalette.secondaryText(context)

        // 底层文字：镜片外的部分保持原色
        for (i in titles.indices) {
            val tp = if (i == selectedIndex) selectedPaint else labelPaint
            tp.textSize = textSizes[i]
            tp.color = if (i == selectedIndex) primary else secondary
            val baseline = cy - (tp.descent() + tp.ascent()) / 2f
            canvas.drawText(titles[i].toString(), slotCenter(i), baseline, tp)
        }

        // 镜片玻璃
        val goldTint = 0xFFF5B84C.toInt()
        LiquidGlassPainter.drawPanel(
            canvas, lensRect, lensH / 2f, night,
            tint = goldTint, intensity = 1.42f + 0.10f * (s - 1f), density = density
        )

        // 镜内：放大 1.14 倍并把笔画染成金色（亮边压在半个字上时就会分出里外两种颜色）
        clipPath.reset()
        clipPath.addRoundRect(lensRect, lensH / 2f, lensH / 2f, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)
        val zoom = 1.14f + 0.04f * (s - 1f)
        canvas.translate(cx, cy)
        canvas.scale(zoom, zoom)
        canvas.translate(-cx, -cy)
        for (i in titles.indices) {
            selectedPaint.textSize = textSizes[i]
            selectedPaint.color = lensTextColor
            val baseline = cy - (selectedPaint.descent() + selectedPaint.ascent()) / 2f
            canvas.drawText(titles[i].toString(), slotCenter(i), baseline, selectedPaint)
        }
        // 顶部镜面反光
        glassPaint.shader = android.graphics.LinearGradient(
            0f, lensRect.top, 0f, lensRect.bottom,
            intArrayOf(Color.argb((46 + 40 * p).toInt().coerceIn(0, 255), 255, 255, 255), Color.argb(0, 255, 255, 255)),
            floatArrayOf(0f, 0.55f), android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(lensRect, glassPaint)
        glassPaint.shader = null
        canvas.restore()

        // 镜片停留位置的强调：镜片中心对应标签加粗亮度由镜内金色承担，这里只补一条淡淡的下划线光点
        val activeCenter = slotCenter(lensActive)
        glassPaint.shader = null
        glassPaint.color = Color.argb((90 + 80 * p).toInt().coerceIn(0, 255), Color.red(lensTextColor), Color.green(lensTextColor), Color.blue(lensTextColor))
        val dotR = 1.6f * density
        canvas.drawCircle(activeCenter, lensRect.bottom - 4.5f * density + min(p, 1f) * 1.2f * density, dotR, glassPaint)
    }
}
