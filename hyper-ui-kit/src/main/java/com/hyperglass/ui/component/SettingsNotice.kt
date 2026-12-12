package com.hyperglass.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SettingsNotices(alive: Boolean, message: String, modifier: Modifier = Modifier) {
    if (alive) return
    Column(modifier = modifier.padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 8.dp)) {
        MiuixText(
            text = message,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}
