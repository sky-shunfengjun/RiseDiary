package com.risediary.app.data.library

import androidx.room.withTransaction
import com.risediary.app.data.AppDatabase
import com.risediary.app.data.DataMaintenanceGate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface LibraryAssetIndex {
    suspend fun asset(id: String): LibraryAsset?
    suspend fun byHash(hash: String): LibraryAsset?
    suspend fun names(folderId: String?): Set<String>
    suspend fun location(asset: LibraryAsset): String = asset.name
    suspend fun publish(asset: LibraryAsset)
}

@Singleton
class LibraryRepository internal constructor(private val database: AppDatabase, private val storage: LibraryStorage,
    private val gate: DataMaintenanceGate, private val usage: LibraryUsageRegistry,
    private val restoreUsage: suspend () -> Unit = {}) : LibraryAssetIndex {
    @Inject constructor(database: AppDatabase, storage: LibraryStorage, gate: DataMaintenanceGate,
        usage: LibraryUsageRegistry, timerGuard: LibraryTimerGuard) : this(database, storage, gate, usage, timerGuard::restore)
    private val dao = database.libraryDao()
    private val catalogMutex = Mutex()
    private val cleanupMutex = Mutex()
    private val coverMutex = LibraryCoverFileAccess.mutex
    private val coverVersion = MutableStateFlow(0L)
    val coverRevision = coverVersion.asStateFlow()
    private val catalogProblem = MutableStateFlow<String?>(null)
    val catalogError = catalogProblem.asStateFlow()
    val snapshots = combine(dao.observeAllAssets(), dao.observeAllFolders()) { assets, folders -> LibrarySnapshot(assets, folders) }
    suspend fun snapshot(): LibrarySnapshot = database.withTransaction { LibrarySnapshot(dao.allAssets(), dao.allFolders()) }
    suspend fun createFolder(parent: String?, name: String) = change { it.createFolder(parent, name, UUID.randomUUID().toString(), System.currentTimeMillis()) }
    suspend fun rename(key: String, name: String) = change { it.rename(key, name) }
    suspend fun move(keys: Set<String>, target: String?) = change { it.move(keys, target) }
    private suspend fun change(transform: (LibraryTree) -> LibrarySnapshot) = storage.serializeMutation {
        requireWritableStorage()
        gate.write {
            database.withTransaction {
                val before = snapshot()
                val after = transform(LibraryTree(before))
                val oldAssets = before.assets.associateBy { it.id }; val oldFolders = before.folders.associateBy { it.id }
                dao.updateAssets(after.assets.filter { it != oldAssets[it.id] })
                after.folders.filter { it.id !in oldFolders }.forEach { dao.insertFolder(it) }
                dao.updateFolders(after.folders.filter { it.id in oldFolders && it != oldFolders[it.id] })
            }
        }
        refreshCatalogAfterChange()
    }
    suspend fun previewDelete(keys: Set<String>): LibraryDeletePreview = database.withTransaction {
        val selection = LibraryTree(snapshot()).selection(keys)
        val records = selection.assetIds.toList().chunked(400).sumOf { database.flightDao().countMaterialLinks(it) }
        LibraryDeletePreview(selection.folderIds.size, selection.assetIds.size, records, selection.folderIds, selection.assetIds)
    }
    suspend fun delete(keys: Set<String>, expected: LibraryDeletePreview? = null): Int = storage.serializeMutation {
        requireWritableStorage()
        restoreUsage()
        var reservation: AutoCloseable? = null
        try { gate.write {
            database.withTransaction {
                val before = snapshot()
                val selected = LibraryTree(before).selection(keys)
                if (expected != null) {
                    val records = selected.assetIds.toList().chunked(400).sumOf { database.flightDao().countMaterialLinks(it) }
                    require(expected == LibraryDeletePreview(selected.folderIds.size, selected.assetIds.size, records, selected.folderIds, selected.assetIds)) {
                        "内容已有变化，请关闭确认框后重新选择，核对新的删除范围"
                    }
                }
                reservation = usage.reserveDeletion(selected.assetIds)
                dao.updateAssets(before.assets.filter { it.id in selected.assetIds }.map { it.copy(state = "deleting", folderId = null) })
                selected.assetIds.toList().chunked(400).forEach { database.flightDao().unlinkMaterials(it) }
                selected.folderIds.toList().chunked(400).forEach { dao.deleteFolders(it) }
            }
        } } finally { reservation?.close() }
        val remaining = retryCleanupLocked()
        refreshCatalogAfterChange()
        remaining
    }
    suspend fun retryCleanup(): Int = storage.serializeMutation { retryCleanupLocked() }
    internal suspend fun retryCleanupLocked(updateExternalCatalog: Boolean = false): Int = withContext(Dispatchers.IO) {
        cleanupMutex.withLock {
            val pending = dao.pendingCleanup()
            if ((pending.isNotEmpty() || updateExternalCatalog) && storage.location().external) {
                try { writeCatalog(mirrorBoth = true) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (error: Exception) {
                    catalogProblem.value = "目录清单尚未更新，旧文件已保留，请重试清理"
                    if (pending.isEmpty()) throw error
                    return@withLock pending.size
                }
            }
            for (asset in pending) {
                try {
                    usage.reserveDeletion(setOf(asset.id)).use {
                        removeLibraryObject(storage.activeDirectory(), asset.id)
                        gate.write { dao.finishCleanup(asset.id) }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { /* The durable deleting row remains available for retry. */ }
            }
            dao.pendingCleanup().size
        }
    }

    /** Called once the diary clear has committed, under both maintenance and storage exclusion. */
    internal suspend fun markLibraryCleared() {
        database.withTransaction {
            val current = snapshot()
            dao.updateAssets(current.assets.filter { it.state == "ready" }.map { it.copy(state = "deleting", folderId = null) })
            current.folders.map { it.id }.chunked(400).forEach { dao.deleteFolders(it) }
        }
    }
    private suspend fun refreshCatalogAfterChange() {
        try { writeCatalog() }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { catalogProblem.value = "修改已保存，目录清单更新失败，请重试读取" }
    }
    fun observe(folderId: String?, limit: Int) = dao.observeAssets(folderId, limit)
    suspend fun position(asset: LibraryAsset) = dao.position(asset.folderId, asset.createdAt, asset.id)
    override suspend fun asset(id: String) = dao.asset(id)
    override suspend fun byHash(hash: String) = dao.byHash(hash)
    override suspend fun names(folderId: String?) = dao.names(folderId).toSet()
    override suspend fun location(asset: LibraryAsset) = "${LibraryTree(snapshot()).path(asset.folderId)} / ${asset.name}"
    override suspend fun publish(asset: LibraryAsset) { gate.write { database.withTransaction {
        val parent = asset.folderId?.takeIf { id -> dao.allFolders().any { it.id == id } }
        dao.insert(asset.copy(folderId = parent, name = uniqueLibraryName(asset.name, dao.names(parent).toSet())))
    } } }

    /** Caller holds the storage mutation lock; UUIDs and existing directory choices stay intact. */
    internal suspend fun restoreFolders(folders: List<LibraryFolder>) = gate.write {
        database.withTransaction {
            for (folder in folders) {
                val name = uniqueLibraryName(folder.name, dao.names(folder.parentId).toSet())
                dao.insertFolder(folder.copy(name = name))
            }
        }
    }
    suspend fun saveCover(id: String, positionMillis: Long?, jpeg: ByteArray): Unit = withContext(Dispatchers.IO) {
        storage.serializeMutation {
            require(positionMillis == null || positionMillis >= 0L)
            require(jpeg.isNotEmpty() && jpeg.size <= 4 * 1024 * 1024) { "封面大小无效" }
            val owner = Any()
            check(usage.hold(owner, id)) { "素材暂时不可用" }
            try {
                coverMutex.withLock {
                    gate.write {
                        check(dao.asset(id)?.state == "ready") { "素材已不可用" }
                        val directory = storage.activeDirectory()
                        val path = libraryCoverPath(id)
                        val previous = if (directory.has(path)) directory.read(path).use { input ->
                            val bytes = input.readBytesBounded(4 * 1024 * 1024)
                            check(bytes.isNotEmpty()) { "原封面无法读取" }
                            bytes
                        } else null
                        withContext(kotlinx.coroutines.NonCancellable) {
                            try {
                                directory.write(path) { it.write(jpeg) }
                                database.withTransaction {
                                    val asset = checkNotNull(dao.asset(id)?.takeIf { it.state == "ready" })
                                    dao.updateAssets(listOf(asset.copy(coverFrameMillis = positionMillis)))
                                }
                            } catch (e: Throwable) {
                                runCatching {
                                    if (previous == null) directory.remove(path)
                                    else directory.write(path) { it.write(previous) }
                                }
                                throw e
                            }
                        }
                    }
                }
                invalidateStorage()
                refreshCatalogAfterChange()
            } finally { usage.release(owner) }
        }
    }

    internal fun invalidateStorage() { coverVersion.value++ }

    internal suspend fun storageIdentity(): LibraryStorageState {
        return dao.storageState() ?: run {
            val internal = storage.directory(LibraryLocation())
            val legacyId = if (internal.has("library-id")) internal.read("library-id").use {
                requireLibraryId(it.readBytesBounded(128).decodeToString().trim())
            } else null
            val catalog = readLibraryCatalog(internal, legacy = true)
            val identity = LibraryStorageState(
                libraryId = legacyId ?: catalog?.libraryId ?: UUID.randomUUID().toString(),
                revision = catalog?.revision ?: 0L
            )
            gate.write { dao.setStorageState(identity) }
            identity
        }
    }

    private suspend fun requireWritableStorage() = withContext(Dispatchers.IO) {
        val location = storage.location()
        if (location.external) storage.activeDirectory().children()
    }

    suspend fun recoverCatalog() = storage.serializeMutation { writeCatalog() }

    /** Room is authoritative on this device. An unfinished mirror is retried separately. */
    suspend fun writeCatalog(): Unit = writeCatalog(mirrorBoth = false)

    private suspend fun writeCatalog(mirrorBoth: Boolean): Unit = withContext(Dispatchers.IO) { catalogMutex.withLock {
        val current = storageIdentity()
        val directory = storage.activeDirectory()
        if (!directory.has(".nomedia")) directory.touch(".nomedia")
        val previous = readLibraryCatalog(directory, legacy = !current.location().external)
        check(previous == null || previous.libraryId == current.libraryId) { "存储位置已属于另一个素材库" }
        val snapshot = snapshot()
        val candidate = LibraryCatalog(libraryId = current.libraryId, revision = previous?.revision ?: 0L,
            assets = snapshot.assets.filter { it.state == "ready" }, folders = snapshot.folders)
        if (mirrorBoth || candidate != previous || previous.revision == 0L) {
            val next = candidate.copy(revision = nextLibraryRevision(current.revision, previous))
            writeLibraryCatalog(directory, next)
            val committed = if (mirrorBoth) {
                // Both fallbacks must stop referencing media before those files can be removed.
                next.copy(revision = nextLibraryRevision(next.revision, next)).also { writeLibraryCatalog(directory, it) }
            } else next
            dao.setStorageState(current.copy(revision = committed.revision))
        }
        catalogProblem.value = null
    } }
}

data class LibraryDeletePreview(val folders: Int, val videos: Int, val records: Int,
    val folderIds: Set<String>, val assetIds: Set<String>)
