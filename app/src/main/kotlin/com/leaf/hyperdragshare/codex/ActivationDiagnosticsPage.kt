package com.leaf.hyperdragshare.codex

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.hyperglass.ui.theme.LocalHyperTheme
import com.hyperglass.ui.util.PageScaffold
import com.hyperglass.ui.util.AppCard
import com.hyperglass.ui.util.nextCard
import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Activity
import top.yukonga.miuix.kmp.icon.symbol.Feedback1
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Power
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search

internal fun diagnosticImpact(snapshot: ActivationSnapshot?, status: ActivationPresentation): String? {
    if (snapshot == null || status.overallState == ActivationState.CHECKING) return null
    return when {
        status.pendingPortalSummary != null -> status.pendingPortalSummary
        status.missingPermissions.isNotEmpty() -> "中转站和悬浮工具需要悬浮窗权限，请在下方授权。"
        status.missingSoftware.isNotEmpty() -> status.missingSoftware.first().let { (name, impact) ->
            "缺少$name。$impact"
        }
        snapshot.portalRootDaemonUnreachable -> "按压取词无法连接 Root 守护进程。请检查手机上已安装的 Root 版本，或导出诊断 ZIP。"
        status.portalNeedsReload -> when {
        snapshot.injection == ActivationEvidence.UNAVAILABLE -> "传送门取词与拖拽受影响，当前版本的模块注入不可用。重载小米传送门与 AI 引擎，并核对 LSPosed 作用域。"
            snapshot.portalService == ActivationEvidence.UNAVAILABLE -> "传送门服务不可用，取词与拖拽受影响。重载小米传送门与 AI 引擎。"
            snapshot.rootInput == ActivationEvidence.UNAVAILABLE -> "按压取词受影响，触摸输入不可用。重载小米传送门后重新检查。"
            else -> "按压取词受影响，取词服务不可用。重载小米传送门与 AI 引擎后重新检查。"
        }
        status.hasUnknown -> status.homeSummary ?: "部分依赖待确认，请重新检查。"
        else -> status.homeSummary
    }
}

@Composable
internal fun ActivationDiagnosticsPage(
    context: Context,
    monitor: ActivationMonitorState,
    onBack: () -> Unit,
    onOpenProblemDiagnostics: () -> Unit,
) {
    val snapshot = monitor.snapshot
    val presentation = activationPresentation(snapshot, monitor.checking, monitor.portalInstalled, monitor.aicrInstalled)
    val missingPermissions = presentation.missingPermissions
    val missingSoftware = presentation.missingSoftware
    var runtimeAction by rememberSaveable { mutableStateOf<RuntimeAction?>(null) }
    PageScaffold(
        title = "运行诊断",
        isBlurEnabled = LocalHyperTheme.current.isBlurEnabled,
        onBack = onBack,
        dialogs = {
            RuntimeActionDialog(context, runtimeAction, onDismiss = { runtimeAction = null },
                onAppReloaded = monitor.refresh)
        },
    ) {
        item("diagnostics-summary") {
            SettingsSectionTitle("功能状态", MiuixIcons.Symbol.Activity.toImageVector())
            AppCard(Modifier.nextCard()) {
                BasicComponent(
                    title = presentation.diagnosticsTitle,
                    startAction = { SettingsIcon(MiuixIcons.Symbol.Activity.toImageVector()) },
                    summary = diagnosticImpact(snapshot, presentation),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                )
                SettingsNavigationPreference(
                    title = if (monitor.refreshing) "正在检查…" else "重新检查",
                    icon = MiuixIcons.Symbol.Search.toImageVector(),
                    enabled = !monitor.refreshing,
                    onClick = monitor.refresh,
                )
            }
        }
        item("diagnostics-permissions") {
            if (missingPermissions.isNotEmpty()) {
                SimpleDiagnosticSection("悬浮工具", missingPermissions.map { "去授权：$it" to "允许 MMGG 显示悬浮窗" }) {
                    openOverlayPermissionSettings(context)
                }
            }
        }
        item("diagnostics-software") {
            if (missingSoftware.isNotEmpty()) {
                SimpleDiagnosticSection("缺少软件", missingSoftware.map { (name, impact) ->
                    name to "${impact}请从系统组件更新或设备厂商提供的渠道安装。"
                })
            }
        }
        item("diagnostics-reload") {
            SettingsSectionTitle("重载与重启", MiuixIcons.Symbol.Refresh.toImageVector())
            AppCard(Modifier.nextCard()) {
                SettingsNavigationPreference(
                    title = RuntimeAction.ReloadApps.title,
                    summary = "重载小米传送门与 AI 引擎",
                    icon = MiuixIcons.Symbol.Refresh.toImageVector(),
                    onClick = { runtimeAction = RuntimeAction.ReloadApps },
                )
                SettingsNavigationPreference(
                    title = "软重启 Android",
                    icon = MiuixIcons.Symbol.Power.toImageVector(),
                    onClick = { runtimeAction = RuntimeAction.Android },
                )
            }
        }
        item("diagnostics-root") {
            SimpleDiagnosticSection("Root 状态", presentation.rootRows)
        }
        item("diagnostics-actions") {
            SettingsSectionTitle("处理入口", MiuixIcons.Symbol.Help.toImageVector())
            AppCard(Modifier.nextCard()) {
                SettingsNavigationPreference(
                    title = "问题反馈与诊断",
                    icon = MiuixIcons.Symbol.Feedback1.toImageVector(),
                    onClick = onOpenProblemDiagnostics,
                )
            }
        }
    }
}

@Composable
private fun SimpleDiagnosticSection(
    title: String,
    rows: List<Pair<String, String>>,
    onClick: (() -> Unit)? = null,
) {
    if (rows.isEmpty()) return
    SettingsSectionTitle(title, MiuixIcons.Symbol.Info.toImageVector())
    AppCard(Modifier.nextCard()) {
        rows.forEach { (name, detail) ->
            if (onClick == null) {
                BasicComponent(
                    title = name,
                    summary = detail,
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                )
            } else {
                SettingsNavigationPreference(
                    title = name,
                    summary = detail,
                    icon = MiuixIcons.Symbol.Lock.toImageVector(),
                    onClick = onClick,
                )
            }
        }
    }
}
