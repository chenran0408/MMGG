package com.leaf.hyperdragshare.codex

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.hyperglass.ui.theme.LocalHyperTheme
import com.hyperglass.ui.util.PageScaffold
import com.hyperglass.ui.util.AppCard
import com.hyperglass.ui.util.firstCard
import com.hyperglass.ui.util.nextCard
import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.Report

@Composable
internal fun ActivationStatusCard(
    monitor: ActivationMonitorState,
    onOpenDiagnostics: () -> Unit,
) {
    val snapshot = monitor.snapshot
    val presentation = activationPresentation(snapshot, monitor.checking, monitor.portalInstalled, monitor.aicrInstalled)
    AppCard(Modifier.firstCard()) {
        SettingsNavigationPreference(
            title = presentation.homeTitle,
            summary = presentation.homeSummary,
            icon = if (presentation.overallState == ActivationState.NORMAL) MiuixIcons.Symbol.Ok.toImageVector() else MiuixIcons.Symbol.Info.toImageVector(),
            onClick = onOpenDiagnostics,
        )
    }
}

internal fun diagnosticImpact(snapshot: ActivationSnapshot?, status: ActivationPresentation): String? {
    if (snapshot == null || status.overallState == ActivationState.CHECKING) return null
    return when {
        status.pendingPortalSummary != null -> status.pendingPortalSummary
        status.missingPermissions.isNotEmpty() -> "中转站和悬浮工具需要悬浮窗权限，请在下方授权。"
        status.missingSoftware.isNotEmpty() -> status.missingSoftware.first().let { (name, impact) ->
            "缺少$name。$impact"
        }
        snapshot.portalRootDaemonUnreachable -> "按压取词无法连接 Root 守护进程。${status.homeSummary}"
        status.portalNeedsReload -> when {
            snapshot.injection == ActivationEvidence.UNAVAILABLE -> "传送门取词与拖拽受影响，当前版本的模块注入不可用。"
            snapshot.portalService == ActivationEvidence.UNAVAILABLE -> "传送门服务不可用，取词与拖拽受影响。"
            snapshot.rootInput == ActivationEvidence.UNAVAILABLE -> "按压取词受影响，触摸输入不可用。"
            else -> "按压取词受影响，取词服务不可用。"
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
    val portalNeedsReload = presentation.portalNeedsReload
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
            SmallTitle("功能状态")
            AppCard(Modifier.nextCard()) {
                BasicComponent(
                    title = presentation.diagnosticsTitle,
                    summary = diagnosticImpact(snapshot, presentation),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                )
                SettingsNavigationPreference(
                    title = if (monitor.refreshing) "正在检查…" else "重新检查",
                    icon = MiuixIcons.Symbol.Update.toImageVector(),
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
            val pending = presentation.pendingPortalSummary
            if (pending != null) {
                SimpleDiagnosticSection("传送门更改待生效", listOf(RuntimeAction.Android.title to pending)) {
                    runtimeAction = RuntimeAction.Android
                }
            } else if (portalNeedsReload && missingSoftware.none { it.first == "小米传送门" }) {
                SimpleDiagnosticSection("传送门待检查", listOf(RuntimeAction.ReloadApps.title to
                    "确认 LSPosed 作用域和 Root 授权后，可尝试重载")) { runtimeAction = RuntimeAction.ReloadApps }
            }
        }
        item("diagnostics-root") {
            SimpleDiagnosticSection("Root 状态", presentation.rootRows)
        }
        item("diagnostics-actions") {
            SmallTitle("处理入口")
            AppCard(Modifier.nextCard()) {
                SettingsNavigationPreference(
                    title = "问题反馈与诊断",
                    summary = "导出诊断 ZIP、运行触控专项检查或提交问题",
                    icon = MiuixIcons.Symbol.Report.toImageVector(),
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
    SmallTitle(title)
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
                    icon = MiuixIcons.Symbol.Info.toImageVector(),
                    onClick = onClick,
                )
            }
        }
    }
}
