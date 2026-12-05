/* Copyright (C) 2026 sky-shunfengjun. SPDX-License-Identifier: GPL-3.0-only */
package com.risediary.app.data.library

import java.io.IOException
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.Required
import kotlinx.serialization.json.Json

private const val MANIFEST = "manifest.json"
private const val MAX_MANIFEST_BYTES = 16 * 1024 * 1024
private const val MAX_COVER_BYTES = 4L * 1024 * 1024
private const val MAX_OBJECTS = 50_000
private val archiveJson = Json { encodeDefaults = true }

@Serializable
internal data class LibraryBackupFile(val size: Long, val sha256: String)

@Serializable
internal data class LibraryBackupManifest(
    @Required val version: Int = 1,
    val folders: List<LibraryFolder> = emptyList(),
    val assets: List<LibraryAsset> = emptyList(),
    val covers: Map<String, LibraryBackupFile> = emptyMap()
) {
    fun validate() {
        require(version == 1) { "不支持此素材备份版本" }
        require(folders.size <= MAX_OBJECTS && assets.size <= MAX_OBJECTS - folders.size) { "备份条目过多" }
        val folderIds = folders.map { it.id }.toSet()
        require(assets.none { it.id in folderIds } && folders.all { validName(it.name) } &&
            assets.all { validName(it.name) && validName(it.originalName) && it.mimeType.startsWith("video/") &&
                it.mimeType.length <= 1000 && (it.durationMillis ?: 0) >= 0 && (it.coverFrameMillis ?: 0) >= 0 }) {
            "备份目录或视频信息无效"
        }
        // Reuse validation of IDs, parent links, cycles and video metadata from the storage catalog.
        LibraryCatalog(libraryId = "00000000-0000-0000-0000-000000000000", assets = assets, folders = folders).validate()
        val ids = assets.mapTo(HashSet()) { it.id }
        require(covers.all { (id, file) -> id in ids && file.size in 1..MAX_COVER_BYTES &&
            file.sha256.length == 64 && file.sha256.all { it in '0'..'9' || it in 'a'..'f' } }) { "备份封面信息无效" }
    }

    // A provider's original name is metadata, never an archive or on-disk path.
    private fun validName(name: String) = name.isNotBlank() && name.length <= 1024
}

@Serializable
internal data class LibraryRestorePlan(
    val folders: List<LibraryFolder>,
    val assets: List<LibraryAsset>,
    val skipped: Int,
    val bytes: Long
)

internal fun planLibraryRestore(manifest: LibraryBackupManifest, local: LibrarySnapshot): LibraryRestorePlan {
    val localFolders = local.folders.associateBy { it.id }
    val localAssets = local.assets.associateBy { it.id }
    require(manifest.folders.none { it.id in localAssets } && manifest.assets.none { it.id in localFolders }) {
        "备份内有与本机类型不同的同编号条目"
    }
    val assets = manifest.assets.filter { incoming ->
        val current = localAssets[incoming.id] ?: return@filter true
        require(current.state == "ready" && current.sha256 == incoming.sha256 && current.sizeBytes == incoming.sizeBytes) {
            "备份内有与本机内容不同或待清理的同编号素材"
        }
        false
    }
    val children = manifest.folders.groupBy { it.parentId }
    val queue = ArrayDeque(children[null].orEmpty())
    val folders = buildList {
        while (queue.isNotEmpty()) {
            val folder = queue.removeFirst()
            if (folder.id !in localFolders) add(folder)
            queue.addAll(children[folder.id].orEmpty())
        }
    }
    var bytes = 0L
    for (asset in assets) {
        bytes = Math.addExact(bytes, asset.sizeBytes)
        bytes = Math.addExact(bytes, manifest.covers[asset.id]?.size ?: 0)
    }
    return LibraryRestorePlan(folders, assets, manifest.assets.size - assets.size, bytes)
}

internal fun readLibraryBackup(zip: ZipFile, check: () -> Unit = {}): LibraryBackupManifest {
    require(zip.size() in 1..(MAX_OBJECTS * 2 + 1)) { "备份条目数量无效" }
    val entry = requireNotNull(zip.getEntry(MANIFEST)) { "没有找到素材备份清单" }
    require(entry.size in 1..MAX_MANIFEST_BYTES.toLong() && !entry.isDirectory) { "素材备份清单大小无效" }
    val crc = CRC32()
    val bytes = CheckedInputStream(zip.getInputStream(entry), crc).use { it.readBytesBounded(MAX_MANIFEST_BYTES) }
    require(bytes.size.toLong() == entry.size && crc.value == entry.crc) { "素材备份清单已损坏" }
    val manifest = archiveJson.decodeFromString<LibraryBackupManifest>(bytes.decodeToString(throwOnInvalidSequence = true))
    manifest.validate()
    val expected = HashMap<String, Long>()
    expected[MANIFEST] = entry.size
    manifest.assets.forEach { expected[libraryMediaPath(it.id)] = it.sizeBytes }
    manifest.covers.forEach { (id, cover) -> expected[libraryCoverPath(id)] = cover.size }
    for (item in zip.entries()) {
        check()
        require(!item.isDirectory && expected.remove(item.name) == item.size &&
            item.method in listOf(ZipEntry.STORED, ZipEntry.DEFLATED)) { "素材备份包含重复、未知或大小无效的条目" }
    }
    require(expected.isEmpty()) { "素材备份缺少文件" }
    return manifest
}

internal fun writeLibraryBackup(
    source: LibraryDirectory,
    snapshot: LibrarySnapshot,
    output: OutputStream,
    check: () -> Unit = {},
    progress: (Long, Long) -> Unit = { _, _ -> }
) {
    val assets = snapshot.assets.filter { it.state == "ready" }
    val covers = buildMap {
        for (asset in assets) {
            check()
            val path = libraryCoverPath(asset.id)
            if (source.has(path)) {
                val bytes = source.read(path).use { it.readBytesBounded(MAX_COVER_BYTES.toInt()) }
                val digest = bytes.inputStream().libraryDigest()
                put(asset.id, LibraryBackupFile(digest.size, digest.sha256))
            }
        }
    }
    val manifest = LibraryBackupManifest(folders = snapshot.folders, assets = assets, covers = covers)
    manifest.validate()
    val bytes = archiveJson.encodeToString(manifest).encodeToByteArray()
    require(bytes.size <= MAX_MANIFEST_BYTES) { "素材备份清单过大" }
    val total = planLibraryRestore(manifest, LibrarySnapshot()).bytes
    var completed = 0L
    ZipOutputStream(output.buffered()).use { zip ->
        zip.putNextEntry(ZipEntry(MANIFEST))
        zip.write(bytes)
        zip.closeEntry()
        for (asset in assets) {
            val media = LibraryBackupFile(asset.sizeBytes, asset.sha256)
            writeStoredFile(zip, source, libraryMediaPath(asset.id), media, check) { progress(completed + it, total) }
            completed += media.size
            val cover = covers[asset.id] ?: continue
            writeStoredFile(zip, source, libraryCoverPath(asset.id), cover, check) { progress(completed + it, total) }
            completed += cover.size
        }
        check()
    }
}

private fun writeStoredFile(zip: ZipOutputStream, source: LibraryDirectory, path: String,
    expected: LibraryBackupFile, check: () -> Unit, progress: (Long) -> Unit
) {
    val crc = CRC32()
    source.read(path).use { input ->
        verifyBackupFile(CheckedInputStream(input, crc).libraryDigest(check), expected)
    }
    zip.putNextEntry(ZipEntry(path).apply {
        method = ZipEntry.STORED
        size = expected.size
        setCrc(crc.value)
    })
    source.read(path).use { verifyBackupFile(it.libraryDigest(check, zip, progress), expected) }
    zip.closeEntry()
}

internal fun copyLibraryBackupEntry(zip: ZipFile, path: String, expected: LibraryBackupFile,
    output: OutputStream, check: () -> Unit, progress: (Long) -> Unit = {}
) {
    val entry = requireNotNull(zip.getEntry(path))
    val crc = CRC32()
    val copy = CheckedInputStream(zip.getInputStream(entry), crc).use { input ->
        input.libraryDigest(check, output) { count ->
            if (count > expected.size) throw IOException("素材文件超过清单标记的大小")
            progress(count)
        }
    }
    verifyBackupFile(copy, expected)
    if (crc.value != entry.crc) throw IOException("素材文件校验失败")
}

internal fun restoreLibraryBackupObject(
    zip: ZipFile,
    target: LibraryDirectory,
    asset: LibraryAsset,
    cover: LibraryBackupFile?,
    check: () -> Unit,
    progress: (Long) -> Unit = {}
) {
    fun restore(path: String, expected: LibraryBackupFile, offset: Long) {
        target.write(path) { output ->
            copyLibraryBackupEntry(zip, path, expected, output, check) { progress(offset + it) }
        }
        verifyBackupFile(libraryFingerprint(target, path, check), expected)
    }
    val media = libraryMediaPath(asset.id)
    restore(media, LibraryBackupFile(asset.sizeBytes, asset.sha256), 0)
    (target as? DocumentLibraryDirectory)?.checkMediaSeek(media, asset.sizeBytes)
    if (cover != null) restore(libraryCoverPath(asset.id), cover, asset.sizeBytes)
}

internal fun LibraryBackupManifest.backupIdentity(): String =
    archiveJson.encodeToString(this).byteInputStream().libraryDigest().sha256

internal fun LibraryRestorePlan.planIdentity(): String =
    archiveJson.encodeToString(this).byteInputStream().libraryDigest().sha256

private fun verifyBackupFile(copy: LibraryCopy, expected: LibraryBackupFile) {
    if (copy.size != expected.size || copy.sha256 != expected.sha256) throw IOException("素材文件大小或摘要不符")
}
