/* Copyright (C) 2026 sky-shunfengjun. SPDX-License-Identifier: GPL-3.0-only */
package com.risediary.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.risediary.app.R
import com.risediary.app.ui.icons.AppIcons
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassPopupItem

data class RiseTopAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val enabled: Boolean = true
)

/** Nested previews inherit their host's consumed system bars explicitly. */
val LocalRisePageInsets = staticCompositionLocalOf<WindowInsets?> { null }

@Composable
fun RisePrimaryAction(
    text: String,
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    icon: ImageVector = AppIcons.Save,
    enabled: Boolean = true
) = LiquidActionButton(text, icon, onClick, backdrop, modifier, enabled)

/** Order actions by priority (usually Add first); overflow never drops disabled actions. */
@Composable
fun RiseTopActions(actions: List<RiseTopAction>, availableSlots: Int, modifier: Modifier = Modifier) {
    val placement = topActionPlacement(actions.size, availableSlots)
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(placement.overflowIndices, actions.map { it.label }) { expanded = false }
    val moreLabel = stringResource(R.string.action_more)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        placement.directIndices.forEach { index ->
            val action = actions[index]
            RiseGlassIconButton(action.onClick, enabled = action.enabled) {
                Icon(action.icon, action.label, Modifier.size(22.dp))
            }
        }
        if (placement.overflowIndices.isNotEmpty()) {
            Box {
                RiseGlassIconButton({ expanded = true }) {
                    Icon(AppIcons.DragHandle, moreLabel, Modifier.size(22.dp))
                }
                RiseMenuPopup(expanded, onDismiss = { expanded = false }) {
                    placement.overflowIndices.forEach { index ->
                        val action = actions[index]
                        GlassPopupItem(
                            text = action.label, icon = action.icon, enabled = action.enabled,
                            modifier = Modifier.heightIn(min = 48.dp),
                            onClick = { expanded = false; action.onClick() }
                        )
                    }
                }
            }
        }
    }
}

/** A scrollable content surface, not a card. Background/return/backdrop stay in the existing host. */
@Composable
fun RisePatternPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: List<RiseTopAction> = emptyList(),
    bottomAction: (@Composable (Backdrop) -> Unit)? = null,
    windowInsets: WindowInsets = LocalRisePageInsets.current ?: WindowInsets.systemBars,
    content: @Composable ColumnScope.() -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    val scrollState = rememberScrollState()
    val blurProgress = rememberTopBlurProgress(scrollState)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val room = maxWidth.value - 20f - 48f - 14f - 72f * fontScale.coerceAtLeast(1f) - 12f
        val slots = (room / 48f).toInt().coerceIn(1, 2)
        val placement = topActionPlacement(actions.size, slots)
        val visibleCount = placement.directIndices.size + if (placement.overflowIndices.isEmpty()) 0 else 1
        SecondaryPageScaffold(
            title, onBack, actions = { RiseTopActions(actions, slots) },
            topBarActionsWidth = (visibleCount * 48).dp, topBlurProgress = blurProgress,
            bottomAction = bottomAction, adaptiveBottomActionSpace = true, windowInsets = windowInsets
        ) { padding ->
            Column(Modifier.fillMaxSize().verticalScroll(scrollState)
                .padding(padding).consumeWindowInsets(windowInsets).imePadding(),
                verticalArrangement = Arrangement.spacedBy(RiseUiSpacing.Group), content = content)
        }
    }
}
