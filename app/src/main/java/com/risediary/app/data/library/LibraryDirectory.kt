package com.risediary.app.data.library

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal interface LibraryDirectory {
    fun children(path: String = ""): Set<String>
    fun read(path: String): InputStream
    fun write(path: String, block: (OutputStream) -> Unit)
    fun touch(path: String) { write(path) {} }
    fun remove(path: String)
    fun has(path: String): Boolean = path.substringAfterLast('/') in children(path.substringBeforeLast('/', ""))
}

internal class FileLibraryDirectory(private val root: File) : LibraryDirectory {
    private fun file(path: String): File {
        val base = root.canonicalFile.toPath()
        val file = path.split('/').filter { it.isNotEmpty() }.fold(base.toFile()) { parent, name -> File(parent, name) }
        require(file.absoluteFile.toPath().normalize() == file.canonicalFile.toPath() &&
            file.canonicalFile.toPath().startsWith(base)) { "无效的素材库路径" }
        return file
    }
    override fun children(path: String): Set<String> {
        val directory = file(path)
        return if (!directory.exists()) emptySet() else directory.list()?.toSet()
            ?: throw IOException("无法读取素材库目录")
    }
    override fun read(path: String) = file(path).inputStream()
    override fun write(path: String, block: (OutputStream) -> Unit) {
        val target = file(path)
        val parent = checkNotNull(target.parentFile)
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("无法创建素材库目录")
        val temp = file(path + pendingSuffix)
        try {
            temp.outputStream().use { block(it); it.fd.sync() }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { temp.delete() }
    }
    override fun touch(path: String) {
        val target = file(path)
        val parent = checkNotNull(target.parentFile)
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("无法创建素材库目录")
        if (!target.createNewFile() && !target.isFile) throw IOException("无法创建素材库标记")
    }
    override fun remove(path: String) {
        for (owned in listOf(file(path + pendingSuffix), file(path))) {
            if (owned.exists() && !owned.delete()) throw IOException("部分素材文件未能清理，请重试")
        }
    }
    private companion object { const val pendingSuffix = ".risediary-writing" }
}

internal fun InputStream.libraryDigest(check: () -> Unit = {}, output: OutputStream? = null,
    progress: (Long) -> Unit = {}): LibraryCopy {
    val buffer = ByteArray(256 * 1024)
    val digest = MessageDigest.getInstance("SHA-256")
    var size = 0L
    while (true) {
        check()
        val count = read(buffer)
        if (count < 0) break
        output?.write(buffer, 0, count)
        digest.update(buffer, 0, count)
        size = Math.addExact(size, count.toLong())
        progress(size)
    }
    return LibraryCopy(size, digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
}

internal fun libraryFingerprint(directory: LibraryDirectory, path: String, check: () -> Unit = {}): LibraryCopy =
    directory.read(path).use { it.libraryDigest(check) }

internal fun copyVerifiedLibraryFile(source: LibraryDirectory, target: LibraryDirectory, path: String,
    expected: LibraryCopy, check: () -> Unit, progress: (Long) -> Unit = {}) {
    target.write(path) { output ->
        if (source.read(path).use { it.libraryDigest(check, output, progress) } != expected)
            throw IOException("原文件大小或内容已变化")
    }
    if (libraryFingerprint(target, path, check) != expected) throw IOException("新位置的文件校验失败")
}

internal fun libraryMediaPath(id: String) = "objects/${requireLibraryId(id)}/media.bin"
internal fun libraryCoverPath(id: String) = "objects/${requireLibraryId(id)}/cover.bin"
internal fun requireLibraryId(id: String): String {
    require(java.util.UUID.fromString(id).toString() == id) { "无效的素材编号" }
    return id
}
internal fun InputStream.readBytesBounded(limit: Int): ByteArray {
    val bytes = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        check(bytes.size() + count <= limit) { "文件大小超过限制" }
        bytes.write(buffer, 0, count)
    }
    return bytes.toByteArray()
}

internal fun removeLibraryObject(directory: LibraryDirectory, id: String) {
    directory.remove(libraryMediaPath(id))
    directory.remove(libraryCoverPath(id))
    val objectPath = "objects/"+requireLibraryId(id)
    if (directory.children(objectPath).isEmpty()) directory.remove(objectPath)
}
internal fun relocateLibraryFile(
    source: LibraryDirectory,
    target: LibraryDirectory,
    path: String,
    expected: LibraryCopy,
    checkpointed: Boolean,
    beforeCopy: () -> Unit,
    check: () -> Unit,
    progress: (Long) -> Unit = {}
) {
    if (checkpointed) {
        val matches = try { libraryFingerprint(target, path, check) == expected }
        catch (_: IOException) { false }
        if (matches) return
    }
    beforeCopy()
    copyVerifiedLibraryFile(source, target, path, expected, check, progress)
}