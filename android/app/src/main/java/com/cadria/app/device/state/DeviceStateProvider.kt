package com.cadria.app.device.state

data class BatteryState(val percentage: Int, val charging: Boolean)
enum class ConnectionTransport { WIFI, MOBILE, ETHERNET, OTHER, NONE }
data class ConnectionState(val transport: ConnectionTransport, val validated: Boolean)
sealed interface BluetoothState { data class Available(val enabled: Boolean) : BluetoothState; data object PermissionRequired : BluetoothState; data object Unavailable : BluetoothState }
data class StorageState(val availableBytes: Long, val totalBytes: Long)
data class VolumeState(val percentage: Int, val muted: Boolean)
data class CurrentMediaState(val title: String?, val artist: String?, val playing: Boolean?, val available: Boolean)

interface DeviceStateProvider {
    fun battery(): BatteryState?
    fun connection(): ConnectionState
    fun bluetooth(): BluetoothState
    fun storage(): StorageState?
    fun volume(): VolumeState?
    fun media(): CurrentMediaState
}
