package com.github.kr328.clash.design.view

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.AttrRes
import androidx.annotation.StyleRes
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.databinding.ComponentLargeActionLabelBinding
import com.github.kr328.clash.design.util.layoutInflater

/**
 * 液态玻璃列表行（首页的 节点 / 日志 / 设置 / 帮助 / 关于 以及弹窗菜单项）。
 */
class LargeActionLabel @JvmOverloads constructor(
    context: Context,
    attributeSet: AttributeSet? = null,
    @AttrRes defStyleAttr: Int = 0,
    @StyleRes defStyleRes: Int = 0
) : FrameLayout(context, attributeSet, defStyleAttr, defStyleRes) {
    private val binding = ComponentLargeActionLabelBinding
        .inflate(context.layoutInflater, this, true)

    private var iconDrawable: Drawable? = null

    var icon: Drawable?
        get() = binding.iconView.background
        set(value) {
            iconDrawable = value
            binding.iconView.background = value?.tintLiquid(LiquidPalette.accentFor(context))
        }

    var text: CharSequence?
        get() = binding.textView.text
        set(value) {
            binding.textView.text = value
            binding.textView.visibility = if (value == null) View.GONE else View.VISIBLE
        }

    var subtext: CharSequence?
        get() = binding.subtextView.text
        set(value) {
            binding.subtextView.text = value

            if (value == null) {
                binding.subtextView.visibility = View.GONE
            } else {
                binding.subtextView.visibility = View.VISIBLE
            }
        }

    init {
        isFocusable = true
        isClickable = true
        background = context.liquidRippleDrawable(radiusDp = 18f, intensity = 1.0f)
        foreground = null

        binding.textView.setTextColor(LiquidPalette.primaryText(context))
        binding.subtextView.setTextColor(LiquidPalette.secondaryText(context))

        context.theme.obtainStyledAttributes(
            attributeSet,
            R.styleable.LargeActionLabel,
            defStyleAttr,
            defStyleRes
        ).apply {
            try {
                icon = getDrawable(R.styleable.LargeActionLabel_icon)
                text = getString(R.styleable.LargeActionLabel_text)
                subtext = getString(R.styleable.LargeActionLabel_subtext)
            } finally {
                recycle()
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ensureGlassRowMargins(8f, 4f)
    }
}
