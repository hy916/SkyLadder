package com.github.kr328.clash.design

import android.content.Context
import android.view.View
import androidx.appcompat.app.AlertDialog
import com.github.kr328.clash.core.model.TunnelState
import com.github.kr328.clash.core.util.trafficTotal
import com.github.kr328.clash.design.databinding.DesignAboutBinding
import com.github.kr328.clash.design.databinding.DesignMainBinding
import com.github.kr328.clash.design.util.layoutInflater
import com.github.kr328.clash.design.util.resolveThemedColor
import com.github.kr328.clash.design.util.root
import com.github.kr328.clash.design.view.LiquidGlassBottomNav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainDesign(context: Context) : Design<MainDesign.Request>(context) {
    enum class Request {
        ToggleStatus,
        OpenProxy,
        OpenProfiles,
        OpenProviders,
        OpenLogs,
        OpenSettings,
        OpenHelp,
        OpenAbout,
    }

    private val binding = DesignMainBinding
        .inflate(context.layoutInflater, context.root, false)

    private var running: Boolean = false
    private var forwarded: Long = 0
    private var modeText: String = ""

    override val root: View
        get() = binding.root

    private fun updateIsland() {
        val island = binding.statusIsland
        island.running = running
        island.text = context.getString(if (running) R.string.running else R.string.stopped)
        island.subtext = if (running) {
            listOf(modeText, forwarded.trafficTotal()).filter { it.isNotEmpty() }.joinToString(" · ")
        } else {
            context.getString(R.string.tap_to_start)
        }
    }

    suspend fun setProfileName(name: String?) {
        withContext(Dispatchers.Main) {
            binding.profileName = name
        }
    }

    suspend fun setClashRunning(r: Boolean) {
        withContext(Dispatchers.Main) {
            running = r
            binding.clashRunning = r
            updateIsland()
        }
    }

    suspend fun setForwarded(value: Long) {
        withContext(Dispatchers.Main) {
            forwarded = value
            binding.forwarded = value.trafficTotal()
            updateIsland()
        }
    }

    suspend fun setMode(mode: TunnelState.Mode) {
        withContext(Dispatchers.Main) {
            modeText = when (mode) {
                TunnelState.Mode.Direct -> context.getString(R.string.direct_mode)
                TunnelState.Mode.Global -> context.getString(R.string.global_mode)
                TunnelState.Mode.Rule -> context.getString(R.string.rule_mode)
                else -> context.getString(R.string.rule_mode)
            }
            binding.mode = modeText
            updateIsland()
        }
    }

    suspend fun setHasProviders(has: Boolean) {
        withContext(Dispatchers.Main) {
            binding.hasProviders = has
        }
    }

    suspend fun showAbout(versionName: String) {
        withContext(Dispatchers.Main) {
            val binding = DesignAboutBinding.inflate(context.layoutInflater).apply {
                this.versionName = versionName
            }

            AlertDialog.Builder(context)
                .setView(binding.root)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    init {
        binding.self = this

        binding.colorClashStarted = context.resolveThemedColor(com.google.android.material.R.attr.colorPrimary)
        binding.colorClashStopped = context.resolveThemedColor(R.attr.colorClashStopped)

        // 首页横向铺满的液态玻璃卡片不再使用实心配色，统一走玻璃染色
        binding.proxyCard.setAccentColor(null)
        binding.profilesCard.setAccentColor(null)

        // 灵动岛状态胶囊：点按展开，圆钮启动/停止与打开代理页
        binding.statusIsland.onToggle = {
            request(Request.ToggleStatus)
        }
        binding.statusIsland.onOpenProxy = {
            request(Request.OpenProxy)
        }
        updateIsland()

        // 液态玻璃底部导航栏（可拖动镜片）
        binding.bottomNav.setItems(
            listOf(
                LiquidGlassBottomNav.NavItem(R.drawable.ic_baseline_home, context.getString(R.string.home)),
                LiquidGlassBottomNav.NavItem(R.drawable.ic_baseline_apps, context.getString(R.string.proxy)),
                LiquidGlassBottomNav.NavItem(R.drawable.ic_baseline_view_list, context.getString(R.string.profiles)),
                LiquidGlassBottomNav.NavItem(R.drawable.ic_baseline_settings, context.getString(R.string.settings)),
            )
        )
        binding.bottomNav.setSelectedIndex(0, animate = false)
        (binding.bottomNav.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.bottomMargin = surface.insets.bottom + (8f * context.resources.displayMetrics.density).toInt()
            binding.bottomNav.layoutParams = lp
        }
        binding.bottomNav.setOnItemSelectedListener { index ->
            when (index) {
                1 -> request(Request.OpenProxy)
                2 -> request(Request.OpenProfiles)
                3 -> request(Request.OpenSettings)
            }
        }

    }

    fun request(request: Request) {
        requests.trySend(request)
    }
}
