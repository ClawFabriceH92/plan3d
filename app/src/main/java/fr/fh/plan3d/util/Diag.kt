package fr.fh.plan3d.util

import android.util.Log

/** Journal léger partagé (logcat + derniers événements en mémoire). */
object Diag {
    private const val TAG = "Plan3D"
    private val derniers = ArrayDeque<String>()

    fun record(ou: String, message: String) {
        val ligne = "[$ou] $message"
        Log.i(TAG, ligne)
        synchronized(derniers) {
            derniers.addLast(ligne)
            while (derniers.size > 200) derniers.removeFirst()
        }
    }

    fun record(ou: String, t: Throwable) {
        record(ou, "${t.javaClass.simpleName}: ${t.message}")
    }

    fun lignes(): List<String> = synchronized(derniers) { derniers.toList() }
}
