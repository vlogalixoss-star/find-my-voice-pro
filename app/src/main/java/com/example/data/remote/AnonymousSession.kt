package com.example.data.remote

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The app has no login screen and is open to everyone.
 *
 * Remote recovery only needs a Firebase identity to scope the cloud records, so a private session
 * is opened silently in the background:
 *  1) anonymous sign-in (needs the "Anonymous" provider enabled in Firebase), and if that is refused
 *  2) a silent email/password account with random credentials kept only on this device.
 * Nothing is ever asked from the person. The last error is exposed so it can be shown on screen.
 */
object AnonymousSession {
    private const val TAG = "AnonymousSession"
    private const val PREFS = "fmv_silent_session"
    private const val KEY_EMAIL = "email"
    private const val KEY_PASSWORD = "password"
    private const val RETRY_COOLDOWN_MS = 15_000L

    private val inFlight = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var nextAllowedMs = 0L

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** [force] = true is used by the Retry button and ignores the automatic retry cooldown. */
    fun ensureSignedIn(force: Boolean = false) {
        try {
            val auth = Firebase.auth
            if (auth.currentUser != null) {
                _lastError.value = null
                return
            }
            if (!force && System.currentTimeMillis() < nextAllowedMs) return
            if (!inFlight.compareAndSet(false, true)) return

            auth.signInAnonymously().addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    inFlight.set(false)
                    _lastError.value = null
                } else {
                    val anonError = describe(task.exception)
                    Log.w(TAG, "Anonymous sign-in failed: $anonError")
                    signInWithSilentAccount(auth, anonError)
                }
            }
        } catch (e: Exception) {
            inFlight.set(false)
            _lastError.value = describe(e)
            Log.w(TAG, "Firebase unavailable", e)
        }
    }

    private fun signInWithSilentAccount(auth: FirebaseAuth, anonError: String) {
        val ctx = appContext
        if (ctx == null) {
            inFlight.set(false)
            nextAllowedMs = System.currentTimeMillis() + RETRY_COOLDOWN_MS
            _lastError.value = anonError
            return
        }

        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val storedEmail = prefs.getString(KEY_EMAIL, null)
        val storedPassword = prefs.getString(KEY_PASSWORD, null)
        val isNew = storedEmail == null || storedPassword == null
        val email: String
        val password: String
        if (storedEmail != null && storedPassword != null) {
            email = storedEmail
            password = storedPassword
        } else {
            email = "u" + UUID.randomUUID().toString().replace("-", "") + "@findmyvoice.invalid"
            password = UUID.randomUUID().toString() + UUID.randomUUID().toString()
            prefs.edit().putString(KEY_EMAIL, email).putString(KEY_PASSWORD, password).apply()
        }

        val task = if (isNew) {
            auth.createUserWithEmailAndPassword(email, password)
        } else {
            auth.signInWithEmailAndPassword(email, password)
        }
        task.addOnCompleteListener { t ->
            inFlight.set(false)
            if (t.isSuccessful) {
                _lastError.value = null
            } else {
                val ex = t.exception
                val emailError = describe(ex)
                Log.w(TAG, "Silent account failed: $emailError")
                if (isNew || ex is FirebaseAuthInvalidUserException || ex is FirebaseAuthInvalidCredentialsException) {
                    prefs.edit().clear().apply()
                }
                nextAllowedMs = System.currentTimeMillis() + RETRY_COOLDOWN_MS
                _lastError.value = "Anonymous: $anonError\nEmail: $emailError"
            }
        }
    }

    private fun describe(e: Exception?): String {
        if (e == null) return "UNKNOWN"
        val code = if (e is FirebaseAuthException) e.errorCode else e.javaClass.simpleName
        val msg = (e.message ?: "").replace('\n', ' ')
        val short = if (msg.length > 140) msg.substring(0, 140) + "..." else msg
        return "$code: $short"
    }
}
