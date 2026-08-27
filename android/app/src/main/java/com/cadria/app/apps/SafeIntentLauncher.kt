package com.cadria.app.apps

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.cadria.app.device.DeviceActionExecutionMode
import com.cadria.app.device.DeviceActionResult
import com.cadria.app.network.DeviceAction
import java.net.URLEncoder

class SafeIntentLauncher(private val context: Context) {
    fun execute(action: DeviceAction, mode: DeviceActionExecutionMode): DeviceActionResult {
        val intent = build(action) ?: return DeviceActionResult(false, "Esa acción todavía no está disponible.")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (context.packageManager.resolveActivity(intent, 0) == null) return DeviceActionResult(false, "No encuentro una aplicación compatible instalada.")
        val destination = destination(action)
        val title = "$destination está listo para abrir"
        return if (mode == DeviceActionExecutionMode.BACKGROUND_NOTIFICATION) {
            val shown = PendingVisualActionNotification(context).show(intent, title, "Abrir $destination")
            DeviceActionResult(shown, if (shown) "Preparé $destination. Toca la notificación para abrirlo." else "No pude preparar la acción.")
        } else runCatching { context.startActivity(intent); DeviceActionResult(true) }
            .getOrElse { DeviceActionResult(false, "No pude abrir esa aplicación.") }
    }

    private fun build(action: DeviceAction): Intent? = when (action.type) {
        "OPEN_APP" -> appIntent(action.target)
        "MAP_SEARCH" -> action.query?.let { Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${encode(it)}")) }
        "MAP_NAVIGATE" -> action.query?.let { Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${encode(it)}")) }
        "YOUTUBE_SEARCH" -> action.query?.let { Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${encode(it)}")) }
        "OPEN_URL" -> safeHttp(action.target)?.let { Intent(Intent.ACTION_VIEW, it) }
        "OPEN_SETTINGS" -> settingsIntent(action.query)
        "OPEN_SYSTEM_PANEL" -> panelIntent(action.query)
        else -> null
    }

    private fun appIntent(target: String?): Intent? {
        if (target == "browser") return Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))
        val packageName = PACKAGES[target] ?: return null
        return context.packageManager.getLaunchIntentForPackage(packageName)
    }
    private fun safeHttp(value: String?): Uri? = value?.takeIf(SafeIntentPolicy::isSafeWebUrl)?.let(Uri::parse)
    private fun settingsIntent(target: String?): Intent = when (target) {
        "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        "wifi" -> Intent(Settings.ACTION_WIFI_SETTINGS)
        "notifications" -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        else -> Intent(Settings.ACTION_SETTINGS)
    }
    private fun panelIntent(target: String?): Intent = when (target) {
        "internet" -> Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        else -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    }
    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun destination(action: DeviceAction): String = when (action.type) {
        "MAP_SEARCH", "MAP_NAVIGATE" -> "Maps"
        "YOUTUBE_SEARCH" -> "YouTube"
        "OPEN_SETTINGS", "OPEN_SYSTEM_PANEL" -> "Ajustes"
        "OPEN_URL" -> "el navegador"
        "OPEN_APP" -> DISPLAY_NAMES[action.target] ?: "la aplicación"
        else -> "la aplicación"
    }

    private companion object {
        val PACKAGES = mapOf(
            "instagram" to "com.instagram.android", "whatsapp" to "com.whatsapp", "youtube" to "com.google.android.youtube",
            "youtube_music" to "com.google.android.apps.youtube.music", "maps" to "com.google.android.apps.maps",
            "chrome" to "com.android.chrome", "gmail" to "com.google.android.gm", "spotify" to "com.spotify.music", "tiktok" to "com.zhiliaoapp.musically",
        )
        val DISPLAY_NAMES = mapOf(
            "instagram" to "Instagram", "whatsapp" to "WhatsApp", "youtube" to "YouTube",
            "youtube_music" to "YouTube Music", "maps" to "Maps", "chrome" to "Chrome",
            "gmail" to "Gmail", "spotify" to "Spotify", "tiktok" to "TikTok", "browser" to "el navegador",
        )
    }
}

object SafeIntentPolicy {
    fun isSafeWebUrl(value: String): Boolean = runCatching {
        val uri = java.net.URI(value)
        uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)
    fun isAllowedApp(target: String?): Boolean = target in setOf("instagram", "whatsapp", "youtube", "youtube_music", "maps", "chrome", "gmail", "spotify", "tiktok", "browser")
}
