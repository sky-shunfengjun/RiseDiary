package com.risediary.app.data.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.AtomicFile
import androidx.room.withTransaction
import com.risediary.app.data.AppDatabase
import com.risediary.app.data.DataMaintenanceGate
import com.risediary.app.service.TimerStateHolder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal enum class LibraryLocationAction { MOVE, ATTACH, REAUTHORIZE }

@Serializable
private data class LibraryMove(
    val token: String,
    val libraryId: String,
    val source: LibraryLocation,
    val target: LibraryLocation,
    val copied: Set<String> = emptySet(),
    val sourceIds: Set<String> = emptySet()
)

internal data class LibraryRelocationStatus(
    val location: LibraryLocation = LibraryLocation(),
    val available: Boolean = true,
    val pending: Boolean = false,
    val cleanup: Boolean = false,
    val running: Boolean = false,
    val phase: String? = null,
    val bytes: Long = 0,
    val total: Long? = null,
    val error: String? = null
)

@Singleton
class LibraryRelocation @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storage: LibraryStorage,
    private val repository: LibraryRepository,
    private val database: AppDatabase,
    private val usage: LibraryUsageRegistry,
    private val gate: DataMaintenanceGate,
    private val timerGuard: LibraryTimerGuard,
    private val timer: TimerStateHolder
) {
    private val file = AtomicFile(File(context.filesDir, "library-relocation.json"))
    private val command = Mutex()
    private val dao get() = database.libraryDao()
    private val status = MutableStateFlow(LibraryRelocationStatus())
    internal val state = status.asStateFlow()

    private fun pending(): LibraryMove? = try {
        file.openRead().bufferedReader().use { Json.decodeFromString<LibraryMove>(it.readText()) }
    } catch (e: FileNotFoundException) {
        if (file.baseFile.exists()) throw e
        null
    }
    internal fun hasPendingMove(): Boolean = pending() != null
    private fun save(move: LibraryMove) {
        val out = file.startWrite()
        try { out.write(Json.encodeToString(move).encodeToByteArray()); file.finishWrite(out) }
        catch (error: Throwable) { file.failWrite(out); throw error }
    }

    private fun phase(text: String, count: Long = 0, total: Long? = null) {
        status.value = status.value.copy(phase = text, bytes = count, total = total)
    }
    private suspend fun update(error: String? = null) {
        val current = storage.location()
        val move = try { pending() } catch (e: Exception) {
            status.value = status.value.copy(location = current, pending = false, cleanup = false,
                running = false, phase = null, error = "无法读取迁移进度，请保留原有文件")
            return
        }
        val available = !current.external || runCatching {
            val tree = Uri.parse(requireNotNull(current.tree))
            context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && it.isWritePermission }
                && storage.activeDirectory().children().isNotEmpty()
        }.getOrDefault(false)
        status.value = LibraryRelocationStatus(current, available, move != null,
            move?.target?.samePlace(current) == true, error = error)
    }

    internal suspend fun refresh() = withContext(Dispatchers.IO) {
        if (command.tryLock()) try { update(status.value.error) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { status.value = status.value.copy(error = moveError(e)) }
        finally { command.unlock() }
    }

    private suspend fun checkTimer() {
        timerGuard.restore()
        check(!timer.state.value.isActive) { "请先结束当前计时" }
    }

    private fun moveError(error: Exception): String = when (error) {
        is SecurityException -> "文件夹访问权限已失效，请重新授权或选择位置"
        is android.system.ErrnoException -> "无法读写所选位置，请检查可用空间和文件夹权限"
        else -> error.message?.takeUnless { it.contains("content://") || it.contains("/data/") }?.take(140)
            ?: "无法完成操作，请检查可用空间和文件夹权限"
    }

    internal suspend fun choose(tree: Uri, flags: Int, action: LibraryLocationAction): Boolean =
        withContext(Dispatchers.IO) { command.withLock {
            val resolver = context.contentResolver
            val required = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            val alreadyGranted = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && it.isWritePermission }
            try {
                check(flags and required == required) { "请选择允许读写的本机文件夹" }
                resolver.takePersistableUriPermission(tree, required)
                if (action == LibraryLocationAction.MOVE) {
                    checkTimer()
                    check(pending() == null) { "请先继续或放弃上次迁移" }
                }
                val destination = DocumentLibraryDirectory.select(resolver, tree, action == LibraryLocationAction.MOVE)
                val location = LibraryLocation(tree.toString(), destination.rootId, destination.label())
                val start = storage.serializeMutation {
                    check(action == LibraryLocationAction.REAUTHORIZE || !hasLibraryBackupTask(context)) {
                        "请先完成或放弃上次素材备份、恢复或导出"
                    }
                    when (action) {
                        LibraryLocationAction.MOVE -> prepareMove(location)
                        LibraryLocationAction.ATTACH, LibraryLocationAction.REAUTHORIZE -> {
                            attach(location, destination, action)
                            false
                        }
                    }
                }
                update()
                start
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { update(moveError(e)); false }
            finally {
                if (!alreadyGranted) withContext(NonCancellable) { releaseUnused(tree.toString()) }
            }
        } }

    internal suspend fun prepareInternal(): Boolean = withContext(Dispatchers.IO) { command.withLock {
        try { storage.serializeMutation { prepareMove(LibraryLocation()) }.also { update() } }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { update(moveError(e)); false }
    } }

    private suspend fun prepareMove(target: LibraryLocation): Boolean {
        checkTimer()
        check(!hasLibraryBackupTask(context)) { "请先完成或放弃上次素材备份、恢复或导出" }
        check(pending() == null) { "请先继续或放弃上次迁移" }
        val current = repository.storageIdentity()
        check(!current.location().samePlace(target)) { "已在使用这个位置" }
        val targetDirectory = storage.directory(target)
        check(targetDirectory.children().isEmpty()) { "目标位置已有素材库或其他文件，请选择空位置" }
        (targetDirectory as? DocumentLibraryDirectory)?.checkAccess()
        usage.reserveRelocation().use { save(LibraryMove(UUID.randomUUID().toString(), current.libraryId, current.location(), target)) }
        return true
    }

    private suspend fun attach(target: LibraryLocation, directory: DocumentLibraryDirectory, action: LibraryLocationAction) {
        checkTimer()
        val current = dao.storageState()
        val move = pending()
        val targetCatalog = readLibraryCatalog(directory)
        val sameActive = current?.location()?.samePlace(target) == true
        val sameMoveTarget = move?.target?.samePlace(target) == true
        val sameMoveSource = move?.source?.samePlace(target) == true
        val knownMove = sameMoveTarget || sameMoveSource
        check(move == null || knownMove) { "请先继续或放弃上次迁移" }
        if (sameMoveSource && !sameActive && targetCatalog == null) {
            val cleanup = checkNotNull(move)
            check(directory.children().isEmpty() || directory.libraryMarker() == cleanup.libraryId) {
                "所选位置不属于待清理的原库"
            }
            directory.checkAccess()
            save(cleanup.copy(source = target))
            return
        }
        if (sameMoveTarget && !sameActive && targetCatalog == null) {
            val resumable = checkNotNull(move)
            check(directory.children().isEmpty() || ownsDestination(directory, resumable)) { "所选位置不属于上次迁移" }
            directory.checkAccess()
            save(resumable.copy(target = target))
            return
        }
        val catalog = requireNotNull(targetCatalog) { "这里没有可重新接入的素材库" }
        val sameId = current?.libraryId == catalog.libraryId
        check(!sameActive || sameId) { "该位置已经属于另一个素材库" }
        check(!knownMove || move.libraryId == catalog.libraryId) { "该位置与上次迁移的素材库不一致" }
        check(action != LibraryLocationAction.REAUTHORIZE || sameActive || knownMove) { "请选择原来的素材库文件夹" }
        val snapshot = repository.snapshot()
        check(sameActive || knownMove || (snapshot.assets.isEmpty() && snapshot.folders.isEmpty())) {
            "当前已有素材库。请选择原库，或先迁移到空位置"
        }
        directory.checkAccess()
        if (!knownMove || sameActive) directory.writeLibraryMarker(catalog.libraryId)
        usage.reserveRelocation().use {
            if (!sameActive && !knownMove) {
                val job = currentCoroutineContext()
                for (asset in catalog.assets) {
                    val path = libraryMediaPath(asset.id)
                    if (libraryFingerprint(directory, path) { job.ensureActive() } !=
                        LibraryCopy(asset.sizeBytes, asset.sha256)) throw IOException("旧素材库有视频未通过校验")
                    directory.checkMediaSeek(path, asset.sizeBytes)
                }
                gate.write {
                    database.withTransaction {
                        checkTimer()
                        val empty = repository.snapshot()
                        check(empty.assets.isEmpty() && empty.folders.isEmpty())
                        catalog.folders.forEach { dao.insertFolder(it) }
                        catalog.assets.forEach { dao.insert(it) }
                        dao.setStorageState(LibraryStorageState(libraryId = catalog.libraryId).at(target, catalog.revision))
                    }
                }
            } else {
                if (sameActive) gate.write {
                    val value = checkNotNull(current)
                    dao.setStorageState(value.at(target, maxOf(value.revision, catalog.revision)))
                }
                if (move != null) save(move.copy(source = if (sameMoveSource) target else move.source,
                    target = if (sameMoveTarget) target else move.target))
            }
        }
        if (sameActive) releaseUnused(current.tree)
        repository.invalidateStorage()
    }

    internal suspend fun run() = withContext(Dispatchers.IO) { command.withLock {
        var problem: String? = null
        try {
            val move = pending() ?: return@withLock
            checkTimer()
            status.value = status.value.copy(running = true, error = null)
            storage.serializeMutation {
                usage.reserveRelocation().use {
                    val current = repository.storageIdentity()
                    check(current.libraryId == move.libraryId) { "素材库已变化，无法继续迁移" }
                    if (!move.target.samePlace(current.location())) {
                        check(move.source.samePlace(current.location())) { "原存储位置已变化，无法继续迁移" }
                        copyAndSwitch(move, current)
                    }
                    cleanup(checkNotNull(pending()))
                }
            }
        } catch (_: CancellationException) { problem = "迁移已暂停，可以稍后继续" }
        catch (e: Exception) { problem = moveError(e) }
        finally { withContext(NonCancellable) { update(problem) } }
    } }

    private suspend fun copyAndSwitch(initial: LibraryMove, current: LibraryStorageState) {
        var move = initial
        val source = storage.activeDirectory()
        val target = storage.directory(move.target)
        if (!ownsDestination(target, move)) {
            check(target.children().isEmpty()) { "目标位置已被占用，请保留原库" }
            target.touch(moveMarker(move))
        }
        if (!target.has(".nomedia")) target.touch(".nomedia")
        val snapshot = repository.snapshot()
        val assets = snapshot.assets.filter { it.state == "ready" }
        val job = currentCoroutineContext()
        val sourceIds = snapshot.assets.map { it.id }.toSet()
        var total = 0L
        for (asset in assets) total = Math.addExact(total, asset.sizeBytes)
        val wanted = HashSet<String>()
        var completed = 0L
        suspend fun copy(path: String, fingerprint: LibraryCopy, media: Boolean) {
            job.ensureActive()
            wanted += path
            var lastProgress = 0L
            relocateLibraryFile(source, target, path, fingerprint, path in move.copied, beforeCopy = {
                // Journal the path before writing so abandonment also owns an interrupted copy.
                if (path !in move.copied) { move = move.copy(copied = move.copied + path); save(move) }
            }, check = { job.ensureActive() }) { count ->
                val now = android.os.SystemClock.elapsedRealtime()
                if (media && now - lastProgress >= 200) {
                    phase("正在复制并校验", completed + count, total)
                    lastProgress = now
                }
            }
            if (media && target is DocumentLibraryDirectory) target.checkMediaSeek(path, fingerprint.size)
            if (media) { completed += fingerprint.size; phase("正在复制并校验", completed, total) }
        }
        phase("正在复制并校验", 0, total)
        for (asset in assets) {
            copy(libraryMediaPath(asset.id), LibraryCopy(asset.sizeBytes, asset.sha256), true)
            val cover = libraryCoverPath(asset.id)
            if (source.has(cover)) copy(cover, libraryFingerprint(source, cover) { job.ensureActive() }, false)
        }
        removeFiles(target, move.copied - wanted)
        move = move.copy(copied = wanted, sourceIds = sourceIds)
        save(move)
        job.ensureActive()
        checkTimer()
        phase("正在切换存储位置")
        // The catalog is published only after every referenced media file has been read back.
        withContext(NonCancellable) {
            gate.write {
                val previous = readLibraryCatalog(target)
                val revision = nextLibraryRevision(current.revision, previous)
                val catalog = LibraryCatalog(libraryId = current.libraryId, revision = revision, assets = assets, folders = snapshot.folders)
                target.writeLibraryMarker(current.libraryId)
                writeLibraryCatalog(target, catalog)
                val fallbackReady = catalog.copy(revision = nextLibraryRevision(revision, catalog))
                writeLibraryCatalog(target, fallbackReady)
                checkTimer()
                dao.setStorageState(current.at(move.target, fallbackReady.revision))
            }
            repository.invalidateStorage()
        }
    }

    private suspend fun cleanup(move: LibraryMove) {
        phase("正在清理旧副本")
        val current = storage.location()
        check(current.samePlace(move.target) && !current.samePlace(move.source))
        val source = storage.directory(move.source)
        val target = storage.activeDirectory()
        check(readLibraryCatalog(target)?.libraryId == move.libraryId) { "新位置不可用，已保留旧副本" }
        if (move.source.external && source.children().isNotEmpty()) {
            check(source.libraryMarker() == move.libraryId) { "原位置身份已变化，未清理旧副本" }
        }
        val ids = move.sourceIds
        removeFiles(source, ids.flatMap { listOf(libraryMediaPath(it), libraryCoverPath(it)) }.toSet())
        for (name in libraryCatalogNames + "library.json")
            source.remove(name)
        for (name in listOf("objects", "staging")) if (source.children(name).isEmpty()) source.remove(name)
        if (source.children().all { it == "library-id" || it == ".nomedia" }) source.remove(".nomedia")
        source.remove("library-id")
        target.remove(moveMarker(move))
        file.delete()
        releaseUnused(move.source.tree)
    }

    internal suspend fun abandon() = withContext(Dispatchers.IO) { command.withLock {
        try {
            storage.serializeMutation {
                val move = pending() ?: return@serializeMutation
                check(!move.target.samePlace(storage.location())) { "存储已切换，请继续清理旧副本" }
                val target = storage.directory(move.target)
                if (ownsDestination(target, move)) {
                    removeFiles(target, move.copied)
                    for (name in libraryCatalogNames + listOf(".nomedia", "library-id")) target.remove(name)
                    if (target.children("objects").isEmpty()) target.remove("objects")
                    target.remove(moveMarker(move))
                } else check(target.children().isEmpty()) { "无法确认迁移副本，请重新选择原目标位置" }
                file.delete()
                releaseUnused(move.target.tree)
            }
            update()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { update(moveError(e)) }
    } }

    private fun moveMarker(move: LibraryMove) = ".migration-" + requireLibraryId(move.token)

    private fun ownsDestination(directory: LibraryDirectory, move: LibraryMove): Boolean =
        directory.has(moveMarker(move))

    private fun removeFiles(directory: LibraryDirectory, paths: Set<String>) {
        paths.forEach(directory::remove)
        paths.map { it.substringBeforeLast('/') }.distinct().forEach { path ->
            if (directory.children(path).isEmpty()) directory.remove(path)
        }
    }

    private suspend fun releaseUnused(value: String?) {
        if (value == null) return
        val move = runCatching { pending() }.getOrElse { return }
        if (value == storage.location().tree || value == move?.source?.tree || value == move?.target?.tree) return
        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(value),
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
    }
}
