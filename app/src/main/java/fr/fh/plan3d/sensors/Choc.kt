package fr.fh.plan3d.sensors

import fr.fh.plan3d.model.V3
import kotlin.math.sqrt

/**
 * Détection de choc sur l'accélérateur linéaire Android (gravité retirée, EF-113).
 */
object ChocDetector {

    /** Vrai si la norme de l'accélération linéaire dépasse strictement [seuilMS2] (4 m/s² par défaut). */
    fun estChoc(accelLineaire: V3, seuilMS2: Double = 4.0): Boolean {
        val a = accelLineaire
        if (!a.x.isFinite() || !a.y.isFinite() || !a.z.isFinite()) return false
        val norme = sqrt(a.x * a.x + a.y * a.y + a.z * a.z)
        return norme > seuilMS2
    }
}
