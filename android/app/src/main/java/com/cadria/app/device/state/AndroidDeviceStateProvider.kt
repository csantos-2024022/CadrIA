package com.cadria.app.device.state

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.core.content.ContextCompat
import com.cadria.app.media.MediaControllerManager

class AndroidDeviceStateProvider(private val context: Context) : DeviceStateProvider {
    override fun battery(): BatteryState? {
        val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        val charging = status.getIntExtra(BatteryManager.EXTRA_STATUS, -1) in
            setOf(BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_FULL)
        return BatteryState((level * 100 / scale).coerceIn(0, 100), charging)
    }

    override fun connection(): ConnectionState {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
            ?: return ConnectionState(ConnectionTransport.NONE, false)
        val transport = when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> ConnectionTransport.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> ConnectionTransport.MOBILE
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> ConnectionTransport.ETHERNET
            else -> ConnectionTransport.OTHER
        }
        return ConnectionState(transport, capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
    }

    override fun bluetooth(): BluetoothState {
        if (android.os.Build.VERSION.SDK_INT >= 31 && ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            return BluetoothState.PermissionRequired
        }
        return runCatching {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                ?: return BluetoothState.Unavailable
            BluetoothState.Available(adapter.isEnabled)
        }.getOrDefault(BluetoothState.Unavailable)
    }

    override fun storage(): StorageState? = runCatching {
        val stat = StatFs(Environment.getDataDirectory().absolutePath)
        StorageState(stat.availableBytes, stat.totalBytes)
    }.getOrNull()

    override fun volume(): VolumeState? = runCatching {
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        VolumeState(if (max > 0) current * 100 / max else 0, current == 0 || audio.isStreamMute(AudioManager.STREAM_MUSIC))
    }.getOrNull()

    override fun media(): CurrentMediaState = MediaControllerManager(context).currentState()
}
