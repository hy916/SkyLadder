package com.github.kr328.clash.design.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.annotation.DrawableRes
import kotlin.math.abs

/**
 * 液态玻璃底部导航栏（对应视频第 1 个动效「底部导航栏」）
 *
 *  - 手指按住玻璃镜片拖动：手拖得越快，镜片越扁越长；镜片底下图标原地放大
 *  - 拖到两端有橡胶阻尼，松手后吸附到最近的栏目并轻轻弹一下
 *  - 轻点栏目：镜片拉长弹回来，再收窄停稳
 */
class LiquidGlassBottomNav @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LiquidSpringView(context, attrs, defStyleAttr) {

    data class NavItem(@DrawableRes val iconRes: Int, val label: CharSequence)

    fun interface OnItemSelectedListener {
        fun onItemSelected(index: Int)
    }

    private val density = context.resources.displayMetrics.density
    private val night = LiquidPalette.isNight(context)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var items: List<NavItem> = emptyList()
    private val icons = mutableListOf<Drawable?>()

    private var selectedIndex = 0
    private var listener: OnItemSelectedListener? = null

    private val lensX = SpringParcel(0f, stiffness = 420f, dampingRatio = 0.62f)
    private val stretch = SpringParcel(1f, stiffness = 520f, dampingRatio = 0.50f)
    private val press = SpringParcel(0f, stiffness = 640f, dampingRatio = 0.85f)

    private var touchActive = false
    private var dragging = false
    private var downX = 0f
    private var downLensX = 0f
    private var lastX = 0f
    private var lastTime = 0L
    private var velocityX = 0f
    private var dragStretch = 1f

    private val dockRect = RectF()
    private val lensRect = RectF()
    private val clipPath = Path()
    private val iconRect = RectF()
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 10.5f * density
    }
    private val boldPaint = Paint(labelPaint).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val dockMarginH = 14f * density
    private val dockMarginV = 6f * density
    private val dockHeight = 62f * density
    private val lensInsetV = 6f * density
    private val iconSize = 22f * density

    init {
        isClickable = true
    }

    fun setItems(newItems: List<NavItem>) {
        items = newItems
        icons.clear()
        items.forEach { item ->
            val d = context.getDrawable(item.iconRes)?.mutate()
            icons.add(d)
        }
        requestLayout()
        invalidate()
    }

    fun setOnItemSelectedListener(l: OnItemSelectedListener?) {
        listener = l
    }

    fun setSelectedIndex(index: Int, animate: Boolean = true) {
        if (items.isEmpty()) return
        val coerced = index.coerceIn(0, items.lastIndex)
        if (selectedIndex == coerced && !animate) {
            lensX.snapTo(slotCenter(coerced))
            invalidate()
            return
        }
        selectedIndex = coerced
        lensX.moveTo(slotCenter(coerced))
        stretch.moveTo(1f)
        ensureAnimating()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = (dockHeight + dockMarginV * 2f).toInt()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(desiredH, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        dockRect.set(dockMarginH, dockMarginV, w - dockMarginH, h - dockMarginV)
        if (items.isNotEmpty()) {
            lensX.snapTo(slotCenter(selectedIndex))
        }
    }

    private fun slotWidth(): Float = if (items.isEmpty()) dockRect.width() else dockRect.width() / items.size

    private fun slotCenter(index: Int): Float =
        dockRect.left + slotWidth() * (index + 0.5f)

    private fun nearestIndex(x: Float): Int {
        if (items.isEmpty()) return 0
        var best = 0
        var bestDist = Float.MAX_VALUE
        for (i in items.indices) {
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
        if (items.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.y < dockRect.top - 4f * density) return false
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
                    val minC = dockRect.left + 18f * density
                    val maxC = dockRect.right - 18f * density
                    val raw = downLensX + dx
                    val clamped = when {
                        raw < minC -> minC - rubber(minC - raw)
                        raw > maxC -> maxC + rubber(raw - maxC)
                        else -> raw
                    }
                    lensX.snapTo(clamped)
                    // 手拖得越快，玻璃越扁越长
                    dragStretch = 1f + (abs(velocityX) * 0.00042f).coerceIn(0f, 0.46f)
                    stretch.snapTo(dragStretch)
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
                    if (changed) listener?.onItemSelected(target)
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

    private fun rubber(over: Float): Float {
        return 0.10f * density * (1f - kotlin.math.exp(-over / (0.30f * density)))
    }

    override fun onDraw(canvas: Canvas) {
        if (items.isEmpty() || dockRect.width() <= 0f) return
        val dockRadius = dockRect.height() / 2f
        val s = stretch.value.coerceIn(0.85f, 1.55f)
        val p = press.value.coerceIn(0f, 1.15f)

        // 底座玻璃
        LiquidGlassPainter.drawPanel(
            canvas, dockRect, dockRadius, night,
            tint = 0xFF2E8CF0.toInt(), intensity = 1.08f, density = density
        )

        val slotW = slotWidth()
        val baseLensW = slotW * 0.88f
        val baseLensH = dockRect.height() - lensInsetV * 2f
        val lensW = baseLensW * s
        val lensH = baseLensH * (1f - 0.15f * (s - 1f)) * (1f + 0.05f * p)
        val cx = lensX.value.coerceIn(dockRect.left + lensW / 2f - 6f * density, dockRect.right - lensW / 2f + 6f * density)
        val cy = dockRect.centerY()
        lensRect.set(cx - lensW / 2f, cy - lensH / 2f, cx + lensW / 2f, cy + lensH / 2f)

        val lensActive = nearestIndex(lensX.value)
        val lensTint = if (night) 0xFF35C6E8.toInt() else 0xFF4AA8FF.toInt()

        // 先在底层画出所有栏目
        for (i in items.indices) {
            val proximity = (1f - abs(lensX.value - slotCenter(i)) / slotW * 1.15f).coerceIn(0f, 1f)
            val isCurrent = i == selectedIndex || i == lensActive
            val alpha = if (isCurrent) 1f else 0.62f
            drawItem(canvas, i, slotCenter(i), cy, alpha, 1f + 0.10f * proximity, i == selectedIndex, lensTint)
        }

        // 镜片：更亮的一层玻璃 + 发光描边
        LiquidGlassPainter.drawPanel(
            canvas, lensRect, lensH / 2f, night,
            tint = lensTint, intensity = 1.42f + 0.10f * (s - 1f), density = density
        )

        // 镜片内的折射放大：覆盖在镜片范围内的图标/文字被放大 1.16 倍
        clipPath.reset()
        clipPath.addRoundRect(lensRect, lensH / 2f, lensH / 2f, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)
        val zoom = 1.16f + 0.05f * (s - 1f)
        canvas.translate(cx, cy)
        canvas.scale(zoom, 1f + (zoom - 1f) * 0.6f)
        canvas.translate(-cx, -cy)
        drawItem(canvas, lensActive, slotCenter(lensActive), cy, 1f, 1f, true, lensTint, insideLens = true)
        // 镜片内侧的顶部镜面反光
        paint.shader = android.graphics.LinearGradient(
            0f, lensRect.top, 0f, lensRect.bottom,
            intArrayOf(Color.argb((40 + 40 * p).toInt(), 255, 255, 255), Color.argb(0, 255, 255, 255)),
            floatArrayOf(0f, 0.55f), android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(lensRect, paint)
        paint.shader = null
        canvas.restore()
    }

    private fun drawItem(
        canvas: Canvas,
        index: Int,
        centerX: Float,
        centerY: Float,
        alpha: Float,
        scale: Float,
        selected: Boolean,
        accent: Int,
        insideLens: Boolean = false,
    ) {
        val item = items.getOrNull(index) ?: return
        val icon = icons.getOrNull(index) ?: return

        val iconCenterY = centerY - 7f * density
        val size = iconSize * scale
        iconRect.set(centerX - size / 2f, iconCenterY - size / 2f, centerX + size / 2f, iconCenterY + size / 2f)
        icon.setBounds(iconRect.left.toInt(), iconRect.top.toInt(), iconRect.right.toInt(), iconRect.bottom.toInt())

        val primary = LiquidPalette.primaryText(context)
        val selectedColor = if (night) Color.WHITE else 0xFF0F3A72.toInt()
        val selectedLabelColor = if (night) Color.WHITE else 0xFF0B2F60.toInt()
        val tintColor = if (selected) selectedColor else primary
        icon.setTint(Color.argb((alpha * 255).toInt(), Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor)))
        icon.alpha = (alpha * 255).toInt()
        icon.draw(canvas)

        val tp = if (selected) boldPaint else labelPaint
        tp.color = if (selected) selectedLabelColor else primary
        tp.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        tp.textSize = (10.5f * density) * (1f + 0.06f * (scale - 1f))
        canvas.drawText(item.label.toString(), centerX, centerY + 20f * density, tp)
        if (insideLens && selected) {
            // 镜内再加一层淡金色光泽，呼应「镜内描边变金色」
            paint.color = Color.argb(40, 245, 193, 92)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(centerX, iconCenterY, iconSize * 0.72f * scale, paint)
        }
    }
}
