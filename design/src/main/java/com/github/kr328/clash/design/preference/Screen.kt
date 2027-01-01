package com.github.kr328.clash.design.preference

import android.content.Context
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.LinearLayout.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
import kotlinx.coroutines.CoroutineScope

interface PreferenceScreen : CoroutineScope {
    val context: Context
    val root: ViewGroup
}

fun CoroutineScope.preferenceScreen(
    context: Context,
    configure: PreferenceScreen.() -> Unit
): PreferenceScreen {
    val density = context.resources.displayMetrics.density
    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding((12f * density).toInt(), (6f * density).toInt(), (12f * density).toInt(), (24f * density).toInt())
    }

    val impl = object : PreferenceScreen, CoroutineScope by this {
        override val context: Context
            get() = context
        override val root: ViewGroup
            get() = root
    }

    impl.configure()

    return impl
}

fun PreferenceScreen.addElement(preference: Preference) {
    val density = context.resources.displayMetrics.density
    val lp = LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
        topMargin = (4f * density).toInt()
        bottomMargin = (4f * density).toInt()
    }
    root.addView(preference.view, lp)
}