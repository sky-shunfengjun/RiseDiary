package com.risediary.app.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import com.risediary.app.data.library.*
import com.risediary.app.ui.components.*
import com.risediary.app.ui.icons.AppIcons
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class LibraryNameRequest(val key: String?, val name: String)

@Composable
internal fun LibraryPopup(show: Boolean, dismiss: () -> Unit, content: @Composable () -> Unit) {
    RiseMenuPopup(show, dismiss) { content() }
}

@Composable
internal fun LibraryMenuRow(text: String, icon: ImageVector, selected: Boolean = false, destructive: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    GlassPopupItem(
        text = text, icon = icon, onClick = onClick, enabled = enabled, selected = selected,
        modifier = Modifier.heightIn(min = 48.dp),
        contentColor = if (destructive) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceContainer
    )
}

@Composable
internal fun LibraryMenuDivider() = HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))

@Composable
internal fun LibraryNameDialog(request: LibraryNameRequest, busy: Boolean, error: String?, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember(request) { mutableStateOf(request.name) }
    LiquidAlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(if (request.key == null) "新建文件夹" else "重命名") },
        text = { RiseLabeledField("名称", name, { name = it.take(1000) }, error = error, enabled = !busy) },
        confirmAction = RiseDialogAction(if (busy) "保存中…" else "保存", { onConfirm(name) }, DialogActionTone.Normal, enabled = !busy && name.isNotBlank()),
        dismissAction = RiseDialogAction("取消", onDismiss, DialogActionTone.Normal, enabled = !busy))
}

@Composable
internal fun LibraryMoveDialog(snapshot: LibrarySnapshot, keys: Set<String>, current: String?, busy: Boolean, error: String?,
    onDismiss: () -> Unit, onConfirm: (String?) -> Unit) {
    val tree = remember(snapshot) { LibraryTree(snapshot) }
    val selection = remember(snapshot, keys) { runCatching { tree.selection(keys) }.getOrNull() }
    val blocked = selection?.folderIds.orEmpty()
    var target by remember(keys) { mutableStateOf(current?.takeIf { it !in blocked }) }
    val exists = target == null || snapshot.folders.any { it.id == target }
    LiquidAlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text("移动到") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tree.path(target), maxLines = 3, overflow = TextOverflow.Ellipsis, style = MiuixTheme.textStyles.body2)
            if (target != null) TextButton("返回上一级", { target = snapshot.folders.firstOrNull { it.id == target }?.parentId }, enabled = !busy)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                val children = snapshot.folders.filter { it.parentId == target && it.id !in blocked }.sortedBy { it.name }
                if (children.isEmpty()) item { RiseEmptyState("此位置没有下级文件夹") }
                items(children, key = { it.id }) { folder -> RiseListItem(folder.name, { if (!busy) target = folder.id },
                    modifier = Modifier.fillMaxWidth(), icon = AppIcons.Folder) { Icon(AppIcons.ChevronRight, null, Modifier.size(20.dp)) } }
            }
            RiseFieldError(if (selection == null || !exists) "内容已经变化，请关闭后重新选择" else error)
        }
    }, confirmAction = RiseDialogAction(if (busy) "移动中…" else "移动到这里", { onConfirm(target) }, DialogActionTone.Normal,
        enabled = !busy && selection != null && exists && target !in blocked),
        dismissAction = RiseDialogAction("取消", onDismiss, DialogActionTone.Normal, enabled = !busy))
}
