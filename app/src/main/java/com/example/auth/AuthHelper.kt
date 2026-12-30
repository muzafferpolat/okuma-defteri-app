package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import com.example.R
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "Auth"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun createGoogleSignInClient(context: Context): GoogleSignInClient {
    val clientId = context.getString(R.string.default_web_client_id)
    val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestIdToken(clientId)
        .requestEmail()
        .build()
    return GoogleSignIn.getClient(context, gso)
}

fun launchLegacyGoogleSignIn(
    context: Context,
    launcher: ActivityResultLauncher<Intent>,
    onError: (String) -> Unit
) {
    try {
        val client = createGoogleSignInClient(context)
        client.signOut().addOnCompleteListener {
            launcher.launch(client.signInIntent)
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to launch GoogleSignInClient", e)
        onError(e.localizedMessage ?: e.message ?: context.getString(R.string.auth_failed))
    }
}

fun handleLegacyGoogleSignInResult(
    context: Context,
    data: Intent?,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onAuthCancelled: () -> Unit
) {
    val task: Task<GoogleSignInAccount> = GoogleSignIn.getSignedInAccountFromIntent(data)
    scope.launch {
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken
            if (idToken.isNullOrBlank()) {
                onAuthError("Google ID token alınamadı.")
                return@launch
            }
            Firebase.auth
                .signInWithCredential(GoogleAuthProvider.getCredential(idToken, null))
                .await()
            onAuthSuccess()
        } catch (e: ApiException) {
            Log.w(TAG, "Legacy Google Sign-In ApiException: status=${e.statusCode}", e)
            if (e.statusCode == 12501 || e.statusCode == 12502) {
                onAuthCancelled()
            } else {
                onAuthError("Google giriş hatası [${e.statusCode}]: ${e.message ?: "detay yok"}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Legacy Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: e.message ?: context.getString(R.string.auth_failed))
        }
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    onUnauthenticated()
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onAuthCancelled: () -> Unit
) {
    onAuthError("Giriş ekranı eski GoogleSignInClient akışına bağlanmalı.")
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (_: Exception) {
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
