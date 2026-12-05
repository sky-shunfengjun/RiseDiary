/* Copyright (C) 2026 sky-shunfengjun. SPDX-License-Identifier: GPL-3.0-only */
package com.risediary.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.risediary.app.ui.blockInteractionsAndAccessibility
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.glassSurface
import top.yukonga.miuix.kmp.material.GlassShape

@Composable
internal fun RiseGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 48.dp,
    content: @Composable () -> Unit
) {
    if (enabled) {
        GlassIconButton(
            onClick = onClick, modifier = modifier.semantics { role = Role.Button },
            size = size, shadow = null, content = content
        )
    } else {
        IconButton(onClick = onClick, modifier = modifier.size(size), enabled = false) { content() }
    }
}

internal val RiseMenuMinWidth = 128.dp
internal val RiseMenuMaxWidth = 280.dp

/** The window only exists while the menu is visible or closing, so closed menus never take input. */
@Composable
internal fun RiseMenuPopup(
    show: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val active = LocalPageEffectsActive.current && LocalPageBackEnabled.current
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(active, show) {
        if (!active && show) dismiss()
    }
    if (!active) return

    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = show
    if (!visibility.currentState && visibility.isIdle) return

    val window = LocalWindowInfo.current.containerDpSize
    val maxWidth = (window.width - 16.dp).coerceAtLeast(0.dp).coerceAtMost(RiseMenuMaxWidth)
    val minWidth = RiseMenuMinWidth.coerceAtMost(maxWidth)
    val maxHeight = (window.height - 32.dp).coerceAtLeast(48.dp).coerceAtMost(460.dp)
    val margin = with(LocalDensity.current) { 8.dp.roundToPx() }
    var opensAboveAnchor by remember { mutableStateOf(false) }
    val positioner = remember(margin) { RiseMenuPositioner(margin) { opensAboveAnchor = it } }
    Popup(
        positioner,
        onDismissRequest = { if (show) dismiss() },
        properties = PopupProperties(focusable = show, dismissOnBackPress = show, dismissOnClickOutside = show)
    ) {
        val shape = GlassShape(GlassPopupDefaults.CornerRadius)
        val surface = glassSurface(backdrop = null, visuals = GlassPopupDefaults.visuals())
        val origin = TransformOrigin(
            pivotFractionX = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else 0f,
            pivotFractionY = if (opensAboveAnchor) 1f else 0f
        )
        AnimatedVisibility(
            visibleState = visibility,
            enter = fadeIn(GlassMotion.popupMorphFade(entering = true)) +
                scaleIn(GlassMotion.popupMorph(), initialScale = 0.88f, transformOrigin = origin),
            exit = fadeOut(GlassMotion.popupMorphFade(entering = false)) +
                scaleOut(GlassMotion.popupMorph(), targetScale = 0.94f, transformOrigin = origin)
        ) {
            Column(
                Modifier.blockInteractionsAndAccessibility(!show).widthIn(min = minWidth, max = maxWidth).width(IntrinsicSize.Max)
                    .heightIn(max = maxHeight).then(surface(shape))
                    .verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                content = content
            )
        }
    }
}

private class RiseMenuPositioner(
    private val margin: Int,
    private val onOpensAboveAnchor: (Boolean) -> Unit
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(0)
        val trailingX = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val below = anchorBounds.bottom
        val above = anchorBounds.top - popupContentSize.height
        val opensAbove = below > maxY && above >= margin
        onOpensAboveAnchor(opensAbove)
        return IntOffset(
            trailingX.coerceIn(margin.coerceAtMost(maxX), maxX),
            (if (opensAbove) above else below).coerceIn(margin.coerceAtMost(maxY), maxY)
        )
    }
}
