package com.risediary.app.data.library

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract as Documents
import android.system.Os
import android.system.OsConstants
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

internal data class LibraryDocument(val id: String, val name: String, val directory: Boolean)

/** Uses only descendants of an explicitly granted tree. Never deletes nonempty directories. */
internal class DocumentLibraryDirectory(private val resolver: ContentResolver, val tree: Uri,
    val rootId: String) : LibraryDirectory {
    private fun uri(id: String) = Documents.buildDocumentUriUsingTree(tree, id)
    private fun entries(id: String): Map<String, LibraryDocument> {
        val columns = arrayOf(Documents.Document.COLUMN_DOCUMENT_ID, Documents.Document.COLUMN_DISPLAY_NAME,
            Documents.Document.COLUMN_MIME_TYPE)
        val children = Documents.buildChildDocumentsUriUsingTree(tree, id)
        return resolver.query(children, columns, null, null, null)?.use { cursor ->
            buildMap {
                while (cursor.moveToNext()) {
                    val entry = LibraryDocument(cursor.getString(0), cursor.getString(1),
                        cursor.getString(2) == Documents.Document.MIME_TYPE_DIR)
                    if (entry.name in this && isManagedName(entry.name))
                        throw IOException("所选位置存在重名的素材库文件")
                    put(entry.name, entry)
                }
            }
        } ?: throw IOException("无法读取存储位置")
    }
    private fun isManagedName(name: String) = name in managedNames || name.startsWith(".migration-") ||
        runCatching { requireLibraryId(name) }.isSuccess

    private fun create(parent: String, name: String, directory: Boolean): LibraryDocument {
        val mime = if (directory) Documents.Document.MIME_TYPE_DIR else "application/octet-stream"
        val uri = Documents.createDocument(resolver, uri(parent), mime, name) ?: throw IOException("无法写入所选位置")
        val id = Documents.getDocumentId(uri)
        return entries(parent)[name]?.takeIf { it.id == id && it.directory == directory }
            ?: throw IOException("所选位置无法按原名保存素材库文件")
    }
    private fun directory(path: String, create: Boolean = false): String? {
        var current = rootId
        for (part in components(path)) {
            val entry = entries(current)[part] ?: if (create) create(current, part, true) else return null
            if (!entry.directory) throw IOException("素材库目录被其他文件占用")
            current = entry.id
        }
        return current
    }
    private fun components(path: String) = if (path.isEmpty()) emptyList() else path.split('/').also { parts ->
        require(parts.all { it.isNotEmpty() && it != "." && it != ".." && '\\' !in it })
    }
    private fun lookup(path: String): LibraryDocument? {
        val name = components(path).last()
        return directory(path.substringBeforeLast('/', ""))?.let { entries(it)[name] }
    }
    override fun children(path: String) = directory(path)?.let { entries(it).keys } ?: emptySet()
    override fun read(path: String): ParcelFileDescriptor.AutoCloseInputStream =
        ParcelFileDescriptor.AutoCloseInputStream(open(path))
    fun open(path: String): ParcelFileDescriptor {
        val document = lookup(path)?.takeUnless { it.directory } ?: throw FileNotFoundException("素材文件不可用")
        return resolver.openFileDescriptor(uri(document.id), "r") ?: throw FileNotFoundException("素材文件不可用")
    }
    override fun write(path: String, block: (OutputStream) -> Unit) {
        val parent = checkNotNull(directory(path.substringBeforeLast('/', ""), true))
        val name = components(path).last()
        val document = entries(parent)[name] ?: create(parent, name, false)
        if (document.directory) throw IOException("文件被同名目录占用")
        val descriptor = resolver.openFileDescriptor(uri(document.id), "rwt") ?: throw IOException("无法写入所选位置")
        ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { block(it); descriptor.fileDescriptor.sync() }
    }
    override fun remove(path: String) {
        val document = lookup(path) ?: return
        if (document.directory && entries(document.id).isNotEmpty()) throw IOException("目录还有其他文件，请检查")
        if (!Documents.deleteDocument(resolver, uri(document.id))) throw IOException("部分素材文件未能清理，请重试")
    }
    fun label(): String {
        val selected = Documents.getTreeDocumentId(tree)
        return resolver.query(uri(selected), arrayOf(Documents.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "自选文件夹"
    }
    fun checkMediaSeek(path: String, size: Long) {
        open(path).use { descriptor ->
            val offset = (size - 1).coerceAtLeast(0)
            if (Os.lseek(descriptor.fileDescriptor, offset, OsConstants.SEEK_SET) != offset)
                throw IOException("所选位置无法按进度读取视频")
        }
    }
    fun checkAccess() {
        val probe = ".probe-" + UUID.randomUUID()
        try {
            write(probe) { it.write(byteArrayOf(11, 23, 37)) }
            open(probe).use { descriptor ->
                Os.lseek(descriptor.fileDescriptor, 2, OsConstants.SEEK_SET)
                val data = ByteArray(1)
                if (Os.read(descriptor.fileDescriptor, data, 0, 1) != 1 || data[0] != 37.toByte())
                    throw IOException("所选位置无法随机读取视频")
            }
        } finally { remove(probe) }
    }
    companion object {
        private val managedNames = setOf("RiseDiaryLibrary", "objects", "staging", "media.bin", "cover.bin",
            "library-id", "library.json", "library.0.json", "library.1.json", ".nomedia", ".migration")
        fun select(resolver: ContentResolver, tree: Uri, create: Boolean): DocumentLibraryDirectory {
            val selected = Documents.getTreeDocumentId(tree)
            val parent = DocumentLibraryDirectory(resolver, tree, selected)
            val name = resolver.query(parent.uri(selected), arrayOf(Documents.Document.COLUMN_DISPLAY_NAME),
                null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            if (name == "RiseDiaryLibrary") return parent
            val existing = parent.entries(selected)["RiseDiaryLibrary"]
            val root = existing ?: if (create) parent.create(selected, "RiseDiaryLibrary", true)
                else throw IOException("所选位置没有素材库目录")
            if (!root.directory) throw IOException("所选位置已有同名文件")
            return DocumentLibraryDirectory(resolver, tree, root.id)
        }
    }
}