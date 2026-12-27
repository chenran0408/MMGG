package com.leaf.hyperdragshare.codex

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class TrayFilter(val label: String, val kind: String?) {
    All("全部", null), TextOnly("文字", StashStore.KIND_TEXT), Images("图片", StashStore.KIND_IMAGE)
}

internal class TrayContent(
    batches: List<List<StashStore.Entry>>,
    openedBatchId: String?,
    filter: TrayFilter,
) {
    val rows = if (openedBatchId != null) {
        batches.firstOrNull { it.first().batchId == openedBatchId }.orEmpty()
            .filter { filter.kind == null || it.kind == filter.kind }.map { listOf(it) }
    } else if (filter == TrayFilter.All) {
        batches
    } else {
        batches.map { batch -> batch.filter { it.kind == filter.kind } }.filter { it.isNotEmpty() }
    }
    val ids = rows.asSequence().flatten().mapTo(linkedSetOf()) { it.id }

    fun visibleSelection(selected: Set<String>) = selected.intersect(ids)

    fun toggleAll(selected: Set<String>) =
        if (selected.containsAll(ids)) selected - ids else selected + ids
}

@Composable
internal fun TrayFilters(current: TrayFilter, enabled: Boolean, onChange: (TrayFilter) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(50)
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup().background(colors.surfaceContainer, shape).padding(3.dp)) {
        val width = maxWidth / TrayFilter.entries.size
        val slide = animateDpAsState(width * current.ordinal, spring(.88f), label = "筛选位置")
        Box(Modifier.matchParentSize()) {
            Box(Modifier.offset { IntOffset(slide.value.roundToPx(), 0) }.width(width).fillMaxHeight()
                .background(colors.primary.copy(alpha = .14f), shape))
        }
        Row(Modifier.fillMaxWidth()) {
            TrayFilter.entries.forEach { option ->
                val selected = option == current
                val tint by animateColorAsState(if (selected) colors.primary else colors.onSurface, spring(.9f))
                Box(Modifier.weight(1f).heightIn(min = 38.dp).clip(shape)
                    .selectable(selected, enabled = enabled, role = Role.Tab, onClick = { onChange(option) }),
                    contentAlignment = Alignment.Center) {
                    Text(option.label, fontSize = 13.sp, color = tint)
                }
            }
        }
    }
}

@Composable
internal fun TrayAction(label: String, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val color = when {
        !enabled -> colors.onSurfaceVariantSummary.copy(alpha = .5f)
        destructive -> colors.error
        else -> colors.primary
    }
    Box(Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center) {
        Text(label, fontSize = 13.sp, color = color)
    }
}
