package com.github.kr328.clash.design.view

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.AttrRes
import androidx.annotation.StyleRes
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.databinding.ComponentActionLabelBinding
import com.github.kr328.clash.design.util.layoutInflater

/**
 * 液态玻璃设置行（设置页分类入口、属性编辑页等）。
 */
class ActionLabel @JvmOverloads constructor(
    context: Context,
    attributeSet: AttributeSet? = null,
    @AttrRes defStyleAttr: Int = 0,
    @StyleRes defStyleRes: Int = 0
) : FrameLayout(context, attributeSet, defStyleAttr, defStyleRes) {
    private val binding = ComponentActionLabelBinding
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
        }

    var subtext: CharSequence?
        get() = binding.subtextView.text
        set(value) {
            binding.subtextView.text = value
            binding.subtextView.visibility = if (value == null) View.GONE else View.VISIBLE
        }

    override fun setOnClickListener(l: OnClickListener?) {
        binding.root.setOnClickListener(l)
    }

    init {
        background = null
        binding.root.background = context.liquidRippleDrawable(radiusDp = 18f, intensity = 1.0f)
        binding.root.isClickable = true
        binding.root.isFocusable = true
        binding.textView.setTextColor(LiquidPalette.primaryText(context))
        binding.subtextView.setTextColor(LiquidPalette.secondaryText(context))

        context.theme.obtainStyledAttributes(
            attributeSet,
            R.styleable.ActionLabel,
            defStyleAttr,
            defStyleRes
        ).apply {
            try {
                icon = getDrawable(R.styleable.ActionLabel_icon)
                text = getString(R.styleable.ActionLabel_text)
                subtext = getString(R.styleable.ActionLabel_subtext)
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
