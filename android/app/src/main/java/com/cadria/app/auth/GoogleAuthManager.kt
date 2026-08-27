package com.cadria.app.auth

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

object GoogleAuthManager {

    private const val SERVER_CLIENT_ID =
        "1030321492077-da66pldh3o43d2qh3cj1o9mlegb51sm9.apps.googleusercontent.com"

    private fun buildRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope("https://www.googleapis.com/auth/gmail.readonly"),
                    // calendar.events permite leer y administrar únicamente
                    // eventos, sin ampliar el acceso a configuración/calendarios.
                    Scope("https://www.googleapis.com/auth/calendar.events")
                )
            )
            .requestOfflineAccess(SERVER_CLIENT_ID, true)
            .build()

    suspend fun authorize(context: Context): AuthorizationResult {
        return Identity.getAuthorizationClient(context).authorize(buildRequest()).await()
    }

    fun authorizationResultFromIntent(context: Context, data: Intent): AuthorizationResult {
        return Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
    }
}
