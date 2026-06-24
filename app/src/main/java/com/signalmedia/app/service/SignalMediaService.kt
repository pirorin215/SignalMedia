package com.signalmedia.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.signalmedia.app.R
import com.signalmedia.app.SignalMediaApp
import com.signalmedia.app.data.AppSettings
import com.signalmedia.app.data.SettingsRepository
import com.signalmedia.app.detection.MotionDetector
import com.signalmedia.app.detection.MotionState
import com.signalmedia.app.location.SpeedProvider
import com.signalmedia.app.media.MediaControllerManager
import com.signalmedia.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** UI と共有するサービス状態。 */
data class ServiceStatus(
    val running: Boolean = false,
    val motionState: MotionState = MotionState.UNKNOWN,
    val speedKmh: Float = 0f,
    val accuracyM: Float = -1f,
    val targetPackage: String? = null,
    val lastAction: String? = null,
)

/** プロセス内で Service ↔ UI 間の状態受け渡しを行うホルダー。 */
object ServiceStatusHolder {
    private val _status = MutableStateFlow(ServiceStatus())
    val status: StateFlow<ServiceStatus> = _status.asStateFlow()

    internal fun update(transform: (ServiceStatus) -> ServiceStatus) {
        _status.value = transform(_status.value)
    }

    internal fun reset() {
        _status.value = ServiceStatus()
    }
}

/**
 * 停車/走行判定 → メディア制御を統括する Foreground Service。
 * 位置情報(1Hz) → [MotionDetector] → [MediaControllerManager] のパイプラインを駆動する。
 */
class SignalMediaService : Service() {

    companion object {
        const val ACTION_START = "com.signalmedia.app.action.START"
        const val ACTION_STOP = "com.signalmedia.app.action.STOP"
        private const val NOTIF_ID = 1001
        private const val CHANNEL_ID = "signal_media_service"
        /** 速度ヒステリシス幅 [km/h]。停車閾値にこれを足した値で走行に切り替える。 */
        private const val HYSTERESIS_KMH = 1.8f

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, SignalMediaService::class.java).setAction(ACTION_START)
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, SignalMediaService::class.java).setAction(ACTION_STOP)
            )
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var speedProvider: SpeedProvider
    private lateinit var media: MediaControllerManager
    private var detector: MotionDetector? = null
    private var currentSettings: AppSettings = AppSettings()
    private var settingsJob: Job? = null
    private var sampleJob: Job? = null
    private var monitoringStarted = false

    override fun onCreate() {
        super.onCreate()
        settingsRepo = (application as SignalMediaApp).settingsRepository
        speedProvider = SpeedProvider(this)
        media = MediaControllerManager(this)
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForegroundService() で起動された場合は即座に startForeground する義務。
        ensureForeground()
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitoring()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> startMonitoring()
        }
        return START_STICKY
    }

    private fun ensureForeground() {
        val state = detector?.state ?: MotionState.UNKNOWN
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification(state),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        )
    }

    private fun startMonitoring() {
        if (monitoringStarted) return
        monitoringStarted = true
        ServiceStatusHolder.update { it.copy(running = true) }
        speedProvider.start()

        settingsJob = scope.launch {
            settingsRepo.settings.collect { s -> applySettings(s) }
        }
        sampleJob = scope.launch {
            speedProvider.samples.collect { sample ->
                ServiceStatusHolder.update {
                    it.copy(speedKmh = sample.speedKmh, accuracyM = sample.accuracyM)
                }
                val d = detector ?: return@collect
                val changed = d.onSample(sample.speedKmh, sample.hasSpeed, sample.timestampMs)
                if (changed != null) onMotionChanged(changed)
            }
        }
    }

    private fun stopMonitoring() {
        if (!monitoringStarted) return
        monitoringStarted = false
        speedProvider.stop()
        settingsJob?.cancel()
        sampleJob?.cancel()
        detector?.reset()
        ServiceStatusHolder.reset()
    }

    private fun applySettings(s: AppSettings) {
        currentSettings = s
        val d = detector ?: MotionDetector(
            stopThresholdKmh = s.speedThresholdKmh,
            moveThresholdKmh = s.speedThresholdKmh + HYSTERESIS_KMH,
            stopDurationMs = s.stopDurationSec * 1000L,
        ).also { detector = it }
        // 設定変更時も判定状態は引き継ぐ（プロパティのみ更新）
        d.stopThresholdKmh = s.speedThresholdKmh
        d.moveThresholdKmh = s.speedThresholdKmh + HYSTERESIS_KMH
        d.stopDurationMs = s.stopDurationSec * 1000L
    }

    private fun onMotionChanged(state: MotionState) {
        android.util.Log.i("SignalMedia/Service", "motion -> $state")
        ServiceStatusHolder.update { it.copy(motionState = state) }
        val s = currentSettings
        when (state) {
            MotionState.STOPPED -> {
                val target = media.selectTarget(s.allowedPackages)
                if (target != null) {
                    media.playIfNotPlaying(target)
                    ServiceStatusHolder.update {
                        it.copy(
                            targetPackage = target.packageName,
                            lastAction = "▶ 再生: ${target.packageName}"
                        )
                    }
                } else {
                    ServiceStatusHolder.update {
                        it.copy(targetPackage = null, lastAction = "停車（対象セッションなし）")
                    }
                }
            }
            MotionState.MOVING -> {
                val paused = media.pauseAllPlaying(s.allowedPackages)
                ServiceStatusHolder.update {
                    it.copy(
                        lastAction = if (paused.isNotEmpty())
                            "⏸ 停止: ${paused.joinToString()}" else "走行検知"
                    )
                }
            }
            MotionState.UNKNOWN -> Unit
        }
        notifyState(state)
    }

    private fun notifyState(state: MotionState) {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.notify(NOTIF_ID, buildNotification(state))
    }

    private fun buildNotification(state: MotionState): Notification {
        val text = when (state) {
            MotionState.STOPPED -> getString(R.string.notif_text_stopped)
            MotionState.MOVING -> getString(R.string.notif_text_running)
            else -> getString(R.string.notif_text_idle)
        }
        val contentIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, contentIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun createChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { setShowBadge(false) }
            mgr.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        speedProvider.stop()
        scope.cancel()
        ServiceStatusHolder.reset()
        super.onDestroy()
    }
}
