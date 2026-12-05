package com.risediary.app.service

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.risediary.app.MainActivity
import com.risediary.app.R
import com.risediary.app.data.library.LibraryTransferManager
import com.risediary.app.data.library.LibraryRelocation
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.*

@AndroidEntryPoint
class LibraryTransferService : Service() {
    @Inject lateinit var transfers: LibraryTransferManager
    @Inject lateinit var relocation: LibraryRelocation
    private var moving = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null
    private var progress: Job? = null
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.library_transfer_channel), NotificationManager.IMPORTANCE_LOW))
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCEL) { work?.cancel(); if (work == null) stopSelf(); return START_NOT_STICKY }
        if (work?.isActive != true) moving = intent?.action == RELOCATE
        ServiceCompat.startForeground(this, ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (work?.isActive != true) {
            progress = scope.launch {
                if (moving) relocation.state.collect { updateNotification() }
                else transfers.state.collect { updateNotification() }
            }
            work = scope.launch {
                try { if (moving) relocation.run() else transfers.run() } finally {
                    progress?.cancel(); progress = null
                    work = null
                    stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        work?.cancel(); progress?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    private fun updateNotification() {
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
            getSystemService(NotificationManager::class.java).notify(ID, notification())
    }
    private fun notification(): Notification {
        val cancel = PendingIntent.getService(this, 231, Intent(this, LibraryTransferService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 232, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        val state = transfers.state.value
        val move = relocation.state.value
        val total = if (moving) move.total else state.totalBytes
        val bytes = if (moving) move.bytes else state.bytes
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(getString(R.string.library_transfer_title))
            .setContentText(if (moving) getString(R.string.library_storage_transfer_notice)
                else getString(R.string.library_transfer_count, state.completed, state.items.size))
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setProgress(100, if (total != null && total > 0) (bytes.toDouble() / total * 100).toInt().coerceIn(0, 100) else 0, total == null)
            .apply { if (!moving || move.phase == "正在复制并校验")
                addAction(0, getString(if (moving) R.string.library_storage_pause else R.string.action_cancel), cancel) }
            .build()
    }
    companion object {
        const val RELOCATE = "com.risediary.library.RELOCATE"
        const val CANCEL = "com.risediary.library.CANCEL"
        private const val CHANNEL = "library_transfers"
        private const val ID = 230
    }
}
