package com.hxh.besafe.data.remote

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.hxh.besafe.data.model.AuthUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

class AuthRepository(
    private val context: Context,
    private val demoBackend: LocalDemoBackend,
) {
    private val _user = MutableStateFlow<AuthUser?>(null)
    val currentUser: StateFlow<AuthUser?> = _user.asStateFlow()

    val isFirebaseConfigured: Boolean
        get() = FirebaseAvailability.isAvailable(context)

    init {
        refreshUser()
    }

    fun refreshUser() {
        if (isFirebaseConfigured) {
            val fb = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
            _user.value = fb?.let {
                AuthUser(
                    uid = it.uid,
                    email = it.email.orEmpty(),
                    displayName = it.displayName?.takeIf { n -> n.isNotBlank() } ?: it.email?.substringBefore("@").orEmpty(),
                )
            }
        } else {
            _user.value = demoBackend.currentUser.value
        }
    }

    suspend fun signIn(email: String, password: String): Result<AuthUser> = runCatching {
        if (!isFirebaseConfigured) {
            val u = demoBackend.signInDemo(email.substringBefore("@").replaceFirstChar { it.uppercase() })
            _user.value = u
            return@runCatching u
        }
        val auth = FirebaseAuth.getInstance()
        val result = auth.signInWithEmailAndPassword(email.trim(), password).await()
        val fb = result.user ?: error("Sign-in succeeded but user is null")
        val appUser = AuthUser(
            uid = fb.uid,
            email = fb.email.orEmpty(),
            displayName = fb.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore("@"),
        )
        _user.value = appUser
        upsertUserDoc(appUser)
        appUser
    }

    suspend fun signUp(displayName: String, email: String, password: String): Result<AuthUser> = runCatching {
        if (!isFirebaseConfigured) {
            val u = demoBackend.signInDemo(displayName)
            _user.value = u
            return@runCatching u
        }
        val auth = FirebaseAuth.getInstance()
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val fb = result.user ?: error("Sign-up succeeded but user is null")
        runCatching {
            fb.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(displayName.trim()).build()).await()
        }
        val appUser = AuthUser(
            uid = fb.uid,
            email = fb.email.orEmpty(),
            displayName = displayName.trim().ifEmpty { email.substringBefore("@") },
        )
        _user.value = appUser
        upsertUserDoc(appUser, includeCreatedAt = true)
        appUser
    }

    fun continueInDemoMode(displayName: String = "Ayesha"): AuthUser {
        val u = demoBackend.signInDemo(displayName)
        _user.value = u
        return u
    }

    fun signOut() {
        if (isFirebaseConfigured) {
            runCatching { FirebaseAuth.getInstance().signOut() }
        }
        demoBackend.signOutDemo()
        _user.value = null
    }

    suspend fun getIdToken(forceRefresh: Boolean = false): String? {
        if (!isFirebaseConfigured) return null
        return runCatching {
            FirebaseAuth.getInstance().currentUser?.getIdToken(forceRefresh)?.await()?.token
        }.getOrNull()
    }

    suspend fun uploadFcmToken(token: String? = null) {
        if (!isFirebaseConfigured) return
        val uid = _user.value?.uid ?: return
        val resolvedToken = token ?: runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
            ?: return
        runCatching {
            FirebaseFirestore.getInstance()
                .collection("users")
                .document(uid)
                .set(mapOf("fcmToken" to resolvedToken), SetOptions.merge())
        }
    }

    private suspend fun upsertUserDoc(user: AuthUser, includeCreatedAt: Boolean = false) {
        if (!isFirebaseConfigured) return
        val token = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
        val map = mutableMapOf<String, Any>(
            "displayName" to user.displayName,
        )
        if (!token.isNullOrBlank()) map["fcmToken"] = token
        if (includeCreatedAt) map["createdAt"] = FieldValue.serverTimestamp()
        runCatching {
            FirebaseFirestore.getInstance()
                .collection("users")
                .document(user.uid)
                .set(map, SetOptions.merge())
        }
    }
}
