package com.hyperglass.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hyperglass.ui.util.AppCard
import com.hyperglass.ui.util.LocalCardGlass
import com.hyperglass.ui.util.LocalOs4Ui
import com.hyperglass.ui.util.firstCard
import com.hyperglass.ui.util.isInDarkTheme
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

enum class BentoStatus {
    Active, Inactive, Warning, Accent, Neutral;

    val defaultIcon: ImageVector
        get() = when (this) {
            Active -> Icons.Rounded.CheckCircleOutline
            Inactive -> Icons.Rounded.ErrorOutline
            Warning -> Icons.Rounded.WarningAmber
            Accent -> Icons.Rounded.Info
            Neutral -> Icons.Rounded.HelpOutline
        }
}

data class BentoStatusCardSpec(
    val status: BentoStatus,
    val title: String,
    val subtitle: String,
    val icon: ImageVector = status.defaultIcon,
    val onClick: (() -> Unit)? = null,
)

data class BentoMetricCardSpec(val value: String, val label: String)

internal fun bentoStatusColors(status: BentoStatus, dark: Boolean): Pair<Color, Color> = when (status) {
    BentoStatus.Active -> Color(if (dark) 0xFF1A3825 else 0xFFDFFAE4) to Color(0xFF36D167)
    BentoStatus.Inactive -> Color(if (dark) 0xFF3D1C1C else 0xFFFDE8E8) to Color(0xFFDC3545)
    BentoStatus.Warning -> Color(if (dark) 0xFF423015 else 0xFFFFF0CD) to Color(0xFFE99A22)
    BentoStatus.Accent -> Color(if (dark) 0xFF212D49 else 0xFFE6EDFF) to Color(0xFF3578F6)
    BentoStatus.Neutral -> Color(if (dark) 0xFF303238 else 0xFFEEF0F3) to Color(if (dark) 0xFFBCC1CA else 0xFF606672)
}

internal fun stackBentoCards(width: Float, fontScale: Float) = width < 320f * fontScale

@Composable
fun BentoHeroGrid(
    primary: BentoStatusCardSpec,
    topMetric: BentoMetricCardSpec,
    bottomMetric: BentoMetricCardSpec,
    modifier: Modifier = Modifier.firstCard(),
) {
    BoxWithConstraints(Modifier.fillMaxWidth().then(modifier)) {
        if (stackBentoCards(maxWidth.value, LocalDensity.current.fontScale)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusCard(primary, Modifier.fillMaxWidth())
                MetricCard(topMetric)
                MetricCard(bottomMetric)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusCard(primary, Modifier.weight(1.45f))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(topMetric)
                    MetricCard(bottomMetric)
                }
            }
        }
    }
}

@Composable
private fun StatusCard(spec: BentoStatusCardSpec, modifier: Modifier) {
    val colors = MiuixTheme.colorScheme
    val dark = isInDarkTheme()
    val dynamic = MiuixTheme.isDynamicColor
    val (fill, tint) = if (dynamic) {
        when (spec.status) {
            BentoStatus.Active -> colors.secondaryContainer to colors.primary
            BentoStatus.Inactive -> colors.errorContainer to colors.error
            BentoStatus.Warning -> bentoStatusColors(spec.status, dark)
            BentoStatus.Accent -> colors.primaryContainer to colors.primary
            BentoStatus.Neutral -> colors.surfaceContainer to colors.onSurfaceVariantSummary
        }
    } else {
        bentoStatusColors(spec.status, dark)
    }
    val frame = if (LocalOs4Ui.current && LocalCardGlass.current) {
        Modifier.glassPanel(
            backdrop = null,
            shape = GlassShape(CardDefaults.CornerRadius),
            stroke = GlassEdgeStrokes.forTheme(dark),
            shadow = GlassShadows.Regular,
            fallback = Modifier,
        )
    } else Modifier
    Card(modifier = modifier.then(frame).semantics { liveRegion = LiveRegionMode.Polite },
        colors = CardDefaults.defaultColors(color = fill), onClick = spec.onClick, showIndication = spec.onClick != null,
        pressFeedbackType = PressFeedbackType.Tilt) {
        Box(Modifier.fillMaxWidth().heightIn(min = 174.dp)
            .background(Brush.linearGradient(listOf(fill, tint.copy(alpha = 0.18f))))) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = tint.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).size(42.dp),
            )
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 58.dp)) {
                Text(spec.title, style = MiuixTheme.textStyles.title3,
                    fontWeight = FontWeight.SemiBold)
                Text(spec.subtitle,
                    style = MiuixTheme.textStyles.body2)
            }
        }
    }
}

@Composable
private fun MetricCard(spec: BentoMetricCardSpec) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.heightIn(min = 82.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center) {
            Text(spec.value, style = MiuixTheme.textStyles.title3, fontWeight = FontWeight.SemiBold)
            Text(spec.label, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}
