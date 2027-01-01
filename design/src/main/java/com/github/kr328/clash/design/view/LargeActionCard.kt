package com.github.kr328.clash.design.view

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.annotation.AttrRes
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.databinding.ComponentLargeActionLabelBinding
import com.github.kr328.clash.design.util.getPixels
import com.github.kr328.clash.design.util.layoutInflater

/**
 * 液态玻璃大卡片：首页「代理 / 配置」等入口。
 */
class LargeActionCard @JvmOverloads constructor(
    context: Context,
    attributeSet: AttributeSet? = null,
    @AttrRes defStyleAttr: Int = 0
) : FrameLayout(context, attributeSet, defStyleAttr) {
    private val binding = ComponentLargeActionLabelBinding
        .inflate(context.layoutInflater, this, true)

    private val glass = LiquidGlassDrawable(context, 24f, null, 1.08f)
    private var iconDrawable: Drawable? = null
    private var accentColor: Int? = null

    var text: CharSequence?
        get() = binding.textView.text
        set(value) {
            binding.textView.text = value
            binding.textView.visibility = if (value == null) GONE else VISIBLE
        }

    var subtext: CharSequence?
        get() = binding.subtextView.text
        set(value) {
            binding.subtextView.text = value
            binding.subtextView.visibility = if (value == null) GONE else VISIBLE
        }

    var icon: Drawable?
        get() = binding.iconView.background
        set(value) {
            iconDrawable = value
            binding.iconView.background = value?.tintLiquid(accentColor ?: LiquidPalette.primaryText(context))
        }

    fun setAccentColor(color: Int?) {
        accentColor = color
        glass.setTintColor(color)
        binding.iconView.background = iconDrawable?.tintLiquid(color ?: LiquidPalette.primaryText(context))
    }

    init {
        isFocusable = true
        isClickable = true
        val radiusPx = context.resources.displayMetrics.density * 24f
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(Color.WHITE)
        }
        background = RippleDrawable(ColorStateList.valueOf(0x2EFFFFFF), glass, mask)
        minimumHeight = context.getPixels(R.dimen.large_action_card_min_height) + (30f * context.resources.displayMetrics.density).toInt()

        binding.textView.setTextColor(LiquidPalette.primaryText(context))
        binding.textView.textSize = 17f
        binding.subtextView.setTextColor(LiquidPalette.secondaryText(context))
        binding.subtextView.textSize = 13f

        context.theme.obtainStyledAttributes(
            attributeSet,
            R.styleable.LargeActionCard,
            defStyleAttr,
            0
        ).apply {
            try {
                icon = getDrawable(R.styleable.LargeActionCard_icon)
                text = getString(R.styleable.LargeActionCard_text)
                subtext = getString(R.styleable.LargeActionCard_subtext)
            } finally {
                recycle()
            }
        }
    }
}
