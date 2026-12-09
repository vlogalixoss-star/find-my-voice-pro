package com.example.data.remote

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The app has no login screen anymore and is open to everyone.
 *
 * Remote recovery only needs a Firebase identity to scope the cloud records, so a private
 * anonymous session is opened silently in the background. Nothing is ever asked from the person.
 */
object AnonymousSession {
    private const val TAG = "AnonymousSession"
    private val inFlight = AtomicBoolean(false)

    fun ensureSignedIn() {
        try {
            val auth = Firebase.auth
            if (auth.currentUser != null) return
            if (!inFlight.compareAndSet(false, true)) return
            auth.signInAnonymously().addOnCompleteListener { task ->
                inFlight.set(false)
                if (!task.isSuccessful) Log.w(TAG, "Anonymous sign-in failed", task.exception)
            }
        } catch (e: Exception) {
            inFlight.set(false)
            Log.w(TAG, "Firebase unavailable", e)
        }
    }
}
