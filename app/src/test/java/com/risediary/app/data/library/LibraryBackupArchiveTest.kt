package com.risediary.app.data.library

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryBackupArchiveTest {
    @get:Rule val temporary = TemporaryFolder()

    private val id = "1d11bd1b-2e41-435b-97fe-04868c7fb186"
    private val otherId = "a4d05608-c3dc-44fc-8ee3-a844815a8d95"
    private val media = byteArrayOf(10, 20, 30, 40)
    private val asset = LibraryAsset(id, null, "video", "original.mp4", "video", "video/mp4",
        4, 1000, media.inputStream().libraryDigest().sha256, null, 1, "ready")

    @Test fun originalBytesAreStoredAndFolderAndCoverAreRetained() {
        val folder = LibraryFolder(otherId, null, "folder", 1)
        val source = FileLibraryDirectory(temporary.newFolder())
        source.write(libraryMediaPath(id)) { it.write(media) }
        source.write(libraryCoverPath(id)) { it.write(byteArrayOf(1, 2)) }
        val file = temporary.newFile()
        file.outputStream().use { writeLibraryBackup(source, LibrarySnapshot(listOf(asset.copy(folderId = folder.id)), listOf(folder)), it) }
        ZipFile(file).use { zip ->
            val manifest = readLibraryBackup(zip)
            assertEquals(listOf(folder), manifest.folders)
            assertEquals(folder.id, manifest.assets.single().folderId)
            assertEquals(2L, manifest.covers.getValue(id).size)
            val entry = zip.getEntry(libraryMediaPath(id))
            assertEquals(ZipEntry.STORED, entry.method)
            assertArrayEquals(media, zip.getInputStream(entry).use { it.readBytes() })
        }
    }

    @Test fun unrelatedArchiveEntryIsRejectedBeforeRestore() {
        val file = temporary.newFile()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write("""{"version":1,"folders":[],"assets":[],"covers":{}}""".encodeToByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("unrelated"))
            zip.closeEntry()
        }
        ZipFile(file).use { zip ->
            assertThrows(IllegalArgumentException::class.java) { readLibraryBackup(zip) }
        }
    }

    @Test fun identityDeterminesMergingEvenWhenContentIsIdentical() {
        val manifest = LibraryBackupManifest(assets = listOf(asset, asset.copy(id = otherId)))
        val plan = planLibraryRestore(manifest, LibrarySnapshot(listOf(asset.copy(name = "local"))))
        assertEquals(listOf(otherId), plan.assets.map { it.id })
        assertEquals(1, plan.skipped)
        assertEquals(4L, plan.bytes)
    }

    @Test fun conflictingUuidRejectsTheCandidate() {
        val manifest = LibraryBackupManifest(assets = listOf(asset))
        val different = asset.copy(sha256 = "0".repeat(64))
        assertThrows(IllegalArgumentException::class.java) {
            planLibraryRestore(manifest, LibrarySnapshot(listOf(different)))
        }
    }

    @Test fun previewCountsMediaAndCoverBeyondFourGiBWithoutTruncating() {
        val large = asset.copy(sizeBytes = 4_294_967_299L)
        val cover = LibraryBackupFile(2, "0".repeat(64))
        val manifest = LibraryBackupManifest(assets = listOf(large), covers = mapOf(id to cover))
        assertEquals(4_294_967_301L, planLibraryRestore(manifest, LibrarySnapshot()).bytes)
    }

    @Test fun emptyLibraryRoundTrips() {
        val file = temporary.newFile()
        val source = FileLibraryDirectory(temporary.newFolder())
        file.outputStream().use { writeLibraryBackup(source, LibrarySnapshot(), it) }
        ZipFile(file).use {
            assertEquals(0L, planLibraryRestore(readLibraryBackup(it), LibrarySnapshot()).bytes)
        }
    }

    @Test fun damagedVideoDoesNotBecomeAStoredObject() {
        val file = temporary.newFile()
        val source = FileLibraryDirectory(temporary.newFolder())
        val target = FileLibraryDirectory(temporary.newFolder())
        source.write(libraryMediaPath(id)) { it.write(media) }
        file.outputStream().use {
            writeLibraryBackup(source, LibrarySnapshot(listOf(asset)), it)
        }
        ZipFile(file).use { zip ->
            assertThrows(java.io.IOException::class.java) {
                restoreLibraryBackupObject(zip, target, asset.copy(sha256 = "0".repeat(64)), null, {})
            }
        }
        assertFalse(target.has(libraryMediaPath(id)))
    }
}
