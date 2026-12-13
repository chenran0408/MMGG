package com.leaf.hyperdragshare.codex

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun LoadingContent(modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
internal fun SettingsNavigationPreference(
    title: String,
    summary: String? = null,
    icon: ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    ArrowPreference(
        title = title,
        summary = summary,
        enabled = enabled,
        startAction = { SettingsIcon(icon, enabled) },
        onClick = onClick,
    )
}

@Composable
internal fun SettingsIcon(
    icon: ImageVector,
    enabled: Boolean = true,
    padding: PaddingValues = PaddingValues(end = 12.dp),
) {
    val accent = MiuixTheme.colorScheme.primary
    Box(
        Modifier.padding(padding).size(32.dp).background(accent.copy(alpha = if (enabled) .11f else .05f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(21.dp),
            tint = if (enabled) accent else MiuixTheme.colorScheme.onSurfaceVariantActions.copy(alpha = .4f))
    }
}

@Composable
internal fun SettingsSectionTitle(title: String, icon: ImageVector) {
    Row(Modifier.padding(start = 28.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp),
            tint = MiuixTheme.colorScheme.onBackgroundVariant)
        SmallTitle(title, insideMargin = PaddingValues(start = 8.dp))
    }
}
