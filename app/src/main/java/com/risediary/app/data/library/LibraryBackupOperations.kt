/* Copyright (C) 2026 sky-shunfengjun. SPDX-License-Identifier: GPL-3.0-only */
package com.risediary.app.data.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.zip.ZipException
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal data class LibraryBackupPreview(
    val uri: Uri,
    val libraryId: String,
    val location: LibraryLocation,
    val identity: String,
    val plan: LibraryRestorePlan,
    val manifest: LibraryBackupManifest
)

internal data class LibraryBackupStatus(
    val pending: Boolean = false,
    val running: Boolean = false,
    val message: String? = null,
    val failed: Boolean = false,
    val bytes: Long = 0,
    val total: Long? = null
)

@Serializable
private enum class BackupTaskKind { BACKUP, RESTORE, VIDEO }

@Serializable
private data class BackupTask(
    val kind: BackupTaskKind,
    val uri: String,
    val libraryId: String,
    val location: LibraryLocation,
    val backupIdentity: String? = null,
    val previewPlan: String? = null,
    val assetId: String? = null,
    val ownedGrant: Int = 0,
    val processedAssets: Int = 0,
    val restoredAssets: Int = 0,
    val unfinishedId: String? = null
)

private fun backupTaskJournal(context: Context) = AtomicFile(File(context.filesDir, "library-backup-operation.json"))

internal fun hasLibraryBackupTask(context: Context): Boolean {
    val file = backupTaskJournal(context).baseFile
    return file.exists() || File(file.path + ".bak").exists()
}

@Singleton
class LibraryBackupOperations @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storage: LibraryStorage,
    private val repository: LibraryRepository,
    private val relocation: LibraryRelocation
) {
    private val resolver get() = context.contentResolver
    private val journal = backupTaskJournal(context)
    private val snapshot = MutableStateFlow(LibraryBackupStatus())
    internal val status = snapshot.asStateFlow()

    private fun task(): BackupTask? = try {
        journal.openRead().use { Json.decodeFromString(it.readBytesBounded(16 * 1024).decodeToString()) }
    } catch (error: FileNotFoundException) {
        if (journal.baseFile.exists()) throw error
        null
    }

    private fun save(task: BackupTask) {
        val stream = journal.startWrite()
        try {
            stream.write(Json.encodeToString(task).encodeToByteArray())
            journal.finishWrite(stream)
        } catch (failure: Throwable) {
            journal.failWrite(stream)
            throw failure
        }
    }

    internal fun hasPendingTask(): Boolean = hasLibraryBackupTask(context)
    internal fun reportUnexpectedFailure() {
        snapshot.value = LibraryBackupStatus(pending = true, failed = true, message = "素材任务未完成，请重试或放弃")
    }
    internal fun dismissResult() {
        if (!snapshot.value.pending && !snapshot.value.running) snapshot.value = LibraryBackupStatus()
    }

    internal suspend fun refresh() = withContext(Dispatchers.IO) {
        if (!snapshot.value.running && snapshot.value.message == null && hasPendingTask())
            snapshot.value = LibraryBackupStatus(pending = true, message = "上次素材传输未完成，可重试或放弃")
    }

    internal suspend fun inspect(uri: Uri): LibraryBackupPreview = withContext(Dispatchers.IO) {
        storage.whenIdle {
            requireIdle()
            val storageState = repository.storageIdentity()
            openArchive(uri) { zip ->
                val manifest = readLibraryBackup(zip, cancellationCheck())
                LibraryBackupPreview(uri, storageState.libraryId, storageState.location(), manifest.backupIdentity(),
                    planLibraryRestore(manifest, repository.snapshot()), manifest)
            }
        }
    }

    internal suspend fun enqueueRestore(preview: LibraryBackupPreview) = withContext(Dispatchers.IO) {
        storage.whenIdle {
            requireIdle()
            val state = repository.storageIdentity()
            require(state.libraryId == preview.libraryId && state.location().samePlace(preview.location)) {
                "素材库位置已变化，请重新预览"
            }
            // The plan can change while the confirmation dialog is open.
            require(planLibraryRestore(preview.manifest, repository.snapshot()) == preview.plan) {
                "素材库已变化，请重新预览"
            }
            enqueue(BackupTask(BackupTaskKind.RESTORE, preview.uri.toString(), state.libraryId,
                state.location(), backupIdentity = preview.identity, previewPlan = preview.plan.planIdentity()))
        }
    }

    internal suspend fun enqueueExport(uri: Uri, assetId: String? = null) = withContext(Dispatchers.IO) {
        try {
            storage.whenIdle {
                requireIdle()
                val state = repository.storageIdentity()
                enqueue(BackupTask(if (assetId == null) BackupTaskKind.BACKUP else BackupTaskKind.VIDEO,
                    uri.toString(), state.libraryId, state.location(), assetId = assetId))
            }
        } catch (failure: Exception) {
            removeOutput(uri)
            throw failure
        }
    }

    private fun requireIdle() {
        check(!hasPendingTask()) { "请先结束或放弃上次素材备份、恢复或导出" }
        check(!relocation.hasPendingMove()) { "请先完成或放弃素材库迁移" }
    }

    private fun enqueue(task: BackupTask) {
        val uri = task.uri.toUri()
        val flag = if (task.kind == BackupTaskKind.RESTORE) Intent.FLAG_GRANT_READ_URI_PERMISSION
            else Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val alreadyGranted = resolver.persistedUriPermissions.any {
            it.uri == uri && if (task.kind == BackupTaskKind.RESTORE) it.isReadPermission else it.isWritePermission
        }
        val added = if (alreadyGranted) 0 else try {
            resolver.takePersistableUriPermission(uri, flag)
            flag
        } catch (_: SecurityException) { 0 } // Some providers only grant access for the current session.
        try {
            save(task.copy(ownedGrant = added))
            snapshot.value = LibraryBackupStatus(pending = true, message = "准备传输")
        } catch (error: Exception) {
            release(task.copy(ownedGrant = added))
            throw error
        }
    }

    internal suspend fun run() = withContext(Dispatchers.IO) {
        storage.serializeMutation {
            val task = task() ?: return@serializeMutation
            snapshot.value = LibraryBackupStatus(pending = true, running = true, message = when (task.kind) {
                BackupTaskKind.BACKUP -> "正在备份素材库"
                BackupTaskKind.RESTORE -> "正在恢复素材"
                BackupTaskKind.VIDEO -> "正在导出原视频"
            })
            try {
                check(!relocation.hasPendingMove()) { "请先完成或放弃素材库迁移" }
                val directory = directoryFor(task)
                val result = if (task.kind == BackupTaskKind.RESTORE) restore(task, directory)
                    else export(task, directory)
                withContext(NonCancellable) {
                    finish(task)
                    snapshot.value = LibraryBackupStatus(message = result)
                }
            } catch (_: CancellationException) {
                withContext(NonCancellable) {
                    if (task.kind == BackupTaskKind.RESTORE) {
                        snapshot.value = LibraryBackupStatus(pending = true, message = "已暂停恢复，已完成的素材会保留")
                    } else if (removeOutput(task.uri.toUri())) {
                        finish(task)
                        snapshot.value = LibraryBackupStatus(message = "已取消导出")
                    } else {
                        snapshot.value = LibraryBackupStatus(pending = true, failed = true,
                            message = "已取消导出，未能移除未完成文件")
                    }
                }
            } catch (error: Exception) {
                val removed = task.kind != BackupTaskKind.RESTORE && removeOutput(task.uri.toUri())
                if (removed) finish(task)
                snapshot.value = LibraryBackupStatus(pending = !removed, failed = true,
                    message = backupError(error) + if (task.kind != BackupTaskKind.RESTORE && !removed) "；目标文件可能未写完整" else "")
            }
        }
    }

    internal suspend fun discard() = withContext(Dispatchers.IO) {
        storage.serializeMutation {
            val task = task() ?: return@serializeMutation
            val removed = if (task.kind == BackupTaskKind.RESTORE) {
                if (task.unfinishedId != null) tidyUnfinished(task, directoryFor(task))
                true
            } else removeOutput(task.uri.toUri())
            finish(task)
            snapshot.value = LibraryBackupStatus(failed = !removed, message = if (removed) "已放弃本次传输"
                else "已放弃导出，未能移除目标文件，请检查保存位置")
        }
    }

    private suspend fun directoryFor(task: BackupTask): LibraryDirectory {
        val current = repository.storageIdentity()
        check(current.libraryId == task.libraryId && current.location().samePlace(task.location)) {
            "素材库位置已变化，请返回原存储位置"
        }
        return storage.activeDirectory()
    }

    private suspend fun restore(task: BackupTask, directory: LibraryDirectory): String {
        val check = cancellationCheck()
        val resumed = tidyUnfinished(task, directory)
        (directory as? DocumentLibraryDirectory)?.checkAccess()
        return openArchive(task.uri.toUri()) { zip ->
            val manifest = readLibraryBackup(zip, check)
            require(manifest.backupIdentity() == task.backupIdentity) { "备份文件已变化，请重新选择和预览" }
            val remaining = manifest.assets.drop(resumed.processedAssets)
            val plan = planLibraryRestore(manifest.copy(assets = remaining), repository.snapshot())
            if (resumed.previewPlan != null)
                require(plan.planIdentity() == resumed.previewPlan) { "素材库已变化，请放弃任务后重新预览" }
            val started = resumed.copy(previewPlan = null)
            save(started)
            val wanted = plan.assets.mapTo(HashSet()) { it.id }
            var restored = resumed.restoredAssets
            try {
                repository.restoreFolders(plan.folders)
                var completed = 0L
                for ((offset, asset) in remaining.withIndex()) {
                    check()
                    if (asset.id !in wanted) continue
                    val path = "objects/${asset.id}"
                    require(!directory.has(path)) { "素材位置已有未识别文件，未覆盖原有内容" }
                    val active = started.copy(processedAssets = resumed.processedAssets + offset,
                        restoredAssets = restored, unfinishedId = asset.id)
                    save(active)
                    try {
                        val cover = manifest.covers[asset.id]
                        restoreLibraryBackupObject(zip, directory, asset, cover, check) { progress(completed + it, plan.bytes) }
                        check()
                        withContext(NonCancellable) { repository.publish(asset) }
                        restored++
                        completed += asset.sizeBytes + (cover?.size ?: 0)
                    } finally {
                        withContext(NonCancellable) { tidyUnfinished(active, directory) }
                    }
                }
                repository.writeCatalog()
            } catch (failure: Exception) {
                withContext(NonCancellable) { runCatching { repository.writeCatalog() } }
                throw failure
            } finally {
                repository.invalidateStorage()
            }
            val skipped = resumed.processedAssets - resumed.restoredAssets + plan.skipped
            "已恢复 $restored 个素材，跳过 $skipped 个已有素材"
        }
    }

    private suspend fun tidyUnfinished(task: BackupTask, directory: LibraryDirectory): BackupTask {
        val id = task.unfinishedId ?: return task
        val committed = repository.asset(id) != null
        if (!committed) removeLibraryObject(directory, id)
        val count = if (committed) 1 else 0
        return task.copy(unfinishedId = null, processedAssets = task.processedAssets + count,
            restoredAssets = task.restoredAssets + count)
            .also(::save)
    }

    private suspend fun export(task: BackupTask, directory: LibraryDirectory): String {
        val check = cancellationCheck()
        val video = task.assetId?.let { id ->
            requireNotNull(repository.asset(id)?.takeIf { it.state == "ready" }) { "原素材已不可用" }
        }
        val output = resolver.openOutputStream(task.uri.toUri(), "wt") ?: throw IOException("无法打开保存位置")
        output.use {
            if (video == null) {
                writeLibraryBackup(directory, repository.snapshot(), it, check, ::progress)
            } else {
                val result = directory.read(libraryMediaPath(video.id)).use { input ->
                    input.libraryDigest(check, output) { bytes -> progress(bytes, video.sizeBytes) }
                }
                require(result == LibraryCopy(video.sizeBytes, video.sha256)) { "原素材大小或摘要不符" }
            }
        }
        return if (video == null) "素材库备份已保存" else "原视频已导出"
    }

    private var lastProgress = 0L
    private fun progress(bytes: Long, total: Long) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastProgress >= 200 || bytes == total) {
            snapshot.value = snapshot.value.copy(bytes = bytes, total = total)
            lastProgress = now
        }
    }

    private fun removeOutput(uri: Uri): Boolean = runCatching {
        DocumentsContract.deleteDocument(resolver, uri)
    }.getOrDefault(false)

    private fun finish(task: BackupTask) {
        journal.delete()
        release(task)
    }

    private fun release(task: BackupTask) {
        if (task.ownedGrant == 0) return
        try {
            resolver.releasePersistableUriPermission(task.uri.toUri(), task.ownedGrant)
        } catch (_: SecurityException) {
            // The provider has already revoked the grant.
        }
    }

    private suspend fun <T> openArchive(uri: Uri, use: suspend (ZipFile) -> T): T {
        val check = cancellationCheck()
        resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            val path = File("/proc/self/fd/${descriptor.fd}")
            val seekable = runCatching {
                Os.lseek(descriptor.fileDescriptor, 0, OsConstants.SEEK_CUR)
                path.inputStream().close()
            }.isSuccess
            if (seekable) return ZipFile(path).use { use(it) }
        }
        // Providers can return pipes. Only these inputs need a temporary, seekable copy.
        val temp = File(context.cacheDir, "library-backup-input.rdlib")
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("无法读取素材备份")
            input.use { from ->
                temp.outputStream().use { target ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        check()
                        val count = from.read(buffer)
                        if (count < 0) break
                        target.write(buffer, 0, count)
                    }
                }
            }
            return ZipFile(temp).use { use(it) }
        } finally { temp.delete() }
    }
}

private suspend fun cancellationCheck(): () -> Unit {
    val context = currentCoroutineContext()
    return { context.ensureActive() }
}

internal fun backupError(error: Exception): String = when (error) {
    is SecurityException -> "文件或素材库授权已失效，请重新选择"
    is ZipException, is kotlinx.serialization.SerializationException -> "素材备份无法读取或已损坏"
    else -> error.message?.takeUnless { it.contains("content://") || it.contains('/') || it.contains('\\') }
        ?.take(140) ?: "素材传输未完成，请检查文件、权限和可用空间"
}
