package com.risediary.app.media

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.risediary.app.data.library.LibraryStorage
import com.risediary.app.data.library.LibraryUsageRegistry
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.FileNotFoundException

@EntryPoint
@InstallIn(SingletonComponent::class)
interface LibraryContentAccess {
    fun storage(): LibraryStorage
    fun usage(): LibraryUsageRegistry
}

/** App-private, read-only, seekable bytes. It never enters the device-video grant registry. */
class LibraryContentProvider : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r" || uri.pathSegments.size != 2 || uri.pathSegments[0] != "video")
            throw FileNotFoundException("无效素材")
        val access = EntryPointAccessors.fromApplication(requireNotNull(context), LibraryContentAccess::class.java)
        return try { runBlocking(Dispatchers.IO) { access.storage().openMedia(uri.pathSegments[1]) } }
        catch (_: IllegalArgumentException) { throw FileNotFoundException("无效素材编号") }
        catch (e: SecurityException) { throw FileNotFoundException("素材库权限已失效").apply { initCause(e) } }
    }
    override fun getType(uri: Uri) = "video/mp4"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = throw UnsupportedOperationException()
}
