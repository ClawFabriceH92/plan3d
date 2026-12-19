package fr.fh.plan3d.sensors

import fr.fh.plan3d.model.NordInfo
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Calcul de l'orientation du plan vers le nord magnétique à partir des mesures de boussole
 * (EF-115, EF-116).
 *
 * Les angles sont en degrés, ramenés dans [0, 360).
 */
object NordCalculator {

    /**
     * Une mesure de boussole dans la pièce.
     *
     * @property capMagnDeg cap magnétique du téléphone (degrés)
     * @property normeChampUt norme du champ magnétique mesuré (microteslas)
     * @property precisionFaible vrai si Android signale une précision faible ou non fiable
     * @property positionX position de la prise de mesure dans la pièce (m)
     * @property positionY position de la prise de mesure dans la pièce (m)
     */
    data class Mesure(
        val capMagnDeg: Double,
        val normeChampUt: Double,
        val precisionFaible: Boolean = false,
        val positionX: Double = 0.0,
        val positionY: Double = 0.0
    )

    /** Médiane d'une liste de valeurs (0,0 si la liste est vide). */
    fun mediane(valeurs: List<Double>): Double {
        if (valeurs.isEmpty()) return 0.0
        val triees = valeurs.sorted()
        val n = triees.size
        return if (n % 2 == 1) triees[n / 2]
        else (triees[n / 2 - 1] + triees[n / 2]) / 2.0
    }

    private fun normaliser(angleDeg: Double): Double {
        if (!angleDeg.isFinite()) return 0.0
        var a = angleDeg % 360.0
        if (a < 0.0) a += 360.0
        if (a >= 360.0 || a == -0.0) a = 0.0
        return a
    }

    /** Moyenne circulaire d'angles en degrés, résultat dans [0, 360). 0,0 si liste vide. */
    fun moyenneCirculaire(anglesDeg: List<Double>): Double {
        if (anglesDeg.isEmpty()) return 0.0
        val valides = anglesDeg.filter { it.isFinite() }
        if (valides.isEmpty()) return 0.0
        var sommeSin = 0.0
        var sommeCos = 0.0
        for (a in valides) {
            val r = Math.toRadians(a)
            sommeSin += sin(r)
            sommeCos += cos(r)
        }
        val moyenne = Math.toDegrees(atan2(sommeSin, sommeCos))
        return normaliser(moyenne)
    }

    /**
     * Écart-type circulaire en degrés : sqrt(-2 ln R) où R est la longueur du vecteur
     * résultant moyen (définition standard). Borné à 180° lorsque R est nul (angles
     * uniformément répartis dans le cercle). Retourne 0,0 pour une liste vide.
     */
    fun ecartTypeCirculaire(anglesDeg: List<Double>): Double {
        val valides = anglesDeg.filter { it.isFinite() }
        val n = valides.size
        if (n == 0) return 0.0
        var sommeSin = 0.0
        var sommeCos = 0.0
        for (a in valides) {
            val r = Math.toRadians(a)
            sommeSin += sin(r)
            sommeCos += cos(r)
        }
        val r = sqrt(sommeSin * sommeSin + sommeCos * sommeCos) / n
        if (r >= 1.0 - 1e-12) return 0.0
        if (r <= 1e-12) return 180.0
        val ecartRad = sqrt(-2.0 * ln(r))
        val deg = Math.toDegrees(ecartRad)
        return if (deg.isFinite()) deg.coerceAtMost(180.0) else 180.0
    }

    /**
     * Calcule l'information nord à partir d'une liste de mesures (EF-116) :
     *  - rejet des mesures marquées [Mesure.precisionFaible] ;
     *  - rejet des mesures dont la norme du champ s'écarte de plus de 15 % de la médiane
     *    des normes de la pièce ;
     *  - moyenne circulaire et écart-type circulaire des mesures restantes ;
     *  - statut « fiable » si au moins 3 mesures valides et dispersion <= [dispersionMaxDeg],
     *    « approximatif » si au moins 3 mesures mais dispersion supérieure,
     *    « indisponible » si moins de 3 mesures valides.
     */
    fun calculer(mesures: List<Mesure>, dispersionMaxDeg: Double = 10.0): NordInfo {
        if (mesures.isEmpty()) {
            return NordInfo(
                reference = "magnetique",
                angleAxeXDeg = 0.0,
                dispersionDeg = 0.0,
                mesuresValides = 0,
                statut = "indisponible",
                declinaisonDeg = null
            )
        }

        val normes = mesures.map { it.normeChampUt }
        val medianeNorme = mediane(normes)
        val tolerance = abs(medianeNorme) * 0.15

        val valides = mesures.filter { m ->
            !m.precisionFaible && m.normeChampUt.isFinite() && medianeNorme > 0.0 &&
                abs(m.normeChampUt - medianeNorme) <= tolerance + 1e-12
        }

        val angles = valides.map { it.capMagnDeg }
        val moyenne = moyenneCirculaire(angles)
        val dispersion = ecartTypeCirculaire(angles)
        val statut = when {
            valides.size < 3 -> "indisponible"
            dispersion <= dispersionMaxDeg -> "fiable"
            else -> "approximatif"
        }

        return NordInfo(
            reference = "magnetique",
            angleAxeXDeg = moyenne,
            dispersionDeg = dispersion,
            mesuresValides = valides.size,
            statut = statut,
            declinaisonDeg = null
        )
    }
}
