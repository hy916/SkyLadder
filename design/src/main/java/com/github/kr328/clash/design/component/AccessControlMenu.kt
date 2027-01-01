package com.github.kr328.clash.design.component

import android.content.Context
import android.view.View
import com.github.kr328.clash.design.AccessControlDesign.Request
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.model.AppInfoSort
import com.github.kr328.clash.design.store.UiStore
import com.github.kr328.clash.design.view.LiquidGlassMenu
import com.github.kr328.clash.design.view.LiquidMenuItem
import kotlinx.coroutines.channels.Channel

/**
 * 访问控制页更多菜单：液态玻璃选择弹窗。
 */
class AccessControlMenu(
    private val context: Context,
    private val menuView: View,
    private val uiStore: UiStore,
    private val requests: Channel<Request>,
) {
    private val liquidMenu = LiquidGlassMenu(context)

    fun show() {
        val sortId = when (uiStore.accessControlSort) {
            AppInfoSort.Label -> R.id.name
            AppInfoSort.PackageName -> R.id.package_name
            AppInfoSort.InstallTime -> R.id.install_time
            AppInfoSort.UpdateTime -> R.id.update_time
        }

        val items = listOf(
            LiquidMenuItem(R.id.select_all, context.getString(R.string.select_all)),
            LiquidMenuItem(R.id.select_none, context.getString(R.string.select_none)),
            LiquidMenuItem(R.id.select_invert, context.getString(R.string.select_invert)),
            LiquidMenuItem(0, context.getString(R.string.filter), header = true),
            LiquidMenuItem(R.id.system_apps, context.getString(R.string.system_apps), checkable = true, checked = !uiStore.accessControlSystemApp),
            LiquidMenuItem(0, context.getString(R.string.sort), header = true),
            LiquidMenuItem(R.id.name, context.getString(R.string.name), checkable = true, checked = sortId == R.id.name),
            LiquidMenuItem(R.id.package_name, context.getString(R.string.package_name), checkable = true, checked = sortId == R.id.package_name),
            LiquidMenuItem(R.id.install_time, context.getString(R.string.install_time), checkable = true, checked = sortId == R.id.install_time),
            LiquidMenuItem(R.id.update_time, context.getString(R.string.update_time), checkable = true, checked = sortId == R.id.update_time),
            LiquidMenuItem(R.id.reverse, context.getString(R.string.reverse), checkable = true, checked = uiStore.accessControlReverse),
            LiquidMenuItem(0, context.getString(R.string.external), header = true),
            LiquidMenuItem(R.id.import_from_clipboard, context.getString(R.string.import_from_clipboard)),
            LiquidMenuItem(R.id.export_to_clipboard, context.getString(R.string.export_to_clipboard)),
        )

        liquidMenu.show(menuView, items) { onItemSelected(it.id) }
    }

    private fun onItemSelected(id: Int) {
        when (id) {
            R.id.select_all ->
                requests.trySend(Request.SelectAll)
            R.id.select_none ->
                requests.trySend(Request.SelectNone)
            R.id.select_invert ->
                requests.trySend(Request.SelectInvert)
            R.id.system_apps -> {
                uiStore.accessControlSystemApp = !uiStore.accessControlSystemApp

                requests.trySend(Request.ReloadApps)
            }
            R.id.name -> {
                uiStore.accessControlSort = AppInfoSort.Label

                requests.trySend(Request.ReloadApps)
            }
            R.id.package_name -> {
                uiStore.accessControlSort = AppInfoSort.PackageName

                requests.trySend(Request.ReloadApps)
            }
            R.id.install_time -> {
                uiStore.accessControlSort = AppInfoSort.InstallTime

                requests.trySend(Request.ReloadApps)
            }
            R.id.update_time -> {
                uiStore.accessControlSort = AppInfoSort.UpdateTime

                requests.trySend(Request.ReloadApps)
            }
            R.id.reverse -> {
                uiStore.accessControlReverse = !uiStore.accessControlReverse

                requests.trySend(Request.ReloadApps)
            }
            R.id.import_from_clipboard -> {
                requests.trySend(Request.Import)
            }
            R.id.export_to_clipboard -> {
                requests.trySend(Request.Export)
            }
        }
    }
}
