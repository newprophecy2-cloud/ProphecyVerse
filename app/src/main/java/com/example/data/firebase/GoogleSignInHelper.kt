package com.example.data.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

object GoogleSignInHelper {
    const val ANDROID_CLIENT_ID = "529724025903-8lljodus08v4iurfm8u1ajj6dr2cj22f.apps.googleusercontent.com"

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    suspend fun requestGoogleIdToken(
        context: Context,
        webClientId: String
    ): Result<String> {
        val cleanWebClientId = webClientId.trim()
        if (cleanWebClientId.isBlank()) {
            return Result.failure(
                IllegalStateException("Google Web OAuth Client ID is not configured yet on the server.")
            )
        }
        val activity = context.findActivity()
            ?: return Result.failure(IllegalStateException("Unable to launch Google Sign-In from this context."))

        return try {
            val credentialManager = CredentialManager.create(activity)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(cleanWebClientId)
                .setAutoSelectEnabled(false)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val response = credentialManager.getCredential(
                request = request,
                context = activity
            )

            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                if (googleCred.idToken.isBlank()) {
                    Result.failure(IllegalStateException("Google did not return an ID token."))
                } else {
                    Result.success(googleCred.idToken)
                }
            } else {
                Result.failure(IllegalStateException("Unexpected credential type returned by Google."))
            }
        } catch (_: GetCredentialCancellationException) {
            Result.failure(IllegalStateException("Google Sign-In was cancelled."))
        } catch (_: NoCredentialException) {
            Result.failure(IllegalStateException("No Google account found on this device. Please add a Google account in device settings."))
        } catch (e: GetCredentialException) {
            Result.failure(IllegalStateException(e.errorMessage?.toString() ?: "Google Sign-In failed."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Google Sign-In failed."))
        }
    }
}
