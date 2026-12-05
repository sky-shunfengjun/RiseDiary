package com.risediary.app.data.library

import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class LibraryCatalog(
    val version: Int = 1,
    val libraryId: String,
    val revision: Long = 0,
    val assets: List<LibraryAsset> = emptyList(),
    val folders: List<LibraryFolder> = emptyList()
) {
    fun validate() {
        require(version == 1 && revision >= 0) { "素材库清单版本不受支持" }
        requireLibraryId(libraryId)
        val folderIndex = folders.associateBy { requireLibraryId(it.id) }
        require(folderIndex.size == folders.size)
        val visited = HashSet<String>()
        for (folder in folders) {
            val chain = HashSet<String>()
            var current: String? = folder.id
            while (current != null && current !in visited) {
                require(chain.add(current)) { "素材库文件夹层级无效" }
                current = requireNotNull(folderIndex[current]).parentId
            }
            visited.addAll(chain)
        }
        require(assets.map { requireLibraryId(it.id) }.toSet().size == assets.size)
        require(assets.all { it.state == "ready" && it.mediaType == "video" && it.sizeBytes > 0 &&
            it.sha256.length == 64 && it.sha256.all { c -> c in '0'..'9' || c in 'a'..'f' } &&
            (it.folderId == null || it.folderId in folderIndex) }) { "素材库清单内容无效" }
    }
}

@Serializable
private data class CheckedCatalog(val payload: String, val sha256: String)
internal val libraryCatalogNames = listOf("library.0.json", "library.1.json")
private val catalogJson = Json { encodeDefaults = true }
private const val MAX_CATALOG_BYTES = 32 * 1024 * 1024

internal fun readLibraryCatalog(directory: LibraryDirectory, legacy: Boolean = false): LibraryCatalog? {
    val files = directory.children()
    val slots = libraryCatalogNames.filter { it in files }
    val valid = slots.mapNotNull { slot ->
        try {
            val record = directory.read(slot).use {
                Json.decodeFromString<CheckedCatalog>(it.readCatalogBytes().also { bytes ->
                    check(bytes.size <= MAX_CATALOG_BYTES)
                }.decodeToString())
            }
            if (record.payload.byteInputStream().libraryDigest().sha256 != record.sha256) null
            else Json.decodeFromString<LibraryCatalog>(record.payload)
        } catch (_: IllegalArgumentException) { null }
        catch (_: IllegalStateException) { null }
        catch (_: IOException) { null }
    }
    if (valid.isNotEmpty()) {
        require(valid.map { it.libraryId }.distinct().size == 1) { "素材库清单编号不一致" }
        return valid.maxBy { it.revision }.also { it.validate() }
    }
    if (slots.isNotEmpty()) throw IOException("无法读取有效的素材库清单")
    if (legacy && "library.json" in files) return directory.read("library.json").use {
        val bytes = it.readCatalogBytes()
        require(bytes.size <= MAX_CATALOG_BYTES)
        Json.decodeFromString<LibraryCatalog>(bytes.decodeToString()).also { catalog -> catalog.validate() }
    }
    return null
}

internal fun writeLibraryCatalog(directory: LibraryDirectory, catalog: LibraryCatalog) {
    catalog.validate()
    val payload = catalogJson.encodeToString(catalog)
    val record = CheckedCatalog(payload, payload.byteInputStream().libraryDigest().sha256)
    val bytes = catalogJson.encodeToString(record).encodeToByteArray()
    require(bytes.size <= MAX_CATALOG_BYTES) { "素材库清单过大" }
    directory.write(libraryCatalogNames[(catalog.revision % 2).toInt()]) { it.write(bytes) }
    check(readLibraryCatalog(directory) == catalog) { "素材库清单校验失败" }
}

private fun java.io.InputStream.readCatalogBytes(): ByteArray {
    val bytes = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        check(bytes.size() + count <= MAX_CATALOG_BYTES) { "素材库清单过大" }
        bytes.write(buffer, 0, count)
    }
    return bytes.toByteArray()
}
internal fun nextLibraryRevision(local: Long, previous: LibraryCatalog?): Long {
    val next = Math.addExact(maxOf(local, previous?.revision ?: 0), 1)
    return if (previous != null && next % 2 == previous.revision % 2) Math.addExact(next, 1) else next
}

internal fun LibraryDirectory.libraryMarker(): String? =
    if (has("library-id")) read("library-id").use { requireLibraryId(it.readBytesBounded(128).decodeToString().trim()) }
    else null

internal fun LibraryDirectory.writeLibraryMarker(id: String) {
    val existing = libraryMarker()
    check(existing == null || existing == id) { "存储位置已属于另一个素材库" }
    if (existing == null) write("library-id") { it.write(id.encodeToByteArray()) }
    check(libraryMarker() == id) { "素材库身份校验失败" }
}