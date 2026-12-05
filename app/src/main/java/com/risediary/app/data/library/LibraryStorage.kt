package com.risediary.app.data.library

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.risediary.app.data.AppDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

@Serializable
internal data class LibraryLocation(val tree: String? = null, val document: String? = null, val label: String? = null) {
    val external: Boolean get() = tree != null
    fun samePlace(other: LibraryLocation): Boolean =
        if (!external || !other.external) external == other.external
        else Uri.parse(requireNotNull(tree)).authority == Uri.parse(requireNotNull(other.tree)).authority && document == other.document
}

@Singleton
class LibraryStorage internal constructor(val files: LibraryFileStorage, private val context: Context? = null,
    private val database: AppDatabase? = null) {
    @Inject constructor(@ApplicationContext context: Context, database: AppDatabase) :
        this(LibraryFileStorage(File(context.filesDir, "RiseDiaryLibrary")), context, database)

    private val mutation = Mutex()
    private val testInternal = LibraryLocation()
    internal suspend fun <T> serializeMutation(block: suspend () -> T): T = mutation.withLock { block() }
    internal suspend fun <T> whenIdle(block: suspend () -> T): T {
        check(mutation.tryLock()) { "素材库正在处理其他任务，请稍后再试" }
        return try { block() } finally { mutation.unlock() }
    }
    internal suspend fun location() = database?.libraryDao()?.storageState()?.location() ?: testInternal
    internal suspend fun activeDirectory(): LibraryDirectory {
        val state = database?.libraryDao()?.storageState()
        val location = state?.location() ?: testInternal
        return directory(location).also {
            if (location.external && it.libraryMarker() != state?.libraryId)
                throw java.io.IOException("素材库身份已变化，请重新授权")
        }
    }
    internal fun directory(location: LibraryLocation): LibraryDirectory = if (location.external) {
        DocumentLibraryDirectory(checkNotNull(context).contentResolver, Uri.parse(requireNotNull(location.tree)),
            checkNotNull(location.document))
    } else FileLibraryDirectory(files.root)

    internal suspend fun openMedia(id: String): ParcelFileDescriptor {
        val path = libraryMediaPath(id)
        return when (val directory = activeDirectory()) {
            is DocumentLibraryDirectory -> directory.open(path)
            else -> ParcelFileDescriptor.open(files.media(id), ParcelFileDescriptor.MODE_READ_ONLY)
        }
    }
}
