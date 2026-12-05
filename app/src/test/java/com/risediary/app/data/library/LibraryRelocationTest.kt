package com.risediary.app.data.library

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class LibraryRelocationTest {
    @Test fun corruptNewCatalogKeepsPreviousGenerationReadable() {
        val root = Files.createTempDirectory("library-catalog").toFile()
        try {
            val directory = FileLibraryDirectory(root)
            val first = LibraryCatalog(libraryId = UUID.randomUUID().toString(), revision = 1)
            writeLibraryCatalog(directory, first)
            writeLibraryCatalog(directory, first.copy(revision = 2))
            File(root, "library.0.json").writeText("partial")
            assertEquals(first, readLibraryCatalog(directory))
        } finally { root.deleteRecursively() }
    }

    @Test fun failedCopyKeepsSourceAndRejectsUnverifiedTarget() {
        val root = Files.createTempDirectory("library-relocation").toFile()
        try {
            val from = FileLibraryDirectory(File(root, "source"))
            val to = FileLibraryDirectory(File(root, "target"))
            val path = "objects/${UUID.randomUUID()}/media.bin"
            from.write(path) { it.write(byteArrayOf(1, 2, 3)) }
            val fingerprint = libraryFingerprint(from, path)
            assertTrue(runCatching {
                copyVerifiedLibraryFile(from, to, path, fingerprint.copy(size = 4), check = {})
            }.exceptionOrNull() is IOException)
            assertEquals(fingerprint, libraryFingerprint(from, path))
            copyVerifiedLibraryFile(from, to, path, fingerprint, check = {})
            assertEquals(fingerprint, libraryFingerprint(to, path))
        } finally { root.deleteRecursively() }
    }

    @Test fun tornReplacementDoesNotOverwriteTheOnlyReadableSlotOnRetry() {
        val root = Files.createTempDirectory("library-catalog-retry").toFile()
        try {
            val directory = FileLibraryDirectory(root)
            val first = LibraryCatalog(libraryId = UUID.randomUUID().toString(), revision = 1)
            writeLibraryCatalog(directory, first)
            File(root, "library.0.json").writeText("incomplete second write")
            val next = nextLibraryRevision(2, readLibraryCatalog(directory))
            writeLibraryCatalog(directory, first.copy(revision = next))
            File(root, "library.0.json").writeText("incomplete retry")
            assertEquals(first, readLibraryCatalog(directory))
        } finally { root.deleteRecursively() }
    }

    @Test fun fullDestinationCannotHideSourceOrMakeAnUncommittedCatalog() {
        val root = Files.createTempDirectory("library-out-of-space").toFile()
        try {
            val from = FileLibraryDirectory(File(root, "source"))
            val to = FileLibraryDirectory(File(root, "target"))
            val noSpace = object : LibraryDirectory by to {
                override fun write(path: String, block: (java.io.OutputStream) -> Unit) {
                    throw IOException("disk full")
                }
            }
            val id = UUID.randomUUID().toString()
            val path = libraryMediaPath(id)
            from.write(path) { it.write(byteArrayOf(1, 2, 3)) }
            val original = libraryFingerprint(from, path)
            val attempt = runCatching { copyVerifiedLibraryFile(from, noSpace, path, original, check = {}) }
            assertTrue(attempt.exceptionOrNull() is IOException)
            assertEquals(original, libraryFingerprint(from, path))
            assertNull(readLibraryCatalog(to))
        } finally { root.deleteRecursively() }
    }

    @Test fun resumedCopyKeepsVerifiedVideoAndReplacesEditedCover() {
        val root = Files.createTempDirectory("library-resume").toFile()
        try {
            val source = FileLibraryDirectory(File(root, "source"))
            val target = FileLibraryDirectory(File(root, "target"))
            val id = UUID.randomUUID().toString()
            val media = libraryMediaPath(id)
            val cover = libraryCoverPath(id)
            source.write(media) { it.write(byteArrayOf(1, 2, 3)) }
            source.write(cover) { it.write(byteArrayOf(4)) }
            val mediaFingerprint = libraryFingerprint(source, media)
            copyVerifiedLibraryFile(source, target, media, mediaFingerprint, check = {})
            copyVerifiedLibraryFile(source, target, cover, libraryFingerprint(source, cover), check = {})
            source.write(cover) { it.write(byteArrayOf(5)) }
            relocateLibraryFile(source, target, media, mediaFingerprint, true, { fail("verified media was copied again") }, {})
            relocateLibraryFile(source, target, cover, libraryFingerprint(source, cover), true, {}, {})
            assertArrayEquals(byteArrayOf(5), target.read(cover).use { it.readBytes() })
        } finally { root.deleteRecursively() }
    }

    @Test fun revokedPermissionIsReportedAndSourceRemainsUsable() {
        val root = Files.createTempDirectory("library-grant").toFile()
        try {
            val source = FileLibraryDirectory(File(root, "source"))
            val unused = FileLibraryDirectory(File(root, "target"))
            val target = object : LibraryDirectory by unused {
                override fun read(path: String): java.io.InputStream = throw SecurityException("revoked")
            }
            val media = libraryMediaPath(UUID.randomUUID().toString())
            source.write(media) { it.write(byteArrayOf(3)) }
            val fingerprint = libraryFingerprint(source, media)
            val outcome = runCatching {
                relocateLibraryFile(source, target, media, fingerprint, true, { fail("target grant was revoked") }, {})
            }
            assertTrue(outcome.exceptionOrNull() is SecurityException)
            assertEquals(fingerprint, libraryFingerprint(source, media))
        } finally { root.deleteRecursively() }
    }

    @Test fun abandoningACopyRemovesItsInterruptedTemporaryFile() {
        val root = Files.createTempDirectory("library-abandon").toFile()
        try {
            val directory = FileLibraryDirectory(root)
            val media = libraryMediaPath(UUID.randomUUID().toString())
            val interrupted = File(root, media + ".risediary-writing")
            assertTrue(interrupted.parentFile!!.mkdirs())
            interrupted.writeBytes(byteArrayOf(3))
            directory.remove(media)
            assertFalse(interrupted.exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun activeReaderPreventsMoveAndCanReadAgainAfterPause() {
        val registry = LibraryUsageRegistry()
        val reader = Any()
        assertTrue(registry.hold(reader, "existing"))
        assertTrue(runCatching { registry.reserveRelocation() }.isFailure)
        registry.release(reader)
        registry.reserveRelocation().use { assertFalse(registry.hold(reader, "new")) }
        assertTrue(registry.hold(reader, "new"))
    }
}