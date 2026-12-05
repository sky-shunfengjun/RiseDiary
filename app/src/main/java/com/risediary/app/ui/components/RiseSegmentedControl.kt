/* Copyright (C) 2026 sky-shunfengjun. SPDX-License-Identifier: GPL-3.0-only */
package com.risediary.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.capsule.ContinuousCapsule
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun RiseSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    containerHeight: Dp = 40.dp,
    labelFontSize: TextUnit = 12.sp,
    icons: List<ImageVector> = emptyList(),
    showSelectionShadow: Boolean = true
) {
    if (options.isEmpty()) return
    val currentIndex = selectedIndex.coerceIn(options.indices)
    var visualIndex by remember(options) { mutableIntStateOf(currentIndex) }
    var pendingIndex by remember(options) { mutableStateOf<Int?>(null) }
    val onSelect by rememberUpdatedState(onSelected)
    LaunchedEffect(currentIndex, options) { visualIndex = currentIndex }
    LaunchedEffect(pendingIndex, options) {
        val index = pendingIndex ?: return@LaunchedEffect
        withFrameNanos {}
        onSelect(index)
        if (pendingIndex == index) pendingIndex = null
    }
    val select: (Int) -> Unit = { index ->
        if (index in options.indices && index != visualIndex) {
            visualIndex = index
            pendingIndex = index
        }
    }

    val colors = MiuixTheme.colorScheme
    val density = LocalDensity.current
    val style = TextStyle(color = colors.onSurface, fontSize = labelFontSize, textAlign = TextAlign.Center)
    val measurementStyle = style.copy(fontWeight = FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    val backdrop = rememberLayerBackdrop()
    val contentPadding = 3.dp
    val labelPadding = 8.dp
    val iconSize = 20.dp
    val iconGap = 8.dp

    BoxWithConstraints(modifier) {
        val trackPadding = with(density) { (contentPadding * 2).roundToPx() }
        val labelInsets = with(density) { labelPadding.roundToPx() * 2 }
        val iconInsets = with(density) { (iconSize + iconGap).roundToPx() }
        val preferredTabWidth = options.indices.maxOf { index ->
            measurer.measure(options[index], measurementStyle).size.width + labelInsets +
                if (icons.getOrNull(index) != null) iconInsets else 0
        }
        val preferredWidth = preferredTabWidth * options.size + trackPadding
        val scrollable = constraints.hasBoundedWidth && preferredWidth > constraints.maxWidth
        val tabWidth = when {
            scrollable -> preferredTabWidth.coerceAtMost((constraints.maxWidth - trackPadding).coerceAtLeast(1))
            constraints.hasBoundedWidth -> ((constraints.maxWidth - trackPadding) / options.size).coerceAtLeast(1)
            else -> preferredTabWidth
        }
        val actualWidth = if (scrollable) tabWidth * options.size + trackPadding
            else if (constraints.hasBoundedWidth) constraints.maxWidth else preferredWidth
        val textHeight = options.indices.maxOf { index ->
            val iconWidth = if (icons.getOrNull(index) != null) iconInsets else 0
            val textWidth = (tabWidth - labelInsets - iconWidth).coerceAtLeast(1)
            measurer.measure(options[index], measurementStyle, constraints = Constraints(maxWidth = textWidth)).size.height
        }
        val height = maxOf(containerHeight, with(density) { textHeight.toDp() } + 12.dp + contentPadding * 2)
        val scrollModifier = if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier

        Box(scrollModifier) {
            Box(Modifier.width(with(density) { actualWidth.toDp() })) {
                Box(
                    Modifier.matchParentSize().layerBackdrop(backdrop)
                        .background(colors.onSurface.copy(alpha = 0.035f), ContinuousCapsule)
                )
                LiquidBottomTabs(
                    selectedTabIndex = { visualIndex },
                    onTabSelected = select,
                    backdrop = backdrop,
                    tabsCount = options.size,
                    modifier = Modifier.fillMaxWidth().selectableGroup(),
                    containerHeight = height,
                    contentPadding = contentPadding,
                    showSelectionShadow = showSelectionShadow,
                    selectionDragEnabled = !scrollable
                ) {
                    options.forEachIndexed { index, option ->
                        LiquidBottomTab({ select(index) }, Modifier.semantics { selected = index == visualIndex }) {
                            Row(
                                Modifier.padding(horizontal = labelPadding),
                                horizontalArrangement = Arrangement.spacedBy(iconGap),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                icons.getOrNull(index)?.let { Icon(it, null, Modifier.size(iconSize), tint = colors.onSurface) }
                                BasicText(option, style = if (index == visualIndex) measurementStyle else style)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Keep the compact range selectors at the trailing edge of their card headers. */
@Composable
internal fun CompactRangeSwitcher(
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    controlWidth: Dp = 124.dp,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        RiseSegmentedControl(
            options, selectedIndex, onSelected, Modifier.width(controlWidth),
            containerHeight = 38.dp, showSelectionShadow = false
        )
    }
}
