package com.videorecord.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.videorecord.app.MainActivity
import com.videorecord.app.R
import com.videorecord.app.log.AppLogger
import com.videorecord.app.recorder.AudioSourceMode
import com.videorecord.app.recorder.RecordingConfig
import com.videorecord.app.recorder.ResolvedVideoParams
import com.videorecord.app.recorder.ScreenRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class RecordingForegroundService : Service() {

    sealed class RecordingState {
        data object Idle : RecordingState()
        data class Recording(
            val outputName: String,
            val params: ResolvedVideoParams
        ) : RecordingState()

        data class Finished(val success: Boolean, val message: String?) : RecordingState()
        data class Error(val message: String) : RecordingState()
    }

    companion object {
        private const val TAG = "RecordingFGS"
        const val CHANNEL_ID = "screen_record"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.videorecord.app.action.START"
        const val ACTION_STOP = "com.videorecord.app.action.STOP"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_QUALITY_ID = "quality_id"
        const val EXTRA_AUDIO_SOURCE = "audio_source"

        private val _state = MutableStateFlow<RecordingState>(RecordingState.Idle)
        val state: StateFlow<RecordingState> = _state.asStateFlow()

        private val _lastMessage = MutableStateFlow<String?>(null)
        val lastMessage: StateFlow<String?> = _lastMessage.asStateFlow()

        fun start(
            context: Context,
            resultCode: Int,
            resultData: Intent,
            config: RecordingConfig
        ) {
            val intent = Intent(context, RecordingForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
                putExtra(EXTRA_QUALITY_ID, config.qualityId)
                putExtra(EXTRA_AUDIO_SOURCE, config.audioSource.name)
            }
            ContextCompatStart(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, RecordingForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        private fun ContextCompatStart(context: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private var recorder: ScreenRecorder? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        AppLogger.i(TAG, "service onCreate")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLogger.d(TAG, "onStartCommand action=${intent?.action}")
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_STOP -> handleStop()
            else -> {
                promoteForeground("录屏服务运行中")
            }
        }
        return START_NOT_STICKY
    }

    private fun handleStart(intent: Intent) {
        if (recorder != null) {
            AppLogger.w(TAG, "already recording, ignore duplicate start")
            return
        }
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (data == null) {
            AppLogger.e(TAG, "missing MediaProjection result data")
            _state.value = RecordingState.Error("缺少 MediaProjection 授权数据")
            stopSelf()
            return
        }

        val qualityId = intent.getStringExtra(EXTRA_QUALITY_ID) ?: "standard"
        val audioSource = AudioSourceMode.fromId(
            intent.getStringExtra(EXTRA_AUDIO_SOURCE) ?: AudioSourceMode.NONE.name
        )
        val config = RecordingConfig(qualityId = qualityId, audioSource = audioSource)
        AppLogger.i(TAG, "handleStart quality=$qualityId audio=${audioSource.name}")

        promoteForeground(getString(R.string.notification_recording))

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = mpm.getMediaProjection(resultCode, data)
        if (projection == null) {
            AppLogger.e(TAG, "getMediaProjection returned null")
            _state.value = RecordingState.Error("无法获取 MediaProjection")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        val screenRecorder = ScreenRecorder(
            context = applicationContext,
            mediaProjection = projection,
            config = config,
            listener = object : ScreenRecorder.Listener {
                override fun onStarted(params: ResolvedVideoParams, outputName: String) {
                    AppLogger.i(
                        TAG,
                        "recording started file=$outputName " +
                            "${params.width}x${params.height}@${params.fps}"
                    )
                    _state.value = RecordingState.Recording(outputName, params)
                    if (params.downgradeMessage != null) {
                        _lastMessage.value = params.downgradeMessage
                    }
                    updateNotification("正在录制 $outputName")
                }

                override fun onStopped(success: Boolean, message: String?) {
                    AppLogger.i(TAG, "recording stopped success=$success message=${message ?: "-"}")
                    _state.value = RecordingState.Finished(success, message)
                    if (message != null) _lastMessage.value = message
                    recorder = null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }

                override fun onError(message: String) {
                    AppLogger.e(TAG, "recording error: $message")
                    _state.value = RecordingState.Error(message)
                    _lastMessage.value = message
                }
            }
        )
        recorder = screenRecorder
        screenRecorder.start()
    }

    private fun handleStop() {
        AppLogger.i(TAG, "handleStop")
        recorder?.stop()
        recorder = null
    }

    private fun promoteForeground(content: String) {
        val notification = buildNotification(content)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(content: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(content))
    }

    private fun buildNotification(content: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RecordingForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notification_stop), stopIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        recorder?.stop()
        recorder = null
        if (_state.value is RecordingState.Recording) {
            _state.value = RecordingState.Idle
        }
        super.onDestroy()
    }
}
