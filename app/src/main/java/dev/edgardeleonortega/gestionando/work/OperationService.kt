package dev.edgardeleonortega.gestionando.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.edgardeleonortega.gestionando.AppContainer
import dev.edgardeleonortega.gestionando.GestionandoApp
import dev.edgardeleonortega.gestionando.MainActivity
import dev.edgardeleonortega.gestionando.R
import dev.edgardeleonortega.gestionando.data.files.OperationState
import dev.edgardeleonortega.gestionando.i18n.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the app alive, with a progress notification, while a long operation runs: without it
 * Android can close the app halfway through a big copy when the user switches to another one.
 * The work itself stays in FileOperationsManager; this only follows it.
 */
class OperationService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var following = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val operations = (application as GestionandoApp).container.fileOperations
        // Always first: Android requires it right after starting, even if the work already ended.
        val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(operations.state.value), type)
        if (intent?.action == ACTION_CANCEL) operations.cancel()
        if (!following) {
            following = true
            scope.launch {
                operations.state.collect { state ->
                    if (state == null) {
                        stop()
                    } else {
                        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(state))
                        delay(UPDATE_EVERY_MS) // StateFlow skips what happens meanwhile
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15+ limits this kind of service to 6 hours a day; the operation goes on without it. */
    override fun onTimeout(startId: Int, fgsType: Int) = stop()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun stop() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(state: OperationState?): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, OperationService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE,
        )
        val fraction = state?.progress?.fraction
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(state?.title ?: tr(R.string.preparing))
            .setContentText(state?.progress?.currentName?.ifEmpty { null } ?: tr(R.string.preparing))
            .setProgress(100, ((fraction ?: 0f) * 100).toInt(), fraction == null)
            .setContentIntent(open)
            .addAction(0, tr(R.string.cancel), cancel)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val TAG = "OperationService"
        private const val CHANNEL_ID = "operations"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_CANCEL = "dev.edgardeleonortega.gestionando.action.CANCEL"
        private const val UPDATE_EVERY_MS = 500L

        /** Quick operations end before this and never show a notification. */
        private const val START_AFTER_MS = 1000L

        /** Called once, when the app starts. */
        fun watch(context: Context, container: AppContainer) {
            container.applicationScope.launch {
                container.fileOperations.state.map { it != null }.distinctUntilChanged().collectLatest { running ->
                    if (!running) return@collectLatest
                    delay(START_AFTER_MS)
                    start(context)
                }
            }
        }

        private fun start(context: Context) {
            // Again each time, so its name follows the app's language.
            val channel = NotificationChannel(CHANNEL_ID, tr(R.string.channel_operations), NotificationManager.IMPORTANCE_LOW)
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
            try {
                ContextCompat.startForegroundService(context, Intent(context, OperationService::class.java))
            } catch (e: IllegalStateException) {
                // Not allowed if the app went to the background in that second; the work continues.
                Log.w(TAG, "Couldn't start the progress notification", e)
            }
        }
    }
}
