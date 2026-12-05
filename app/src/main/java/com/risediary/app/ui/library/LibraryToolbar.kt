package com.risediary.app.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.risediary.app.data.library.LibrarySort
import com.risediary.app.data.library.LibraryViewMode
import com.risediary.app.ui.components.LocalPageBackEnabled
import com.risediary.app.ui.components.LocalPageEffectsActive
import com.risediary.app.ui.components.RiseGlassIconButton
import com.risediary.app.ui.components.RiseMenuMaxWidth
import com.risediary.app.ui.components.RiseMenuMinWidth
import com.risediary.app.ui.icons.AppIcons
import top.yukonga.miuix.kmp.basic.FloatingToolbar
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor

@Composable
internal fun LibraryToolbarHost(
    state: LibraryBrowserState,
    onSearch: () -> Unit,
    onView: (LibraryViewMode) -> Unit,
    onSort: (LibrarySort) -> Unit,
    onMoveSelection: () -> Unit,
    onDeleteSelection: () -> Unit,
    content: @Composable (toolbar: @Composable () -> Unit) -> Unit
) {
    val anchor = rememberGlassPopupAnchor()
    var viewing by remember(state.folderId) { mutableStateOf(false) }
    val active = LocalPageEffectsActive.current && LocalPageBackEnabled.current
    val enabled = active && !state.busy
    val canChangeView = enabled && state.selected.isEmpty()
    LaunchedEffect(canChangeView) { if (!canChangeView) viewing = false }

    Box(Modifier.fillMaxSize()) {
        content {
            if (state.selected.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiseGlassIconButton(onMoveSelection, enabled = enabled) {
                        Icon(AppIcons.Reorder, "移动所选", Modifier.size(22.dp))
                    }
                    RiseGlassIconButton(onDeleteSelection, enabled = enabled) {
                        Icon(AppIcons.Delete, "删除所选", Modifier.size(22.dp))
                    }
                }
            } else {
                FloatingToolbar(
                    modifier = Modifier.testTag("library-tools"),
                    outSidePadding = PaddingValues(0.dp)
                ) {
                    Row(Modifier.padding(horizontal = 2.dp)) {
                        IconButton(onSearch, Modifier.size(48.dp), enabled = enabled) {
                            Icon(AppIcons.Search, "搜索整个素材库", Modifier.size(20.dp))
                        }
                        IconButton(
                            { viewing = true },
                            Modifier.size(48.dp).glassPopupAnchor(anchor, cornerRadius = 24.dp)
                                .semantics { role = Role.Button },
                            enabled = canChangeView
                        ) {
                            Icon(
                                AppIcons.Tune, "视图与排序",
                                Modifier.size(20.dp).glassPopupAnchorContent(anchor)
                            )
                        }
                    }
                }
            }
        }

        if (active) GlassTransformPopup(
            show = viewing && canChangeView,
            onDismissRequest = { viewing = false },
            anchor = anchor,
            backdrop = null,
            anchorContent = { Icon(AppIcons.Tune, null, Modifier.size(20.dp)) },
            sizing = GlassPopupSizing(minWidth = RiseMenuMinWidth, maxWidth = RiseMenuMaxWidth),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            LibraryViewMenu(state.view, state.sort, onView = {
                if (viewing && canChangeView) {
                    viewing = false
                    onView(it)
                }
            }, onSort = {
                if (viewing && canChangeView) {
                    viewing = false
                    onSort(it)
                }
            })
        }
    }
}

@Composable
internal fun LibraryViewMenu(view: LibraryViewMode, sort: LibrarySort, onView: (LibraryViewMode) -> Unit, onSort: (LibrarySort) -> Unit) {
    LibraryMenuRow("网格", AppIcons.Dashboard, selected = view == LibraryViewMode.GRID) { onView(LibraryViewMode.GRID) }
    LibraryMenuRow("列表", AppIcons.List, selected = view == LibraryViewMode.LIST) { onView(LibraryViewMode.LIST) }
    LibraryMenuDivider()
    LibrarySort.entries.forEach { option ->
        val icon = when (option) { LibrarySort.NEWEST -> AppIcons.Schedule; LibrarySort.NAME -> AppIcons.Notes; LibrarySort.SIZE -> AppIcons.Storage; LibrarySort.DURATION -> AppIcons.Timer }
        LibraryMenuRow("按${option.label}", icon, selected = sort == option) { onSort(option) }
    }
}
