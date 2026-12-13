package com.leaf.hyperdragshare.codex

import com.hyperglass.ui.theme.LocalHyperTheme
import com.hyperglass.ui.util.PageScaffold
import com.hyperglass.ui.util.AppCard
import com.hyperglass.ui.util.firstCard
import com.hyperglass.ui.util.nextCard
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.HtmlViewer
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val PROJECT_URL = "https://github.com/chenran0408/MMGG"
private const val QQ_GROUP_NUMBER = "1129124392"

@Composable
fun DragShareAboutPage(
    context: Context,
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    var showGuide by rememberSaveable { mutableStateOf(false) }
    PageScaffold(
        title = "关于",
        isBlurEnabled = LocalHyperTheme.current.isBlurEnabled,
        onBack = onBack,
        dialogs = {
                FirstRunGuide(
                    context = context,
                    showOnFirstRun = false,
                    requested = showGuide,
                    onOpenDiagnostics = onOpenDiagnostics,
                    onDismiss = { showGuide = false },
                )
        },
    ) {
        item("about-header") {
            Column(Modifier.fillMaxWidth().firstCard(), horizontalAlignment = Alignment.CenterHorizontally) {
                val size = with(LocalDensity.current) { 80.dp.roundToPx() }
                val launcher = remember(context, size) {
                    requireNotNull(context.getDrawable(R.mipmap.ic_launcher)).toBitmap(size, size).asImageBitmap()
                }
                Image(launcher, null, Modifier.size(80.dp))
                Text("MMGG", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("v${BuildConfig.VERSION_NAME}",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 14.sp)
            }
        }
        item("about-guide") {
            AppCard(Modifier.nextCard()) {
                SettingsNavigationPreference(
                    title = "使用说明",
                    summary = "查看启用步骤和常用操作",
                    icon = MiuixIcons.Symbol.Book.toImageVector(),
                    onClick = { showGuide = true },
                )
            }
        }
        item("about-links") {
            AppCard(Modifier.nextCard()) {
                ArrowPreference(
                    title = "查看源代码",
                    startAction = { SettingsIcon(MiuixIcons.Symbol.HtmlViewer.toImageVector()) },
                    endActions = { DragShareLinkAction("GitHub") },
                    onClick = {
                        openUrl(context, PROJECT_URL, "未找到可打开项目地址的应用")
                    },
                )
                ArrowPreference(
                    title = "QQ 群组",
                    startAction = { SettingsIcon(MiuixIcons.Symbol.Community.toImageVector()) },
                    summary = QQ_GROUP_NUMBER,
                    endActions = { DragShareLinkAction("复制") },
                    onClick = {
                        copyQqGroupNumber(context)
                    },
                )
            }
        }
        item("about-licenses") {
            AppCard(Modifier.nextCard()) {
                ArrowPreference(
                    title = "开源许可",
                    startAction = { SettingsIcon(MiuixIcons.Symbol.Document.toImageVector()) },
                    endActions = { DragShareLinkAction("许可证") },
                    onClick = onOpenLicenses,
                )
            }
        }
    }
}

@Composable
internal fun DragShareLinkAction(text: String) {
    Text(
        text = text,
        fontSize = MiuixTheme.textStyles.body2.fontSize,
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
    )
}

private fun openUrl(context: Context, url: String, failureMessage: String) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, failureMessage, Toast.LENGTH_SHORT).show()
    }
}

private fun copyQqGroupNumber(context: Context) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
        as? android.content.ClipboardManager
    clipboard?.setPrimaryClip(
        android.content.ClipData.newPlainText("QQ 群号", QQ_GROUP_NUMBER),
    )
    Toast.makeText(
        context,
        if (clipboard == null) {
            "QQ 群号为 $QQ_GROUP_NUMBER"
        } else {
            "QQ 群号 $QQ_GROUP_NUMBER 已复制"
        },
        Toast.LENGTH_SHORT,
    ).show()
}
