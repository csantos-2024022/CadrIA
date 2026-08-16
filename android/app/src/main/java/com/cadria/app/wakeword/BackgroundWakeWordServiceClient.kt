package com.cadria.app.wakeword

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BackgroundWakeWordServiceClient(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val _status = MutableStateFlow(BackgroundWakeWordStatus())
    val status: StateFlow<BackgroundWakeWordStatus> = _status.asStateFlow()
    private var service: WakeWordForegroundService? = null
    private var statusJob: Job? = null
    private var bound = false
    private var activityVisible = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as WakeWordForegroundService.LocalBinder
            service = localBinder.service
            bound = true
            statusJob?.cancel()
            statusJob = scope.launch { localBinder.status.collect { _status.value = it } }
            localBinder.setActivityVisible(activityVisible)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            statusJob?.cancel()
            statusJob = null
            service = null
            bound = false
            _status.value = BackgroundWakeWordStatus()
        }
    }

    fun bind(activityVisible: Boolean) {
        this.activityVisible = activityVisible
        if (bound) {
            service?.setActivityVisible(activityVisible)
            return
        }
        appContext.bindService(
            Intent(appContext, WakeWordForegroundService::class.java),
            connection,
            Context.BIND_AUTO_CREATE,
        )
    }

    fun setActivityVisible(visible: Boolean) {
        activityVisible = visible
        service?.setActivityVisible(visible)
    }

    fun enable() {
        val intent = Intent(appContext, WakeWordForegroundService::class.java).apply {
            action = WakeWordForegroundService.ACTION_ENABLE
            putExtra(WakeWordForegroundService.EXTRA_ACTIVITY_VISIBLE, activityVisible)
        }
        ContextCompat.startForegroundService(appContext, intent)
    }

    fun disable() {
        service?.disableBackgroundMode() ?: appContext.stopService(
            Intent(appContext, WakeWordForegroundService::class.java)
        )
    }

    fun unbind() {
        if (!bound) return
        statusJob?.cancel()
        statusJob = null
        appContext.unbindService(connection)
        service = null
        bound = false
    }
}
