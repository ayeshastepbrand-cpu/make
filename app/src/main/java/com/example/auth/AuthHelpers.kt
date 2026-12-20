package com.example.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.util.findActivity
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "Auth"

/**
 * Snapshot of profile fields returned by the Google OAuth credential before
 * FirebaseAuth emits the signed-in user, so first-time account creation never
 * misses the user's display name, email, or avatar URL.
 */
data class OAuthProfileHint(
    val displayName: String? = null,
    val email: String? = null,
    val photoUrl: String? = null,
    val isInteractive: Boolean = false,
) {
    fun matchesEmail(userEmail: String?): Boolean {
        val hintEmail = email?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: return true
        val targetEmail = userEmail?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: return true
        return hintEmail == targetEmail
    }
}

fun FirebaseUser.resolvedEmail(): String? =
    email?.trim()?.takeIf { it.isNotEmpty() }
        ?: providerData.firstNotNullOfOrNull { it.email?.trim()?.takeIf(String::isNotEmpty) }

fun FirebaseUser.resolvedExplicitDisplayName(): String? =
    displayName?.trim()?.takeIf { it.isNotEmpty() }
        ?: providerData.firstNotNullOfOrNull { it.displayName?.trim()?.takeIf(String::isNotEmpty) }

fun FirebaseUser.resolvedDisplayName(fallback: String = "Viewer"): String =
    resolvedExplicitDisplayName()
        ?: resolvedEmail()?.substringBefore('@')?.trim()?.takeIf { it.isNotEmpty() }
        ?: fallback

fun FirebaseUser.resolvedPhotoUrl(): String? =
    photoUrl?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        ?: providerData.firstNotNullOfOrNull { it.photoUrl?.toString()?.trim()?.takeIf(String::isNotEmpty) }

private fun GoogleIdTokenCredential.toProfileHint(isInteractive: Boolean): OAuthProfileHint {
    val combinedName = listOfNotNull(
        givenName?.trim()?.takeIf { it.isNotEmpty() },
        familyName?.trim()?.takeIf { it.isNotEmpty() },
    ).joinToString(" ").takeIf { it.isNotEmpty() }
    val cleanName = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: combinedName
    val cleanEmail = id.trim().takeIf { it.contains('@') }
    val cleanPhoto = profilePictureUri?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    return OAuthProfileHint(
        displayName = cleanName,
        email = cleanEmail,
        photoUrl = cleanPhoto,
        isInteractive = isInteractive,
    )
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

/**
 * Silent Google OAuth auto sign-in for returning users.
 * Sends exactly one credential option (`GetGoogleIdOption`) per request.
 */
fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onProfileHintReady: (OAuthProfileHint) -> Unit = {},
    onClearProfileHint: () -> Unit = {},
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
): Job? {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return null
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return null
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return null
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(false)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(false)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    return scope.launch {
        try {
            val credential = credentialManager.getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                onProfileHintReady(googleCred.toProfileHint(isInteractive = false))
                Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(googleCred.idToken, null)
                ).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onClearProfileHint()
            onUnauthenticated()
        }
    }
}

/**
 * Interactive Google OAuth sign-in / automatic account creation trigger.
 * Sends exactly one credential option (`GetSignInWithGoogleOption`) per request
 * so the Credential Manager bottom sheet stays responsive on Android API 36+.
 */
fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onProfileHintReady: (OAuthProfileHint) -> Unit = {},
    onClearProfileHint: () -> Unit = {},
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onAuthCancelled: () -> Unit = {},
): Job? {
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In right now.")
        return null
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration is missing.")
        return null
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    return scope.launch {
        try {
            // Clear any cached credential selection so Android shows all Gmail accounts on the phone.
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Ignoring clearCredentialState before interactive sign-in: ${e.message}")
            }
            val credential = credentialManager.getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                onProfileHintReady(googleCred.toProfileHint(isInteractive = true))
                Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(googleCred.idToken, null)
                ).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected sign-in credential type.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onClearProfileHint()
            onAuthCancelled()
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Credential Manager Google account surfaced; falling back to OAuthProvider(prompt=select_account): ${e.message}", e)
            try {
                if (signInWithGoogleSelectAccountProvider(activity, onProfileHintReady)) {
                    onAuthSuccess()
                } else {
                    onClearProfileHint()
                    onAuthError("No Google account found on this device. Add one in Settings and try again.")
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (fallbackError: FirebaseAuthException) {
                onClearProfileHint()
                if (fallbackError.errorCode == "ERROR_WEB_CONTEXT_CANCELED") {
                    Log.w(TAG, "Google OAuth account picker cancelled by user", fallbackError)
                    onAuthCancelled()
                } else {
                    Log.w(TAG, "Google OAuth account picker failed: ${fallbackError.errorCode}", fallbackError)
                    onAuthError(fallbackError.localizedMessage ?: "No Google account found on this device. Add one in Settings and try again.")
                }
            } catch (fallbackError: Exception) {
                Log.w(TAG, "Google OAuth fallback failed", fallbackError)
                onClearProfileHint()
                onAuthError("No Google account found on this device. Add one in Settings and try again.")
            }
        } catch (e: GoogleIdTokenParsingException) {
            Log.e(TAG, "Failed to parse Google ID token", e)
            onClearProfileHint()
            onAuthError("Could not read your Google profile. Please try again.")
        } catch (e: FirebaseNetworkException) {
            Log.w(TAG, "Network error during Google Sign-In: ${e.message}", e)
            onClearProfileHint()
            onAuthError("Network error. Check your internet connection and try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            onClearProfileHint()
            onAuthError(e.localizedMessage ?: "Sign in failed. Please try again.")
        }
    }
}

/**
 * Firebase OAuthProvider fallback configured with `prompt = select_account`
 * so Google always presents the account chooser even when Credential Manager
 * does not surface local accounts (e.g., on devices without Play Services credentials).
 */
private suspend fun signInWithGoogleSelectAccountProvider(
    activity: Activity,
    onProfileHintReady: (OAuthProfileHint) -> Unit,
): Boolean {
    val provider = OAuthProvider.newBuilder("google.com")
        .addCustomParameter("prompt", "select_account")
        .build()
    val result = Firebase.auth.startActivityForSignInWithProvider(activity, provider).await()
    val user = result.user ?: return false
    onProfileHintReady(
        OAuthProfileHint(
            displayName = user.resolvedExplicitDisplayName(),
            email = user.resolvedEmail(),
            photoUrl = user.resolvedPhotoUrl(),
            isInteractive = true,
        )
    )
    return true
}

fun performSignOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onComplete: () -> Unit = {},
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onComplete()
            }
        }
    }
}
