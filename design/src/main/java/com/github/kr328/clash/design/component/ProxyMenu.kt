package com.github.kr328.clash.design.component

import android.content.Context
import android.view.View
import com.github.kr328.clash.core.model.ProxySort
import com.github.kr328.clash.core.model.TunnelState
import com.github.kr328.clash.design.ProxyDesign
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.store.UiStore
import com.github.kr328.clash.design.view.LiquidGlassMenu
import com.github.kr328.clash.design.view.LiquidMenuItem
import kotlinx.coroutines.channels.Channel

/**
 * 代理页更多菜单：改用液态玻璃选择弹窗（从右上角按钮向左下撑开，选项依次浮现，按住可滑动选择）。
 */
class ProxyMenu(
    private val context: Context,
    private val menuView: View,
    private val mode: TunnelState.Mode?,
    private val uiStore: UiStore,
    private val requests: Channel<ProxyDesign.Request>,
    private val updateConfig: () -> Unit,
) {
    private val liquidMenu = LiquidGlassMenu(context)

    fun show() {
        val modeId = when (mode) {
            null -> R.id.dont_modify
            TunnelState.Mode.Direct -> R.id.direct_mode
            TunnelState.Mode.Global -> R.id.global_mode
            TunnelState.Mode.Rule -> R.id.rule_mode
            else -> -1
        }
        val lineId = when (uiStore.proxyLine) {
            1 -> R.id.single
            2 -> R.id.doubles
            3 -> R.id.multiple
            else -> -1
        }
        val sortId = when (uiStore.proxySort) {
            ProxySort.Default -> R.id.default_
            ProxySort.Title -> R.id.name
            ProxySort.Delay -> R.id.delay
            else -> -1
        }

        val items = listOf(
            LiquidMenuItem(0, context.getString(R.string.filter), header = true),
            LiquidMenuItem(R.id.not_selectable, context.getString(R.string.not_selectable), checkable = true, checked = uiStore.proxyExcludeNotSelectable),
            LiquidMenuItem(0, context.getString(R.string.mode), header = true),
            LiquidMenuItem(R.id.dont_modify, context.getString(R.string.dont_modify), checkable = true, checked = modeId == R.id.dont_modify),
            LiquidMenuItem(R.id.direct_mode, context.getString(R.string.direct_mode), checkable = true, checked = modeId == R.id.direct_mode),
            LiquidMenuItem(R.id.global_mode, context.getString(R.string.global_mode), checkable = true, checked = modeId == R.id.global_mode),
            LiquidMenuItem(R.id.rule_mode, context.getString(R.string.rule_mode), checkable = true, checked = modeId == R.id.rule_mode),
            LiquidMenuItem(0, context.getString(R.string.layout), header = true),
            LiquidMenuItem(R.id.single, context.getString(R.string.single), checkable = true, checked = lineId == R.id.single),
            LiquidMenuItem(R.id.doubles, context.getString(R.string.doubles), checkable = true, checked = lineId == R.id.doubles),
            LiquidMenuItem(R.id.multiple, context.getString(R.string.multiple), checkable = true, checked = lineId == R.id.multiple),
            LiquidMenuItem(0, context.getString(R.string.sort), header = true),
            LiquidMenuItem(R.id.default_, context.getString(R.string.default_), checkable = true, checked = sortId == R.id.default_),
            LiquidMenuItem(R.id.name, context.getString(R.string.name), checkable = true, checked = sortId == R.id.name),
            LiquidMenuItem(R.id.delay, context.getString(R.string.delay), checkable = true, checked = sortId == R.id.delay),
        )

        liquidMenu.show(menuView, items) { onItemSelected(it.id) }
    }

    private fun onItemSelected(id: Int) {
        when (id) {
            R.id.not_selectable -> {
                uiStore.proxyExcludeNotSelectable = !uiStore.proxyExcludeNotSelectable

                requests.trySend(ProxyDesign.Request.ReLaunch)
            }
            R.id.single -> {
                uiStore.proxyLine = 1

                updateConfig()

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.doubles -> {
                uiStore.proxyLine = 2

                updateConfig()

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.multiple -> {
                uiStore.proxyLine = 3

                updateConfig()

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.default_ -> {
                uiStore.proxySort = ProxySort.Default

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.name -> {
                uiStore.proxySort = ProxySort.Title

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.delay -> {
                uiStore.proxySort = ProxySort.Delay

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.dont_modify -> {
                requests.trySend(ProxyDesign.Request.PatchMode(null))
            }
            R.id.direct_mode -> {
                requests.trySend(ProxyDesign.Request.PatchMode(TunnelState.Mode.Direct))
            }
            R.id.global_mode -> {
                requests.trySend(ProxyDesign.Request.PatchMode(TunnelState.Mode.Global))
            }
            R.id.rule_mode -> {
                requests.trySend(ProxyDesign.Request.PatchMode(TunnelState.Mode.Rule))
            }
        }
    }
}
