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
import com.risediary.app.data.library.LibraryBackupOperations
import com.risediary.app.data.library.LibraryTransferManager
import com.risediary.app.data.library.LibraryRelocation
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.*

@AndroidEntryPoint
class LibraryTransferService : Service() {
    @Inject lateinit var transfers: LibraryTransferManager
    @Inject lateinit var relocation: LibraryRelocation
    @Inject lateinit var backups: LibraryBackupOperations
    private var current = IMPORT
    private val queued = ArrayDeque<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null
    private var active: Job? = null
    private var progress: Job? = null
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.library_transfer_channel), NotificationManager.IMPORTANCE_LOW))
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            CANCEL, CANCEL_BACKUP -> {
                if (intent.action == CANCEL || current == BACKUP) active?.cancel()
                if (work == null) stopSelf()
                return START_NOT_STICKY
            }
        }
        val requested = when (intent?.action) {
            RELOCATE -> RELOCATE
            BACKUP -> BACKUP
            else -> IMPORT
        }
        if (work?.isActive == true) {
            if (requested != current && requested !in queued) queued.addLast(requested)
        } else {
            queued.addLast(requested)
            current = requested
            ServiceCompat.startForeground(this, ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            work = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    while (queued.isNotEmpty()) {
                        current = queued.removeFirst()
                        updateNotification()
                        runCurrent()
                    }
                } finally {
                    work = null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }.also { it.start() }
        }
        return START_NOT_STICKY
    }

    private suspend fun runCurrent() = supervisorScope {
        progress = launch {
            when (current) {
                RELOCATE -> relocation.state.collect { updateNotification() }
                BACKUP -> backups.status.collect { updateNotification() }
                else -> transfers.state.collect { updateNotification() }
            }
        }
        val job = async(start = CoroutineStart.LAZY) {
            when (current) {
                RELOCATE -> relocation.run()
                BACKUP -> backups.run()
                else -> transfers.run()
            }
        }
        active = job
        try {
            job.await()
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
        } catch (failure: Exception) {
            if (current == BACKUP) backups.reportUnexpectedFailure()
            android.util.Log.w("LibraryTransfer", "Could not complete foreground task: ${failure.javaClass.simpleName}")
        } finally {
            active = null
            progress?.cancel()
            progress = null
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        work?.cancel(); progress?.cancel()
        queued.clear()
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
        val backup = backups.status.value
        val total = when (current) { RELOCATE -> move.total; BACKUP -> backup.total; else -> state.totalBytes }
        val bytes = when (current) { RELOCATE -> move.bytes; BACKUP -> backup.bytes; else -> state.bytes }
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(getString(R.string.library_transfer_title))
            .setContentText(when (current) {
                RELOCATE, BACKUP -> getString(R.string.library_storage_transfer_notice)
                else -> getString(R.string.library_transfer_count, state.completed, state.items.size)
            })
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setProgress(100, if (total != null && total > 0) (bytes.toDouble() / total * 100).toInt().coerceIn(0, 100) else 0, total == null)
            .apply { if (current != RELOCATE || move.phase == "正在复制并校验")
                addAction(0, getString(if (current == RELOCATE) R.string.library_storage_pause else R.string.action_cancel), cancel) }
            .build()
    }
    companion object {
        const val RELOCATE = "com.risediary.library.RELOCATE"
        const val CANCEL = "com.risediary.library.CANCEL"
        const val BACKUP = "com.risediary.library.BACKUP"
        const val CANCEL_BACKUP = "com.risediary.library.CANCEL_BACKUP"
        private const val IMPORT = ""
        private const val CHANNEL = "library_transfers"
        private const val ID = 230
    }
}
