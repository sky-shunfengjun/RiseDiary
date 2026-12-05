/* Copyright (C) 2026 sky-shunfengjun. SPDX-License-Identifier: GPL-3.0-only */
package com.risediary.app.ui.library

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.risediary.app.R
import com.risediary.app.data.library.LibraryRelocationStatus
import com.risediary.app.ui.components.InlineStatusContent
import com.risediary.app.ui.components.RiseContentIcon
import com.risediary.app.ui.components.RisePatternPage
import com.risediary.app.ui.components.RisePreferenceGroup
import com.risediary.app.ui.components.RisePreferenceLink
import com.risediary.app.ui.components.RiseUiSpacing
import com.risediary.app.ui.icons.AppIcons
import com.risediary.app.ui.settings.SettingsDivider
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class LibraryStorageAction {
    Move, Attach, Reauthorize, MoveInternal, Pause, Resume, Abandon, Retry
}

@Composable
internal fun LibraryStoragePage(
    state: LibraryRelocationStatus,
    busy: Boolean,
    controlsEnabled: Boolean,
    requestError: String?,
    onBack: () -> Unit,
    backupContent: @Composable () -> Unit = {},
    onAction: (LibraryStorageAction) -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val textStyles = MiuixTheme.textStyles
    val migrationInProgress = state.running || state.pending

    RisePatternPage(title = stringResource(R.string.library_storage_title), onBack = onBack) {
        RisePreferenceGroup(stringResource(R.string.library_storage_location)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(RiseUiSpacing.Content),
                horizontalArrangement = Arrangement.spacedBy(RiseUiSpacing.IconGap),
                verticalAlignment = Alignment.Top
            ) {
                RiseContentIcon(if (state.location.external) AppIcons.Folder else AppIcons.Storage)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(if (state.location.external) R.string.library_storage_external else R.string.library_storage_internal),
                        style = textStyles.headline1,
                        color = colors.onSurface
                    )
                    if (state.location.external) {
                        Text(
                            state.location.label ?: "RiseDiaryLibrary",
                            style = textStyles.body2,
                            color = colors.onSurfaceVariantSummary
                        )
                    }
                    Text(
                        stringResource(if (state.location.external) R.string.library_storage_external_hint else R.string.library_storage_internal_hint),
                        style = textStyles.body2,
                        color = colors.onSurfaceVariantSummary
                    )
                }
            }
        }

        if (busy && !state.running) {
            Row(
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.library_storage_processing), style = textStyles.body2)
            }
        }

        InlineStatusContent(
            listOfNotNull(
                stringResource(R.string.library_storage_unavailable).takeIf { !state.available },
                state.error,
                requestError
            ),
            onRetry = { onAction(LibraryStorageAction.Retry) },
            enabled = !busy
        )

        if (migrationInProgress) {
            LibraryMigrationGroup(state, busy, controlsEnabled, onAction)
        } else {
            RisePreferenceGroup(stringResource(R.string.library_storage_manage)) {
                if (state.available) {
                    RisePreferenceLink(
                        title = stringResource(R.string.library_storage_move),
                        summary = stringResource(R.string.library_storage_move_hint),
                        icon = AppIcons.Folder,
                        enabled = controlsEnabled,
                        onClick = { onAction(LibraryStorageAction.Move) }
                    )
                    if (state.location.external) {
                        SettingsDivider()
                        RisePreferenceLink(
                            title = stringResource(R.string.library_storage_move_internal),
                            summary = stringResource(R.string.library_storage_move_internal_hint),
                            icon = AppIcons.Storage,
                            enabled = controlsEnabled,
                            onClick = { onAction(LibraryStorageAction.MoveInternal) }
                        )
                    }
                    SettingsDivider()
                    RisePreferenceLink(
                        title = stringResource(R.string.library_storage_attach),
                        summary = stringResource(R.string.library_storage_attach_hint),
                        icon = AppIcons.Download,
                        enabled = controlsEnabled,
                        onClick = { onAction(LibraryStorageAction.Attach) }
                    )
                } else {
                    RisePreferenceLink(
                        title = stringResource(R.string.library_storage_reauthorize),
                        summary = stringResource(R.string.library_storage_reauthorize_hint),
                        icon = AppIcons.Refresh,
                        enabled = controlsEnabled,
                        onClick = { onAction(LibraryStorageAction.Reauthorize) }
                    )
                }
            }
        }
        backupContent()
    }
}

@Composable
private fun LibraryMigrationGroup(
    state: LibraryRelocationStatus,
    busy: Boolean,
    controlsEnabled: Boolean,
    onAction: (LibraryStorageAction) -> Unit
) {
    val context = LocalContext.current
    RisePreferenceGroup(stringResource(R.string.library_storage_migration)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(RiseUiSpacing.Content),
            horizontalArrangement = Arrangement.spacedBy(RiseUiSpacing.IconGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RiseContentIcon(AppIcons.Refresh)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    state.phase ?: stringResource(if (state.cleanup) R.string.library_storage_cleanup_pending else R.string.library_storage_migration_pending),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MiuixTheme.textStyles.body1
                )
                val total = state.total
                if (state.running && total != null && total > 0) {
                    Text(
                        stringResource(R.string.library_storage_amount_progress,
                            Formatter.formatFileSize(context, state.bytes), Formatter.formatFileSize(context, total)),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    LinearProgressIndicator(
                        progress = (state.bytes.toDouble() / total).toFloat().coerceIn(0f, 1f),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (state.running) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        if (state.running && state.phase == "正在复制并校验") {
            SettingsDivider()
            RisePreferenceLink(
                title = stringResource(R.string.library_storage_pause),
                icon = AppIcons.Pause,
                enabled = !busy,
                onClick = { onAction(LibraryStorageAction.Pause) }
            )
        }
        if (!state.running) {
            SettingsDivider()
            RisePreferenceLink(
                title = stringResource(if (state.cleanup) R.string.library_storage_retry_cleanup else R.string.library_storage_resume),
                icon = AppIcons.Refresh,
                enabled = controlsEnabled,
                onClick = { onAction(LibraryStorageAction.Resume) }
            )
            SettingsDivider()
            RisePreferenceLink(
                title = stringResource(R.string.library_storage_reauthorize),
                summary = stringResource(R.string.library_storage_pending_reauthorize_hint),
                icon = AppIcons.Folder,
                enabled = controlsEnabled,
                onClick = { onAction(LibraryStorageAction.Reauthorize) }
            )
            if (!state.cleanup) {
                SettingsDivider()
                RisePreferenceLink(
                    title = stringResource(R.string.library_storage_abandon),
                    icon = AppIcons.Close,
                    enabled = controlsEnabled,
                    onClick = { onAction(LibraryStorageAction.Abandon) }
                )
            }
        }
    }
}
