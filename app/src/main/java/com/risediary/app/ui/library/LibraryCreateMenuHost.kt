package com.risediary.app.ui.library

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.risediary.app.ui.blockInteractionsAndAccessibility
import com.risediary.app.ui.components.LiquidGlassButton
import com.risediary.app.ui.components.LocalPageBackEnabled
import com.risediary.app.ui.components.LocalPageEffectsActive
import com.risediary.app.ui.components.RiseMenuMaxWidth
import com.risediary.app.ui.components.RiseMenuMinWidth
import com.risediary.app.ui.icons.AppIcons
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun LibraryCreateMenuHost(
    enabled: Boolean,
    onImport: () -> Unit,
    onCreateFolder: () -> Unit,
    content: @Composable (addButton: @Composable (Backdrop) -> Unit) -> Unit
) {
    val active = LocalPageEffectsActive.current && LocalPageBackEnabled.current
    val canOpen = active && enabled
    var expanded by remember { mutableStateOf(false) }
    var hostBounds by remember { mutableStateOf(Rect.Zero) }
    var buttonBounds by remember { mutableStateOf(Rect.Zero) }
    val show = expanded && canOpen
    LaunchedEffect(canOpen) { if (!canOpen) expanded = false }

    Box(Modifier.fillMaxSize().onGloballyPositioned { hostBounds = it.boundsInWindow() }) {
        content { backdrop ->
            // Read the fixed anchor outside the button's animated glass layer.
            Box(Modifier.size(52.dp).onGloballyPositioned { buttonBounds = it.boundsInWindow() }) {
                LiquidGlassButton(
                    onClick = { expanded = true }, backdrop = backdrop,
                    modifier = Modifier.size(52.dp).testTag("library-create-action"),
                    enabled = canOpen, isInteractive = canOpen,
                    tint = MiuixTheme.colorScheme.primary.copy(alpha = .035f),
                    height = 52.dp, horizontalPadding = 0.dp,
                    highlightIntensity = .36f, highlightRadiusMultiplier = .98f, pressExpansion = 2.dp
                ) {
                    Icon(
                        AppIcons.Add, "添加素材", Modifier.size(24.dp),
                        tint = MiuixTheme.colorScheme.onSurface.copy(alpha = if (canOpen) 1f else .38f)
                    )
                }
            }
        }

        if (active && buttonBounds.width > 0f && buttonBounds.top > hostBounds.top) {
            val excludedHeight = with(LocalDensity.current) {
                (hostBounds.bottom - buttonBounds.top).coerceAtLeast(0f).toDp()
            }
            // Make the button's top edge the popup viewport's lower edge, so the
            // native menu opens upward on both the library root and folder pages.
            if (show) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(excludedHeight)
                    .pointerInput(Unit) { detectTapGestures { expanded = false } }
            )
            Box(Modifier.matchParentSize().padding(bottom = excludedHeight)) {
                GlassPopup(
                    show = show,
                    onDismissRequest = { expanded = false },
                    anchorBounds = Rect(buttonBounds.left, buttonBounds.top, buttonBounds.right, buttonBounds.top),
                    backdrop = null,
                    modifier = Modifier.blockInteractionsAndAccessibility(!show),
                    sizing = GlassPopupSizing(
                        minWidth = RiseMenuMinWidth, maxWidth = RiseMenuMaxWidth, safeMargin = 8.dp
                    ),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    LibraryMenuRow("导入视频", AppIcons.Download) {
                        if (expanded && canOpen) {
                            expanded = false
                            onImport()
                        }
                    }
                    LibraryMenuRow("新建文件夹", AppIcons.Folder) {
                        if (expanded && canOpen) {
                            expanded = false
                            onCreateFolder()
                        }
                    }
                }
            }
        }
    }
}
