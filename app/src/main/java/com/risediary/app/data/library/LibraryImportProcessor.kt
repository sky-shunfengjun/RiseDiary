package com.risediary.app.data.library

import java.io.File
import java.io.InputStream
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class LibraryVideoInfo(val durationMillis: Long?, val mime: String, val coverFrameMillis: Long? = null)

/** Runs on IO. The index only sees complete, verified, video-inspected objects. */
internal class LibraryImportProcessor(
    private val storage: LibraryFileStorage,
    private val index: LibraryAssetIndex,
    private val external: DocumentLibraryDirectory? = null,
    private val inspectExternal: ((DocumentLibraryDirectory, String) -> LibraryVideoInfo)? = null,
    private val inspect: (File) -> LibraryVideoInfo
) {
    // The source owns its stream and closes it around the supplied suspend consumer.
    suspend fun importSource(item: LibraryImportItem,
        source: suspend (suspend (InputStream, Long?) -> LibraryImportItem) -> LibraryImportItem,
        progress: (Long) -> Unit = {}): LibraryImportItem {
        index.asset(item.id)?.let {
            storage.discardStaging(item.id)
            return item.copy(status = "done", detail = it.name)
        }
        try {
            return source { input, size -> import(item, input, size, progress) }
        } finally { storage.discardStaging(item.id) }
    }
    suspend fun import(item: LibraryImportItem, input: InputStream, expectedSize: Long?,
        progress: (Long) -> Unit = {}): LibraryImportItem {
        // A process can die after the DB commit and before the task checkpoint.
        index.asset(item.id)?.let { return item.copy(status = "done", detail = it.name) }
        external?.let { return importExternal(it, item, input, expectedSize, progress) }
        var published = false
        try {
            storage.discardObject(item.id) // only this uncommitted task's owned UUID
            val context = currentCoroutineContext()
            val copied = storage.copy(item.id, input, expectedSize, { context.ensureActive() }, progress)
            index.byHash(copied.sha256)?.let {
                return item.copy(status = "duplicate", detail = index.location(it))
            }
            val info = inspect(File(storage.staging(item.id), "media.bin"))
            context.ensureActive()
            val name = uniqueLibraryName(item.name, index.names(item.folderId))
            storage.commit(item.id, copied) { context.ensureActive() }
            // No cancellable gap between publication on disk and its DB row.
            withContext(NonCancellable) {
                index.publish(LibraryAsset(item.id, item.folderId, "video", item.name, name, info.mime,
                    copied.size, info.durationMillis, copied.sha256, info.coverFrameMillis,
                    System.currentTimeMillis(), "ready"))
                published = true
            }
            return item.copy(status = "done", detail = name)
        } finally {
            storage.discardStaging(item.id)
            if (!published) storage.discardObject(item.id)
        }
    }

    private suspend fun importExternal(directory: DocumentLibraryDirectory, item: LibraryImportItem,
        input: InputStream, expectedSize: Long?, progress: (Long) -> Unit): LibraryImportItem {
        val job = currentCoroutineContext()
        val path = libraryMediaPath(item.id)
        var published = false
        try {
            var copy: LibraryCopy? = null
            directory.write(path) { output -> copy = input.libraryDigest({ job.ensureActive() }, output, progress) }
            val verified = checkNotNull(copy)
            if (verified.size <= 0 || (expectedSize != null && verified.size != expectedSize) ||
                libraryFingerprint(directory, path) { job.ensureActive() } != verified)
                throw java.io.IOException("视频复制不完整，请重试")
            index.byHash(verified.sha256)?.let { return item.copy(status = "duplicate", detail = index.location(it)) }
            val info = checkNotNull(inspectExternal)(directory, item.id)
            job.ensureActive()
            val name = uniqueLibraryName(item.name, index.names(item.folderId))
            withContext(NonCancellable) {
                index.publish(LibraryAsset(item.id, item.folderId, "video", item.name, name, info.mime,
                    verified.size, info.durationMillis, verified.sha256, info.coverFrameMillis,
                    System.currentTimeMillis(), "ready"))
                published = true
            }
            return item.copy(status = "done", detail = name)
        } finally {
            if (!published) runCatching { removeLibraryObject(directory, item.id) }
        }
    }
}