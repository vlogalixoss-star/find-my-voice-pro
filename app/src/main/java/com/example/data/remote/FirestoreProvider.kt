package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Chooses which Cloud Firestore database the app talks to.
 *
 * The project config names a dedicated database (firestore_database_id). If that database does not
 * exist in the Firebase project (the usual reason for "client is offline"), the standard "(default)"
 * database is used instead as soon as it is reachable. The choice is checked in the background and
 * remembered, so nothing has to be changed by hand in the app.
 */
object FirestoreProvider {
    private const val TAG = "FirestoreProvider"
    private const val PREFS = "fmv_firestore"
    private const val KEY_USE_DEFAULT = "use_default_db"

    private val probing = AtomicBoolean(false)

    @Volatile
    private var useDefault: Boolean? = null

    fun instance(context: Context): FirebaseFirestore {
        val app = context.applicationContext
        val useDefaultDb = useDefault ?: app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_USE_DEFAULT, false)
            .also { useDefault = it }
        return if (useDefaultDb) {
            FirebaseFirestore.getInstance()
        } else {
            FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
        }
    }

    /** Checks in the background which database answers and remembers it for the next calls. */
    fun probeAndSelect(context: Context) {
        val app = context.applicationContext
        if (!probing.compareAndSet(false, true)) return
        try {
            val named = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
            probe(named) { namedReachable ->
                if (namedReachable) {
                    remember(app, false)
                    probing.set(false)
                } else {
                    probe(FirebaseFirestore.getInstance()) { defaultReachable ->
                        if (defaultReachable) remember(app, true)
                        probing.set(false)
                    }
                }
            }
        } catch (e: Exception) {
            probing.set(false)
            Log.w(TAG, "Database probe failed", e)
        }
    }

    private fun remember(app: Context, defaultDb: Boolean) {
        useDefault = defaultDb
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_USE_DEFAULT, defaultDb)
            .apply()
        Log.i(TAG, if (defaultDb) "Using the (default) database" else "Using the named database")
    }

    /**
     * A database counts as reachable when the server answers at all. Even a "permission denied"
     * answer proves the database exists (the rules refuse this probe document on purpose).
     */
    private fun probe(firestore: FirebaseFirestore, onResult: (Boolean) -> Unit) {
        firestore.collection("recovery_links").document("healthcheck").get(Source.SERVER)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    onResult(true)
                } else {
                    val e = task.exception
                    val reachable = e is FirebaseFirestoreException &&
                        e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                    onResult(reachable)
                }
            }
    }
}
