package com.github.kr328.clash.design.view

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class LiquidMenuItem(
    val id: Int,
    val title: CharSequence,
    val checkable: Boolean = false,
    val checked: Boolean = false,
    val header: Boolean = false,
    val destructive: Boolean = false,
)

/**
 * 液态玻璃选择弹窗（对应视频第 2 个动效「iOS 选择弹窗」）
 *
 *  - 从触发按钮的同一边角长出：按钮那一边几乎不动，另一头向外撑开
 *  - 圆角连续变化、轮廓先弹一下再回弹；选项从靠按钮的一端依次浮现
 *  - 按住后上下滑动：亮条跟手、可停在任意项；勾暂时留在原处，松手才换勾并缩回按钮
 *  - 点面板外取消，原路缩回触发按钮
 */
class LiquidGlassMenu(private val context: Context) {

    private var dialog: Dialog? = null
    private var menuView: MenuView? = null
    private var onSelectCallback: ((LiquidMenuItem) -> Unit)? = null
    private var entries: List<LiquidMenuItem> = emptyList()
    private var anchorRect = RectF()

    private val mainHandler = Handler(Looper.getMainLooper())

    fun show(anchor: View, items: List<LiquidMenuItem>, onSelect: (LiquidMenuItem) -> Unit) {
        if (items.isEmpty()) return
        dismiss()
        entries = items
        onSelectCallback = onSelect

        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val density = context.resources.displayMetrics.density
        val insets = 8f * density
        anchorRect.set(
            loc[0].toFloat() + insets,
            loc[1].toFloat() + insets,
            loc[0].toFloat() + anchor.width - insets,
            loc[1].toFloat() + anchor.height - insets,
        )

        val d = Dialog(context)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view = MenuView(context)
        menuView = view
        d.setContentView(view, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            setGravity(Gravity.TOP or Gravity.START)
            addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            decorView.setPadding(0, 0, 0, 0)
        }
        d.setOnDismissListener {
            mainHandler.removeCallbacksAndMessages(null)
            menuView?.stopAll()
            if (dialog === d) {
                dialog = null
                menuView = null
            }
        }
        dialog = d
        d.show()
        view.post {
            val vLoc = IntArray(2)
            view.getLocationOnScreen(vLoc)
            anchorRect.offset(-vLoc[0].toFloat(), -vLoc[1].toFloat())
            view.openAt(anchorRect)
        }
    }

    fun dismiss() {
        val d = dialog ?: return
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { d.dismiss() }
        dialog = null
        menuView = null
    }

    private fun finishDismiss() {
        mainHandler.removeCallbacksAndMessages(null)
        val d = dialog
        dialog = null
        menuView = null
        runCatching { d?.dismiss() }
    }

    @SuppressLint("ViewConstructor")
    private inner class MenuView(context: Context) : LiquidSpringView(context) {

        private val density = context.resources.displayMetrics.density
        private val night = LiquidPalette.isNight(context)
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

        private val open = SpringParcel(0f, stiffness = 340f, dampingRatio = 0.66f)
        private val highlightY = SpringParcel(0f, stiffness = 520f, dampingRatio = 0.72f)
        private val buttonPop = SpringParcel(1f, stiffness = 500f, dampingRatio = 0.55f)

        private val panelRect = RectF()
        private val startRect = RectF()
        private val scrimPaint = Paint()
        private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 15f * density
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f * density
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val checkPath = Path()
        private val clipPath = Path()
        private val itemPill = RectF()

        private val panelWidth = min(280f * density, resources.displayMetrics.widthPixels - 28f * density)
        private val padV = 10f * density
        private val itemHeight = 46f * density
        private val headerHeight = 30f * density
        private val horizontalPad = 12f * density
        private val maxPanelHeight = resources.displayMetrics.heightPixels * 0.72f

        private var contentHeight = 0f
        private var panelHeightTarget = 0f
        private var targetRect = RectF()
        private var growUp = false

        private var scrollY = 0f
        private var maxScroll = 0f
        private var dragging = false
        private var downY = 0f
        private var downScroll = 0f
        private var lastY = 0f
        private var lastTime = 0L
        private var velocityY = 0f
        private var touchOnPanel = false
        private var highlighted = -1
        private var checkedIndex = -1
        private var closing = false

        private val handler = Handler(Looper.getMainLooper())

        init {
            isClickable = true
            contentHeight = entries.sumOf { (if (it.header) headerHeight else itemHeight).toDouble() }.toFloat() + padV * 2f
            panelHeightTarget = min(contentHeight, maxPanelHeight)
            maxScroll = max(0f, contentHeight - panelHeightTarget)
            checkedIndex = entries.indexOfFirst { it.checkable && it.checked }
            highlighted = checkedIndex
        }

        fun openAt(anchor: RectF) {
            val w = width.toFloat()
            val h = height.toFloat()
            val bw = panelWidth
            val bh = panelHeightTarget
            val margin = 12f * density
            growUp = anchor.centerY() > h / 2f
            val right = anchor.right.coerceIn(bw + margin, w - margin)
            val (top, bottom) = if (growUp) {
                val b = anchor.bottom.coerceIn(bh + margin + 24f * density, h - margin)
                (b - bh) to b
            } else {
                val t = anchor.bottom.coerceIn(24f * density + margin, h - margin - bh)
                t to (t + bh)
            }
            targetRect.set(right - bw, top, right, bottom)
            startRect.set(anchor)
            highlightY.snapTo(highlightItemCenter(highlighted))
            open.snapTo(0f, 1f)
            open.velocity = 0f
            ensureAnimating()
        }

        fun stopAll() {
            handler.removeCallbacksAndMessages(null)
        }

        private fun highlightItemCenter(index: Int): Float {
            return contentTop(index) + (if (index >= 0 && entries.getOrNull(index)?.header == true) headerHeight else itemHeight) / 2f
        }

        private fun contentTop(index: Int): Float {
            if (index <= 0) return padV
            var y = padV
            for (i in 0 until index) {
                y += if (entries[i].header) headerHeight else itemHeight
            }
            return y
        }

        private fun itemIndexAt(localY: Float): Int {
            var y = padV
            for (i in entries.indices) {
                val h = if (entries[i].header) headerHeight else itemHeight
                if (localY >= y && localY < y + h) return i
                y += h
            }
            return -1
        }

        override fun onSpringFrame(dt: Float): Boolean {
            val a = open.step(dt)
            val b = highlightY.step(dt)
            val c = buttonPop.step(dt)
            if (closing && open.value < 0.02f && !dragging) {
                finishDismiss()
                return false
            }
            return a || b || c
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val t = open.value.coerceIn(0f, 1f)
            val current = RectF().also { lerpRect(startRect, targetRect, t, it) }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (closing) return true
                    if (current.contains(event.x, event.y)) {
                        touchOnPanel = true
                        downY = event.y
                        lastY = event.y
                        lastTime = event.eventTime
                        downScroll = scrollY
                        velocityY = 0f
                        dragging = false
                        val idx = itemIndexAt(event.y - current.top + scrollY)
                        if (idx >= 0 && !entries[idx].header) {
                            highlighted = idx
                            highlightY.snapTo(highlightItemCenter(idx))
                        }
                        ensureAnimating()
                    } else {
                        touchOnPanel = false
                    }
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!touchOnPanel || closing) return true
                    val y = event.y
                    val dy = y - downY
                    val now = event.eventTime
                    val dt = (now - lastTime) / 1000f
                    if (dt > 0f) {
                        val instant = (y - lastY) / dt
                        velocityY = velocityY * 0.5f + instant * 0.5f
                    }
                    lastY = y
                    lastTime = now
                    if (!dragging && abs(dy) > touchSlop) dragging = true
                    if (dragging) {
                        val raw = downScroll - dy
                        scrollY = clampWithRubber(raw, 0f, maxScroll)
                        val localY = y - current.top + scrollY
                        val idx = itemIndexAt(localY)
                        if (idx >= 0 && !entries[idx].header && idx != highlighted) {
                            highlighted = idx
                            highlightY.moveTo(highlightItemCenter(idx))
                        }
                        ensureAnimating()
                    }
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!touchOnPanel) {
                        closing = true
                        open.moveTo(0f)
                        ensureAnimating()
                        return true
                    }
                    if (closing) return true
                    val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                    val y = event.y
                    val localY = y - current.top + scrollY
                    val idx = if (cancelled) -1 else itemIndexAt(localY)
                    if (idx >= 0 && !entries[idx].header) {
                        highlighted = idx
                        highlightY.moveTo(highlightItemCenter(idx))
                        // 先让亮条/勾停在选中的位置，再原路收回
                        closing = true
                        handler.postDelayed({
                            open.moveTo(0f)
                            ensureAnimating()
                            val selected = entries.getOrNull(idx)
                            if (selected != null) {
                                onSelectCallback?.invoke(selected)
                            }
                        }, 140L)
                    } else {
                        closing = true
                        open.moveTo(0f)
                        ensureAnimating()
                    }
                    dragging = false
                    ensureAnimating()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private fun clampWithRubber(value: Float, minV: Float, maxV: Float): Float {
            return when {
                value < minV -> minV - rubber(minV - value)
                value > maxV -> maxV + rubber(value - maxV)
                else -> value
            }
        }

        private fun rubber(over: Float): Float =
            0.14f * density * (1f - kotlin.math.exp(-over / (0.25f * density)))

        private fun lerpRect(from: RectF, to: RectF, tRaw: Float, out: RectF) {
            val t = tRaw.coerceIn(0f, 1.06f)
            // 以按钮对应的边角为锚点，另一头向外撑开
            val anchorRight = if (growUp) to.right else to.right
            val anchorTop = to.top
            out.left = from.left + (to.left - from.left) * t
            out.right = anchorRight - (anchorRight - from.right) * (1f - t)
            if (growUp) {
                out.bottom = to.bottom
                out.top = to.top + (from.top - to.top) * (1f - t)
            } else {
                out.top = anchorTop
                out.bottom = from.bottom + (to.bottom - from.bottom) * t
            }
            if (out.width() < 4f) {
                val cx = out.centerX()
                out.left = cx - 2f
                out.right = cx + 2f
            }
            if (out.height() < 4f) {
                val cy = out.centerY()
                out.top = cy - 2f
                out.bottom = cy + 2f
            }
        }

        override fun onDraw(canvas: Canvas) {
            val openVal = open.value.coerceIn(0f, 1.12f)
            scrimPaint.color = Color.argb((0.30f * openVal.coerceIn(0f, 1f) * 255).toInt().coerceIn(0, 255), 2, 8, 16)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

            lerpRect(startRect, targetRect, openVal, panelRect)
            val cornerRadius = (12f * density) + (18f * density) * openVal.coerceIn(0f, 1f)

            // 面板玻璃：越撑开越透出底色
            LiquidGlassPainter.drawPanel(
                canvas, panelRect, cornerRadius, night,
                tint = 0xFF3E7BE0.toInt(),
                intensity = 1.25f,
                alpha = (openVal * 1.6f).coerceIn(0f, 1f),
                borderAlpha = (openVal * 1.8f).coerceIn(0f, 1f),
                fillScale = openVal.coerceIn(0.15f, 1f),
                density = density
            )

            if (openVal < 0.18f) return

            clipPath.reset()
            clipPath.addRoundRect(panelRect, cornerRadius, cornerRadius, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clipPath)

            val primary = LiquidPalette.primaryText(context)
            val secondary = LiquidPalette.secondaryText(context)
            val contentLeft = panelRect.left + horizontalPad
            val contentRight = panelRect.right - horizontalPad
            val contentTop = padRectTop()

            // 亮条（按住滑动时跟手；静止时停在当前勾选项）
            val hlIndex = if (closing) highlighted else if (dragging) highlighted else {
                if (highlighted >= 0) highlighted else checkedIndex
            }
            if (hlIndex >= 0 && entries.getOrNull(hlIndex)?.header == false) {
                val cy = panelRect.top + highlightY.value - scrollY
                val h = itemHeight - 6f * density
                itemPill.set(contentLeft, cy - h / 2f, contentRight, cy + h / 2f)
                pillPaint.color = Color.argb((36 * openVal.coerceIn(0f, 1f)).toInt(), 255, 255, 255)
                canvas.drawRoundRect(itemPill, 16f * density, 16f * density, pillPaint)
                pillPaint.style = Paint.Style.STROKE
                pillPaint.strokeWidth = 1f * density
                pillPaint.color = Color.argb((70 * openVal.coerceIn(0f, 1f)).toInt(), 255, 255, 255)
                canvas.drawRoundRect(itemPill, 16f * density, 16f * density, pillPaint)
                pillPaint.style = Paint.Style.FILL
            }

            // 逐项绘制，从靠按钮的一端开始依次浮现
            val total = entries.size
            var y = contentTop - scrollY
            for (i in entries.indices) {
                val entry = entries[i]
                val h = if (entry.header) headerHeight else itemHeight
                val order = if (growUp) total - 1 - i else i
                val appear = ((openVal - 0.30f - order * 0.035f) / 0.34f).coerceIn(0f, 1f)
                if (appear > 0.01f) {
                    val alpha = (appear * 255).toInt().coerceIn(0, 255)
                    val shift = (1f - appear) * 8f * density * (if (growUp) 1f else -1f)
                    if (entry.header) {
                        headerPaint.color = secondary
                        headerPaint.alpha = (alpha * 0.75f).toInt().coerceIn(0, 255)
                        canvas.drawText(entry.title.toString(), contentLeft + 8f * density, y + h * 0.68f + shift, headerPaint)
                    } else {
                        val textColor = if (entry.destructive) 0xFFFF6B6B.toInt() else primary
                        titlePaint.color = textColor
                        titlePaint.alpha = alpha
                        titlePaint.typeface = if (entry.checked || highlighted == i) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                        val baseline = y + h / 2f - (titlePaint.descent() + titlePaint.ascent()) / 2f + shift
                        canvas.drawText(entry.title.toString(), contentLeft + 30f * density, baseline, titlePaint)

                        // 勾：留在原选项，松手选中新选项后才移动
                        val isChecked = if (closing) i == checkedIndex else i == checkedIndex || (highlighted == i && dragging)
                        val checkAlpha = when {
                            closing && i == highlighted -> alpha
                            isChecked -> (alpha * 0.95f).toInt()
                            else -> 0
                        }
                        if (checkAlpha > 5) {
                            drawCheck(canvas, contentLeft + 12f * density, y + h / 2f + shift, checkAlpha)
                        }
                    }
                }
                y += h
            }

            // 可滚动时的上下渐隐，提示还有内容
            if (maxScroll > 0f) {
                val fadeH = 18f * density
                val topFade = android.graphics.LinearGradient(0f, panelRect.top, 0f, panelRect.top + fadeH,
                    Color.argb(150, 6, 14, 26), Color.argb(0, 6, 14, 26), android.graphics.Shader.TileMode.CLAMP)
                pillPaint.shader = topFade
                canvas.drawRect(panelRect.left, panelRect.top, panelRect.right, panelRect.top + fadeH, pillPaint)
                val bottomFade = android.graphics.LinearGradient(0f, panelRect.bottom - fadeH, 0f, panelRect.bottom,
                    Color.argb(0, 6, 14, 26), Color.argb(150, 6, 14, 26), android.graphics.Shader.TileMode.CLAMP)
                pillPaint.shader = bottomFade
                canvas.drawRect(panelRect.left, panelRect.bottom - fadeH, panelRect.right, panelRect.bottom, pillPaint)
                pillPaint.shader = null
            }
            canvas.restore()
        }

        private fun padRectTop(): Float = panelRect.top + padV

        private fun drawCheck(canvas: Canvas, cx: Float, cy: Float, alpha: Int) {
            val r = 5.5f * density
            checkPaint.color = LiquidPalette.GOLD
            checkPaint.alpha = alpha
            checkPath.reset()
            checkPath.moveTo(cx - r, cy)
            checkPath.lineTo(cx - r * 0.25f, cy + r * 0.75f)
            checkPath.lineTo(cx + r, cy - r * 0.75f)
            canvas.drawPath(checkPath, checkPaint)
        }
    }
}
