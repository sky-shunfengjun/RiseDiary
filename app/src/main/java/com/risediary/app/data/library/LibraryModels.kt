package com.risediary.app.data.library

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "library_folders", indices = [Index("parentId")])
@Serializable
data class LibraryFolder(
    @PrimaryKey val id: String,
    val parentId: String?,
    val name: String,
    val createdAt: Long
)

@Entity(tableName = "library_assets", indices = [Index("folderId"), Index("sha256")])
@Serializable
data class LibraryAsset(
    @PrimaryKey val id: String,
    val folderId: String?,
    val mediaType: String,
    val originalName: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMillis: Long?,
    val sha256: String,
    val coverFrameMillis: Long?,
    val createdAt: Long,
    val state: String
)

enum class LibraryViewMode { GRID, LIST }

@Entity(tableName = "library_storage")
data class LibraryStorageState(
    @PrimaryKey val slot: Int = 0,
    val libraryId: String,
    val tree: String? = null,
    val document: String? = null,
    val label: String? = null,
    val revision: Long = 0
) {
    internal fun location() = LibraryLocation(tree, document, label)
    internal fun at(location: LibraryLocation, revision: Long = this.revision) =
        copy(tree = location.tree, document = location.document, label = location.label, revision = revision)
}