package fr.fh.plan3d.sensors

import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Inclinaison du téléphone sous l'horizontale, calculée à partir du vecteur gravité
 * Android (capteur TYPE_GRAVITY / accéléromètre au repos : écran vers le haut donne
 * gz ~ +9,81 m/s²).
 *
 * Convention documentée et testée :
 *  - 0°   : téléphone vertical (écran face à l'utilisateur, haut du téléphone vers le ciel) ;
 *  - -90° : téléphone pointé vers le sol (écran vers le haut, caméra vers le sol) ;
 *  - +90° : téléphone pointé vers le plafond (écran vers le bas).
 *
 * Formule : angle = -atan2(gz, hypot(gx, gy)), en degrés. Le roulis (gx) n'influence
 * donc pas la mesure de tangage.
 */
object Inclinaison {

    fun angleSousHorizonDeg(gx: Double, gy: Double, gz: Double): Double {
        if (!gx.isFinite() || !gy.isFinite() || !gz.isFinite()) return 0.0
        if (hypot(gx, gy) == 0.0 && gz == 0.0) return 0.0
        val angle = Math.toDegrees(atan2(-gz, hypot(gx, gy)))
        return if (angle == 0.0) 0.0 else angle
    }
}
