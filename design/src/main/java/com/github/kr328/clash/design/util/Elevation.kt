package com.github.kr328.clash.design.util

import androidx.recyclerview.widget.RecyclerView
import com.github.kr328.clash.design.view.ActivityBarLayout
import com.github.kr328.clash.design.view.ObservableScrollView

/**
 * 滚动联动顶栏：页面滚动后顶栏玻璃胶囊自动收窄下沉（类似浏览器悬浮地址栏收起）。
 */
private class AppBarCondenseController(
    private val activityBar: ActivityBarLayout
) {
    var condensed: Boolean
        get() = activityBar.condensed
        set(value) {
            activityBar.condensed = value
        }
}

fun RecyclerView.bindAppBarElevation(activityBar: ActivityBarLayout) {
    addOnScrollListener(object : RecyclerView.OnScrollListener() {
        private val controller = AppBarCondenseController(activityBar)

        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            controller.condensed = !recyclerView.isTop
        }
    })
}

fun ObservableScrollView.bindAppBarElevation(activityBar: ActivityBarLayout) {
    val controller = AppBarCondenseController(activityBar)

    addOnScrollChangedListener { view, _, _, _, _ ->
        controller.condensed = !view.isTop
    }
}
