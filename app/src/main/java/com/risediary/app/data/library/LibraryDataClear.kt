/* Copyright (C) 2026 sky-shunfengjun. SPDX-License-Identifier: GPL-3.0-only */
package com.risediary.app.data.library

import com.risediary.app.data.backup.BackupResult
import javax.inject.Inject

class LibraryDataClear @Inject constructor(
    private val storage: LibraryStorage,
    private val repository: LibraryRepository,
    private val usage: LibraryUsageRegistry,
    private val relocation: LibraryRelocation,
    private val transfers: LibraryTransferManager,
    private val backups: LibraryBackupOperations
) {
    internal suspend fun clear(diary: suspend (suspend () -> Unit) -> BackupResult): BackupResult =
        storage.whenIdle {
            check(!relocation.hasPendingMove() && !transfers.hasPendingImport() && !backups.hasPendingTask()) {
                "请先完成或放弃素材库中未完成的任务，再清除数据"
            }
            // Probe the active, owned library before any diary data is changed.
            try {
                (storage.activeDirectory() as? DocumentLibraryDirectory)?.checkAccess()
            } catch (_: java.io.IOException) {
                return@whenIdle BackupResult.Failure("素材目录不可写，日记和素材均未清除。请重新授权，或取消勾选「同时删除素材」。")
            } catch (_: SecurityException) {
                return@whenIdle BackupResult.Failure("素材目录未授权，日记和素材均未清除。请重新授权，或取消勾选「同时删除素材」。")
            }
            val result = usage.reserveRelocation().use { diary(repository::markLibraryCleared) }
            if (result is BackupResult.Failure) return@whenIdle result

            val remaining = try {
                repository.retryCleanupLocked(updateExternalCatalog = true)
            } catch (error: Exception) {
                return@whenIdle BackupResult.Failure("日记已清除，素材文件清理未完成。请到素材库重试清理。", error)
            }
            if (remaining == 0) BackupResult.Success("日记和素材均已清除")
            else BackupResult.Failure("日记已清除，仍有 $remaining 个素材的文件未清理。请到素材库重试清理。")
        }
}
