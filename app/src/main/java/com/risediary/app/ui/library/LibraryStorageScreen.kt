package com.risediary.app.ui.library

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.risediary.app.data.library.LibraryLocationAction
import com.risediary.app.data.library.LibraryBackupOperations
import com.risediary.app.data.library.LibraryBackupPreview
import com.risediary.app.data.library.backupError
import com.risediary.app.data.library.LibraryRelocation
import com.risediary.app.data.library.LibraryTransferManager
import com.risediary.app.service.LibraryTransferService
import com.risediary.app.ui.components.*
import com.risediary.app.ui.navigation3.LocalNavigator
import com.risediary.app.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text

@HiltViewModel
class LibraryStorageViewModel @Inject constructor(
    private val relocation: LibraryRelocation,
    private val transfers: LibraryTransferManager,
    private val backups: LibraryBackupOperations,
    @ApplicationContext private val context: Context
) : ViewModel() {
    internal val state = relocation.state
    internal val importing = transfers.state
    internal val backup = backups.status
    internal var preview by mutableStateOf<LibraryBackupPreview?>(null)
        private set
    internal var busy by mutableStateOf(false)
        private set
    internal var error by mutableStateOf<String?>(null)
        private set

    internal fun refresh() = run { transfers.refresh(); backups.refresh() }
    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (failure: Exception) { error = backupError(failure) }
            finally { busy = false; relocation.refresh() }
        }
    }
    internal fun choose(uri: Uri, flags: Int, action: LibraryLocationAction) = run {
        if (relocation.choose(uri, flags, action)) startMove()
    }
    internal fun useInternal() = run { if (relocation.prepareInternal()) startMove() }
    internal fun resume() = run { startMove() }
    internal fun pause() = run {
        context.startService(Intent(context, LibraryTransferService::class.java).setAction(LibraryTransferService.CANCEL))
    }
    internal fun abandon() = run { relocation.abandon() }
    internal fun inspectBackup(uri: Uri) = run { preview = backups.inspect(uri) }
    internal fun closePreview() { if (!busy) preview = null }
    internal fun restoreBackup() = run {
        val current = preview ?: return@run
        preview = null
        backups.enqueueRestore(current)
        startBackup()
    }
    internal fun exportBackup(uri: Uri) = run { backups.enqueueExport(uri); startBackup() }
    internal fun retryBackup() = run { startBackup() }
    internal fun discardBackup() = run { backups.discard() }
    internal fun dismissBackupResult() = backups.dismissResult()
    internal fun cancelBackup() {
        context.startService(Intent(context, LibraryTransferService::class.java).setAction(LibraryTransferService.CANCEL_BACKUP))
    }

    private fun startBackup() {
        ContextCompat.startForegroundService(context,
            Intent(context, LibraryTransferService::class.java).setAction(LibraryTransferService.BACKUP))
    }

    private fun startMove() {
        check(!transfers.state.value.running) { "正在导入素材" }
        ContextCompat.startForegroundService(context,
            Intent(context, LibraryTransferService::class.java).setAction(LibraryTransferService.RELOCATE))
    }
}

@Composable
internal fun LibraryStorageScreen(vm: LibraryStorageViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()
    val backup by vm.backup.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    var pickerAction by rememberSaveable { mutableStateOf<LibraryLocationAction?>(null) }
    var confirmAbandon by rememberSaveable { mutableStateOf(false) }
    var confirmInternal by rememberSaveable { mutableStateOf(false) }
    val archivePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let(vm::inspectBackup)
    }
    val archiveCreator = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let(vm::exportBackup)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val action = pickerAction
        pickerAction = null
        if (result.resultCode == Activity.RESULT_OK && action != null) {
            val data = result.data ?: return@rememberLauncherForActivityResult
            data.data?.let { vm.choose(it, data.flags, action) }
        }
    }
    fun pick(action: LibraryLocationAction) {
        if (pickerAction != null) return
        pickerAction = action
        picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION))
    }
    LifecycleResumeEffect(vm) { vm.refresh(); onPauseOrDispose {} }
    val idle = !state.running && !vm.busy && !importing.running && !backup.running && pickerAction == null
    LibraryStoragePage(
        state = state,
        busy = vm.busy,
        controlsEnabled = idle,
        requestError = vm.error,
        onBack = { navigator.pop() },
        backupContent = {
            LibraryBackupGroup(
                status = backup, enabled = idle && !state.pending && state.available,
                onExport = { archiveCreator.launch(Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .setType("application/vnd.risediary.library+zip").addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                    .putExtra(Intent.EXTRA_TITLE, "RiseDiary-materials-${java.time.LocalDate.now()}.rdlib")) },
                onRestore = { archivePicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY, true)) },
                onCancel = vm::cancelBackup, onRetry = vm::retryBackup,
                onDiscard = vm::discardBackup, onDismiss = vm::dismissBackupResult
            )
        }
    ) { action ->
        when (action) {
            LibraryStorageAction.Move -> pick(LibraryLocationAction.MOVE)
            LibraryStorageAction.Attach -> pick(LibraryLocationAction.ATTACH)
            LibraryStorageAction.Reauthorize -> pick(LibraryLocationAction.REAUTHORIZE)
            LibraryStorageAction.MoveInternal -> confirmInternal = true
            LibraryStorageAction.Pause -> vm.pause()
            LibraryStorageAction.Resume -> vm.resume()
            LibraryStorageAction.Abandon -> confirmAbandon = true
            LibraryStorageAction.Retry -> vm.refresh()
        }
    }
    vm.preview?.let { LibraryBackupPreviewDialog(it, vm.busy, vm::closePreview, vm::restoreBackup) }
    if (confirmAbandon) LiquidAlertDialog(onDismissRequest = { confirmAbandon = false },
        title = { Text("放弃本次迁移？") }, text = { Text("已在目标位置复制的本次迁移文件会清理，原库可继续使用。") },
        confirmAction = RiseDialogAction("放弃迁移", { confirmAbandon = false; vm.abandon() }, DialogActionTone.Destructive),
        dismissAction = RiseDialogAction("取消", { confirmAbandon = false }, DialogActionTone.Normal))
    if (confirmInternal) LiquidAlertDialog(onDismissRequest = { confirmInternal = false },
        title = { Text("将素材迁回应用内部？") }, text = { Text("切换完成后会清理外部旧副本。卸载应用会移除内部素材。") },
        confirmAction = RiseDialogAction("开始迁移", { confirmInternal = false; vm.useInternal() }, DialogActionTone.Normal),
        dismissAction = RiseDialogAction("取消", { confirmInternal = false }, DialogActionTone.Normal))
}
