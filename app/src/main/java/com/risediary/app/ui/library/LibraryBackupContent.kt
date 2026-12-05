/* Copyright (C) 2026 sky-shunfengjun. SPDX-License-Identifier: GPL-3.0-only */
package com.risediary.app.ui.library

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.risediary.app.R
import com.risediary.app.data.library.LibraryBackupPreview
import com.risediary.app.data.library.LibraryBackupStatus
import com.risediary.app.ui.components.*
import com.risediary.app.ui.icons.AppIcons
import com.risediary.app.ui.settings.SettingsDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun LibraryBackupGroup(status: LibraryBackupStatus, enabled: Boolean, onExport: () -> Unit,
    onRestore: () -> Unit, onCancel: () -> Unit, onRetry: () -> Unit, onDiscard: () -> Unit, onDismiss: () -> Unit
) {
    RisePreferenceGroup(stringResource(R.string.library_backup_title)) {
        RisePreferenceLink(stringResource(R.string.library_backup_export), onExport,
            summary = stringResource(R.string.library_backup_export_hint), icon = AppIcons.Upload,
            enabled = enabled && !status.pending)
        SettingsDivider()
        RisePreferenceLink(stringResource(R.string.library_backup_restore), onRestore,
            summary = stringResource(R.string.library_backup_restore_hint), icon = AppIcons.Download,
            enabled = enabled && !status.pending)
        if (status.message != null) {
            SettingsDivider()
            LibraryBackupProgress(status, enabled, onCancel, onRetry, onDiscard, onDismiss,
                Modifier.padding(RiseUiSpacing.Content))
        }
    }
}

@Composable
internal fun LibraryBackupProgress(status: LibraryBackupStatus, enabled: Boolean, onCancel: () -> Unit,
    onRetry: () -> Unit, onDiscard: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier
) {
    val message = status.message ?: return
    val context = LocalContext.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = if (status.failed) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurface)
        if (status.running) {
            if (status.total != null && status.total > 0L) {
                Text(stringResource(R.string.library_transfer_bytes, Formatter.formatFileSize(context, status.bytes),
                    Formatter.formatFileSize(context, status.total)), style = MiuixTheme.textStyles.body2)
                LinearProgressIndicator(progress = (status.bytes.toDouble() / status.total).toFloat().coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth())
            } else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            TextButton(stringResource(R.string.action_cancel), onCancel)
        } else if (status.pending) {
            TextButton(stringResource(R.string.action_retry), onRetry, enabled = enabled)
            TextButton(stringResource(R.string.library_backup_discard), onDiscard)
        } else TextButton(stringResource(R.string.library_dismiss_transfer), onDismiss)
    }
}

@Composable
internal fun LibraryBackupPreviewDialog(preview: LibraryBackupPreview, busy: Boolean, onClose: () -> Unit, onRestore: () -> Unit) {
    val plan = preview.plan
    val context = LocalContext.current
    LiquidAlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.library_backup_preview_title)) },
        text = {
            Text(stringResource(R.string.library_backup_preview_summary, plan.assets.size, plan.skipped,
                plan.folders.size, Formatter.formatFileSize(context, plan.bytes)))
        },
        confirmAction = RiseDialogAction(stringResource(R.string.library_backup_start_restore), onRestore,
            DialogActionTone.Normal, enabled = !busy),
        dismissAction = RiseDialogAction(stringResource(R.string.action_cancel), onClose, DialogActionTone.Normal, enabled = !busy)
    )
}
