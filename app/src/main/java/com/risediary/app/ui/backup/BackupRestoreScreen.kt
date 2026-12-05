package com.risediary.app.ui.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.risediary.app.R
import com.risediary.app.data.DataMaintenanceGate
import com.risediary.app.ui.components.DialogActionTone
import com.risediary.app.ui.components.LiquidAlertDialog
import com.risediary.app.ui.components.LiquidSnackbarTone
import com.risediary.app.ui.components.RiseDialogAction
import com.risediary.app.ui.components.RiseLabeledField
import com.risediary.app.ui.components.RisePatternPage
import com.risediary.app.ui.components.RisePreferenceGroup
import com.risediary.app.ui.components.RisePreferenceLink
import com.risediary.app.ui.components.RiseUiSpacing
import com.risediary.app.ui.components.showLiquidSnackbar
import com.risediary.app.ui.icons.AppIcons
import com.risediary.app.ui.navigation3.LocalNavigator
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun BackupRestoreScreen(
    snackbarHostState: SnackbarHostState,
    vm: BackupViewModel = hiltViewModel()
) {
    val navigator = LocalNavigator.current
    val state by vm.state.collectAsStateWithLifecycle()
    val previewMessage by vm.previewMessage.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val maintenanceState by vm.maintenanceState.collectAsStateWithLifecycle()
    val showClearDialog by vm.showClearConfirm.collectAsStateWithLifecycle()
    // File picker for import
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let(vm::importBackup)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        uri?.let(vm::exportBackupTo)
    }

    // Show snackbar on state changes
    LaunchedEffect(state, message, snackbarHostState) {
        when (state) {
            BackupState.SUCCESS -> {
                try {
                    snackbarHostState.showLiquidSnackbar(
                        message = message,
                        tone = LiquidSnackbarTone.SUCCESS
                    )
                } finally {
                    vm.resetState()
                }
            }
            BackupState.ERROR -> {
                try {
                    snackbarHostState.showLiquidSnackbar(
                        message = message,
                        tone = LiquidSnackbarTone.ERROR
                    )
                } finally {
                    vm.resetState()
                }
            }
            else -> {}
        }
    }

    val working = state == BackupState.WORKING
    val canStart = !working && maintenanceState == DataMaintenanceGate.State.IDLE
    var showExportConfirm by remember { mutableStateOf(false) }

    RisePatternPage(
        title = stringResource(R.string.settings_backup),
        onBack = {
            vm.discardRestore()
            navigator.pop()
        }
    ) {
        if (maintenanceState == DataMaintenanceGate.State.RECOVERY_REQUIRED) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.data_recovery_required), color = MiuixTheme.colorScheme.error)
                TextButton(
                    text = stringResource(R.string.data_retry_recovery),
                    enabled = !working,
                    onClick = vm::retryRecovery
                )
            }
        }
        if (working && preview == null) {
            Row(
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(
                    message.ifBlank { stringResource(R.string.backup_processing) },
                    modifier = Modifier.weight(1f),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.body2
                )
            }
        }

        RisePreferenceGroup(stringResource(R.string.backup_transfer_section)) {
            RisePreferenceLink(
                title = stringResource(R.string.backup_export_section),
                summary = stringResource(R.string.backup_export_description),
                icon = AppIcons.Upload,
                enabled = canStart,
                onClick = { showExportConfirm = true }
            )
            HorizontalDivider(modifier = Modifier.padding(start = RiseUiSpacing.Content + RiseUiSpacing.Icon + RiseUiSpacing.IconGap, end = RiseUiSpacing.Content))
            RisePreferenceLink(
                title = stringResource(R.string.backup_select_file),
                summary = stringResource(R.string.backup_restore_description),
                icon = AppIcons.Download,
                enabled = canStart,
                onClick = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }
            )
        }

        RisePreferenceGroup(stringResource(R.string.backup_clear_section)) {
            Column(
                modifier = Modifier.padding(RiseUiSpacing.Content),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    stringResource(R.string.backup_clear_description),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Button(
                    onClick = vm::showClearDialog,
                    enabled = canStart,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        color = MiuixTheme.colorScheme.error,
                        contentColor = Color.White
                    )
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(AppIcons.DeleteForever, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.backup_clear_all))
                    }
                }
            }
        }
    }

    if (showExportConfirm) {
        LiquidAlertDialog(
            onDismissRequest = { showExportConfirm = false },
            title = { Text(stringResource(R.string.backup_confirm_export_title)) },
            text = { Text(stringResource(R.string.backup_confirm_export_message)) },
            confirmAction = RiseDialogAction(
                text = stringResource(R.string.backup_confirm_export_title),
                onClick = {
                    showExportConfirm = false
                    if (vm.needsUserSelectedExportDestination) {
                        exportLauncher.launch(vm.defaultFilename())
                    } else {
                        vm.exportBackup()
                    }
                },
                tone = DialogActionTone.Normal,
                enabled = canStart
            ),
            dismissAction = RiseDialogAction(
                text = stringResource(R.string.action_cancel),
                onClick = { showExportConfirm = false },
                tone = DialogActionTone.Normal
            )
        )
    }

    if (showClearDialog) {
        var inputText by remember { mutableStateOf("") }
        val confirmText = stringResource(R.string.backup_clear_confirmation_text)
        LiquidAlertDialog(
            onDismissRequest = vm::dismissClearDialog,
            containerColor = MiuixTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.backup_clear_danger_title), color = MiuixTheme.colorScheme.error) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.backup_clear_danger_message))
                    RiseLabeledField(confirmText, inputText, { inputText = it }, singleLine = true)
                }
            },
            confirmAction = RiseDialogAction(
                text = stringResource(R.string.backup_clear_confirm_button),
                onClick = {
                    vm.clearAllData()
                    vm.dismissClearDialog()
                },
                tone = DialogActionTone.Destructive,
                enabled = canStart && inputText.trim() == confirmText
            ),
            dismissAction = RiseDialogAction(
                text = stringResource(R.string.action_cancel),
                onClick = vm::dismissClearDialog,
                tone = DialogActionTone.Normal
            )
        )
    }

    RestorePreviewSheet(preview, state == BackupState.WORKING, previewMessage,
        vm::changeRestoreMode, vm::confirmRestore, vm::discardRestore)
}
