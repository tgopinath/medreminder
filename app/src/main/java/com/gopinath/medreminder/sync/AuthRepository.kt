package com.gopinath.medreminder.sync

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.FirebaseNetworkException
import com.gopinath.medreminder.BuildConfig
import com.gopinath.medreminder.data.prefs.AuthMode
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.UserSession
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

class AuthException(message: String) : Exception(message)

@Singleton
class AuthRepository @Inject constructor(
    private val firebase: FirebaseGateway,
    private val session: UserSession,
    private val settings: SettingsRepository,
) {
    val isCloudAvailable: Boolean get() = firebase.isConfigured
    val isSignedIn: Boolean get() = firebase.uid != null
    val isGoogleAvailable: Boolean get() = firebase.isConfigured && BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    suspend fun continueAsGuest(name: String) {
        session.current()
        if (name.isNotBlank()) session.updateProfile(name, null, null)
        settings.setAuthMode(AuthMode.GUEST)
    }

    suspend fun signInWithEmail(email: String, password: String) = guard {
        val auth = firebase.auth() ?: throw AuthException(FirebaseGateway.NOT_CONFIGURED)
        val user = auth.signInWithEmailAndPassword(email.trim(), password).await().user ?: throw AuthException("Sign-in failed. Please try again.")
        onSignedIn(user.uid, user.displayName, user.email)
    }

    suspend fun createAccount(name: String, email: String, password: String) = guard {
        val auth = firebase.auth() ?: throw AuthException(FirebaseGateway.NOT_CONFIGURED)
        val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user ?: throw AuthException("Couldn't create the account.")
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
        onSignedIn(user.uid, name.trim(), user.email)
    }

    suspend fun sendPasswordReset(email: String) = guard {
        val auth = firebase.auth() ?: throw AuthException(FirebaseGateway.NOT_CONFIGURED)
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    /** Google sign-in via Credential Manager; [activityContext] must be an Activity. */
    suspend fun signInWithGoogle(activityContext: Context) = guard {
        val auth = firebase.auth() ?: throw AuthException(FirebaseGateway.NOT_CONFIGURED)
        if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) throw AuthException("Google sign-in needs a web client id in this build. Use email or continue as guest.")
        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .setAutoSelectEnabled(false)
            .build()
        val response = try {
            CredentialManager.create(activityContext).getCredential(activityContext, GetCredentialRequest.Builder().addCredentialOption(option).build())
        } catch (e: GetCredentialCancellationException) { throw AuthException("Google sign-in was cancelled.") }
        catch (e: NoCredentialException) { throw AuthException("No Google account found on this device.") }
        val cred = response.credential
        if (cred !is CustomCredential || cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) throw AuthException("Unsupported credential.")
        val google = GoogleIdTokenCredential.createFrom(cred.data)
        val user = auth.signInWithCredential(GoogleAuthProvider.getCredential(google.idToken, null)).await().user ?: throw AuthException("Google sign-in failed.")
        onSignedIn(user.uid, user.displayName ?: google.displayName, user.email)
    }

    suspend fun signOut() {
        firebase.auth()?.signOut()
        settings.setAuthMode(AuthMode.GUEST)
    }

    suspend fun deleteCloudAccount() = guard {
        val user = firebase.auth()?.currentUser ?: return@guard
        user.delete().await()
    }

    private suspend fun onSignedIn(uid: String, name: String?, email: String?) {
        session.adoptAccount(uid, name, email)
        settings.setAuthMode(AuthMode.ACCOUNT)
    }

    private suspend fun <T> guard(block: suspend () -> T): T = try { block() } catch (e: AuthException) { throw e } catch (e: Exception) {
        throw AuthException(
            when (e) {
                is FirebaseNetworkException -> "You're offline. Check your connection and try again."
                is FirebaseAuthWeakPasswordException -> "Choose a stronger password (at least 6 characters)."
                is FirebaseAuthUserCollisionException -> "An account with this email already exists. Try signing in."
                is FirebaseAuthInvalidUserException -> "No account found for this email."
                is FirebaseAuthInvalidCredentialsException -> "Email or password is incorrect."
                is com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException -> "For security, sign in again before deleting your account."
                else -> e.message ?: "Something went wrong. Please try again."
            },
        )
    }
}
