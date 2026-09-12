package com.cadria.app.messaging.whatsapp

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class WhatsAppAvailability { NONE, NORMAL, BUSINESS, BOTH }

data class PreparedNewWhatsAppMessage(
    val recipient: String,
    val phoneDigits: String,
    val message: String,
    val packageName: String,
)

enum class WhatsAppLaunchResult { OPENED, NOT_AVAILABLE, FAILED }

class WhatsAppConversationLauncher(private val context: Context) {
    companion object {
        const val NORMAL_PACKAGE = "com.whatsapp"
        const val BUSINESS_PACKAGE = "com.whatsapp.w4b"

        fun clickToChatUrl(phoneDigits: String, message: String): String {
            if (message.isBlank()) return "https://wa.me/$phoneDigits"
            val encoded = URLEncoder.encode(message, StandardCharsets.UTF_8.name()).replace("+", "%20")
            return "https://wa.me/$phoneDigits?text=$encoded"
        }

        fun clickToChatUri(phoneDigits: String, message: String): Uri =
            Uri.parse(clickToChatUrl(phoneDigits, message))
    }

    fun availability(): WhatsAppAvailability {
        val normal = isInstalled(NORMAL_PACKAGE)
        val business = isInstalled(BUSINESS_PACKAGE)
        return when {
            normal && business -> WhatsAppAvailability.BOTH
            normal -> WhatsAppAvailability.NORMAL
            business -> WhatsAppAvailability.BUSINESS
            else -> WhatsAppAvailability.NONE
        }
    }

    fun launch(prepared: PreparedNewWhatsAppMessage): WhatsAppLaunchResult = try {
        val intent = buildIntent(prepared).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) == null) WhatsAppLaunchResult.NOT_AVAILABLE
        else {
            context.startActivity(intent)
            WhatsAppLaunchResult.OPENED
        }
    } catch (_: Exception) {
        WhatsAppLaunchResult.FAILED
    }

    fun buildIntent(prepared: PreparedNewWhatsAppMessage): Intent = Intent(
        Intent.ACTION_VIEW,
        clickToChatUri(prepared.phoneDigits, prepared.message),
    ).setPackage(prepared.packageName)

    private fun isInstalled(packageName: String): Boolean = try {
        @Suppress("DEPRECATION")
        context.packageManager.getApplicationInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}
