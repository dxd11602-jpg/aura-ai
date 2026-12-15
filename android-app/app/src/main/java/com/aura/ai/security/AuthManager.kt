package com.aura.ai.security

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException

/** Google sign-in. The resulting ID token is verified by the Zerkso server. */
class AuthManager(private val settings: SecureSettings) {

    /** Returns null on success, "" if the user cancelled, otherwise a short error message. */
    suspend fun signIn(activity: Activity, silent: Boolean = false): String? = try {
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(WEB_CLIENT_ID)
            .setFilterByAuthorizedAccounts(silent)
            .setAutoSelectEnabled(silent)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val google = GoogleIdTokenCredential.createFrom(credential.data)
            settings.saveSession(google.idToken, google.id)
            null
        } else {
            "Unsupported sign-in result"
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: GetCredentialCancellationException) {
        ""
    } catch (e: NoCredentialException) {
        "No Google account found. Add one in phone settings, and make sure your email is a test user. / مفيش حساب جوجل متاح"
    } catch (e: GetCredentialException) {
        "Sign-in failed (${e.type})"
    } catch (e: Exception) {
        "Sign-in failed"
    }

    companion object {
        // Public identifier of the Google Cloud "Web application" client (not a secret).
        const val WEB_CLIENT_ID = "743336532115-c56it1bkak636rgnkhggh1c03n83oktt.apps.googleusercontent.com"
    }
}
