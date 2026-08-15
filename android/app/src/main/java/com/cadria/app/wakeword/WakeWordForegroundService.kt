package com.cadria.app.wakeword

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.cadria.app.MainActivity
import com.rementia.openwakeword.lib.WakeWordEngine
import com.rementia.openwakeword.lib.model.DetectionMode
import com.rementia.openwakeword.lib.model.WakeWordModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.cadria.app.CrashLogger

/**
 * Foreground Service que mantiene el motor de wake word escuchando incluso
 * con la app minimizada. Al detectar la palabra, trae MainActivity al frente
 * con un extra que le indica que empiece a escuchar automáticamente.
 */
class WakeWordForegroundService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Default + Job())
    private var engine: WakeWordEngine? = null

    companion object {
        const val CHANNEL_ID = "cadria_wakeword_channel"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_AUTO_LISTEN = "auto_listen"
    }

override fun onCreate() {
    super.onCreate()
        Log.e("CadrIA_WAKE", "🚀🚀🚀 SERVICIO CREADO 🚀🚀🚀")

    CrashLogger.install(this)
    try {
        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }
    } catch (e: Throwable) {
        Log.e("CadrIA", "Error en startForeground", e)
        stopSelf()
        return
    }
    startEngine()
}

override fun onStartCommand(
    intent: Intent?,
    flags: Int,
    startId: Int
): Int {
    Log.e("CadrIA_WAKE", "🔥🔥 onStartCommand EJECUTADO 🔥🔥")
    return START_STICKY
}

private fun startEngine() {
    Log.e("CadrIA_WAKE", "🔥 startEngine() EJECUTADO")

    try {
        Log.e("CadrIA_WAKE", "🔥 Creando WakeWordEngine...")

        val newEngine = WakeWordEngine(
            context = this,
            models = listOf(
                WakeWordModel(
                    "Hey Jarvis",
                    "hey_jarvis_v0.1.onnx",
                    threshold = 0.5f
                )
            ),
            detectionMode = DetectionMode.SINGLE_BEST
        )

        Log.e("CadrIA_WAKE", "🔥 WakeWordEngine CREADO")

        engine = newEngine

        Log.e("CadrIA_WAKE", "🔥 Llamando newEngine.start()")

        newEngine.start()

        Log.e("CadrIA_WAKE", "🔥 newEngine.start() TERMINÓ")

        serviceScope.launch {
            Log.e("CadrIA_WAKE", "🔥 COROUTINE DE DETECTIONS INICIADA")

            newEngine.detections.collect { detection ->
                Log.e(
                    "CadrIA_WAKE",
                    "🔥🔥🔥 WAKE WORD DETECTADA: ${detection.model.name} score=${detection.score}"
                )

                bringAppToForegroundAndListen()
            }
        }

        Log.e("CadrIA_WAKE", "🔥 collect() configurado")

    } catch (e: Throwable) {
        Log.e("CadrIA_WAKE", "💀 ERROR EN WAKEWORD SERVICE", e)
    }
}

    private fun bringAppToForegroundAndListen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            putExtra(EXTRA_AUTO_LISTEN, true)
        }
        startActivity(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "CadrIA - Wake word",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantiene CadrIA escuchando la palabra de activación"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): android.app.Notification {
        val openAppIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, openAppIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("CadrIA está escuchando")
            .setContentText("Di \"Hey Jarvis\" para activarla")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        engine?.stop()
        engine?.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}