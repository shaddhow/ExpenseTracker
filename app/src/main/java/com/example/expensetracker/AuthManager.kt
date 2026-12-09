package com.example.expensetracker

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider

/**
 * Handles Google Sign-In and Firebase Authentication.
 */
@Suppress("DEPRECATION")
object AuthManager {

    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    fun currentUser(): FirebaseUser? = auth.currentUser

    fun isSignedIn(): Boolean = auth.currentUser != null

    fun googleClient(context: Context): GoogleSignInClient {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(context.getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        return GoogleSignIn.getClient(context, gso)
    }

    fun signInIntent(activity: Activity): Intent = googleClient(activity).signInIntent

    fun handleSignInResult(
        context: Context,
        data: Intent?,
        onSuccess: (FirebaseUser) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken
            if (idToken.isNullOrEmpty()) {
                onError("Google ID token was empty")
                return
            }

            val credential = GoogleAuthProvider.getCredential(idToken, null)
            auth.signInWithCredential(credential)
                .addOnSuccessListener { result ->
                    val user = result.user
                    if (user != null) {
                        val displayName = user.displayName?.trim().orEmpty()
                        if (displayName.isNotEmpty() && UserManager.getUserName(context).isEmpty()) {
                            UserManager.saveUserName(context, displayName)
                        }
                        onSuccess(user)
                    } else {
                        onError("Sign-in succeeded but user was null")
                    }
                }
                .addOnFailureListener { e ->
                    onError(e.localizedMessage ?: "Firebase sign-in failed")
                }
        } catch (e: ApiException) {
            onError("Google sign-in canceled or failed (${e.statusCode})")
        } catch (e: Exception) {
            onError(e.localizedMessage ?: "Google sign-in failed")
        }
    }

    fun signOut(context: Context, onComplete: () -> Unit) {
        auth.signOut()
        googleClient(context).signOut().addOnCompleteListener {
            onComplete()
        }
    }

    fun deleteAccount(
        context: Context,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val user = auth.currentUser
        if (user == null) {
            onSuccess()
            return
        }
        user.delete()
            .addOnSuccessListener {
                googleClient(context).signOut().addOnCompleteListener {
                    onSuccess()
                }
            }
            .addOnFailureListener { e ->
                val msg = if (e is FirebaseAuthRecentLoginRequiredException) {
                    "For security, please log out and sign in again before deleting your account."
                } else {
                    e.localizedMessage ?: "Could not delete account"
                }
                onError(msg)
            }
    }
}
