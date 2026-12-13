package io.github.comenia.som.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import io.github.comenia.som.MainActivity
import io.github.comenia.som.SomApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 처리하는 동안 앱이 뒤로 가도 멈추지 않도록 알림과 함께 도는 서비스.
 * 처리가 끝나면 결과 알림을 남기고 스스로 멈춘다.
 */
class ProcessForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        startForeground(ONGOING_ID, build("처리를 준비하고 있어요", null, ongoing = true), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (watcher == null) {
            val processor = (application as SomApplication).processService
            watcher = scope.launch {
                processor.run.collect { run ->
                    when {
                        run == null -> finish(null)
                        run.finished -> finish(run)
                        else -> notify(
                            ONGOING_ID,
                            build("${run.action.label} 처리 중 (${run.finishedCount}/${run.entries.size})", run, ongoing = true),
                        )
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun finish(run: ProcessRun?) {
        if (run != null) {
            val text = "완료 ${run.doneCount}, 건너뜀 ${run.skippedCount}, 실패 ${run.failedCount}"
            notify(DONE_ID, build("${run.action.label} 처리 끝", run, ongoing = false, text = text))
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Android 15: dataSync 서비스 시간 제한에 걸리면 멈춘다 (처리는 보통 몇 분 안에 끝난다). */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notify(id: Int, notification: Notification) {
        getSystemService(NotificationManager::class.java).notify(id, notification)
    }

    private fun build(title: String, run: ProcessRun?, ongoing: Boolean, text: String? = null): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentIntent(open)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setOnlyAlertOnce(true)
        if (text != null) builder.setContentText(text)
        if (ongoing && run != null && run.entries.isNotEmpty()) {
            builder.setProgress(run.entries.size, run.finishedCount, false)
        }
        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "processing"
        private const val ONGOING_ID = 1
        private const val DONE_ID = 2

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "품절/숨김 처리", NotificationManager.IMPORTANCE_LOW),
                )
            }
        }

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ProcessForegroundService::class.java))
        }
    }
}
