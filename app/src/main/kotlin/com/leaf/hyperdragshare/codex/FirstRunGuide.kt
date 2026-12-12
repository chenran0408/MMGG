package com.leaf.hyperdragshare.codex

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.hyperglass.ui.util.AppDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val GUIDE_PREFERENCES = "first_run_guide"
private const val KEY_CONFIRMED = "confirmed"

internal fun guideVisible(requested: Boolean, showOnFirstRun: Boolean, confirmed: Boolean) =
    requested || (showOnFirstRun && !confirmed)

internal fun confirmGuide(context: Context, onDismiss: () -> Unit, onOpenDiagnostics: (() -> Unit)?) {
    context.getSharedPreferences(GUIDE_PREFERENCES, Context.MODE_PRIVATE)
        .edit().putBoolean(KEY_CONFIRMED, true).apply()
    onDismiss()
    onOpenDiagnostics?.invoke()
}

@Composable
private fun GuideStep(title: String, instruction: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface)
        Text(instruction, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
internal fun FirstRunGuide(
    context: Context,
    showOnFirstRun: Boolean = true,
    requested: Boolean = false,
    onDismiss: () -> Unit = {},
    onOpenDiagnostics: () -> Unit,
) {
    val preferences = remember(context) {
        context.getSharedPreferences(GUIDE_PREFERENCES, Context.MODE_PRIVATE)
    }
    var show by rememberSaveable(requested, showOnFirstRun) {
        mutableStateOf(guideVisible(requested, showOnFirstRun, preferences.getBoolean(KEY_CONFIRMED, false)))
    }
    val dismiss = {
        show = false
        onDismiss()
    }

    AppDialog(
        show = show,
        title = "开始使用 MMGG",
        onDismissRequest = dismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GuideStep("启用模块", "在 LSPosed 启用 MMGG 和推荐作用域，分别给 MMGG 和小米传送门授予 Root 权限，再重启手机。")
            GuideStep("单指拖动 / 双指分词", "单指长按看到预览后拖动，未拖就松手会取消。双指长按分词，图片先识字。")
            GuideStep("拖回聊天", "把中转站里的内容拖到聊天窗口，接收应用可能直接发送。")
            val buttons: @Composable (Modifier) -> Unit = { buttonModifier ->
                TextButton(text = "知道了", modifier = buttonModifier,
                    onClick = { if (show) confirmGuide(context, dismiss, null) })
                TextButton(
                    text = "运行诊断", modifier = buttonModifier,
                    onClick = { if (show) confirmGuide(context, dismiss, onOpenDiagnostics) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
            if (LocalDensity.current.fontScale > 1.3f) {
                buttons(Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons(Modifier.weight(1f)) }
            }
        }
    }
}
