package fr.fh.plan3d.sensors

import kotlin.math.abs
import kotlin.math.pow

/**
 * Détection expérimentale de changement d'étage par le baromètre (EF-190 à EF-194).
 * Seules des différences relatives de pression à court terme sont utilisées.
 */
object BarometreNiveaux {

    /** Une mesure de pression et son horodatage (ms). */
    data class Mesure(val pressionHpa: Double, val horodatageMs: Long)

    /** Au-delà de ce délai entre deux mesures, aucune proposition n'est faite (EF-193). */
    const val DELAI_MAX_MS: Long = 10 * 60_000L

    /** Pression de référence au niveau de la mer (hPa). */
    private const val PRESSION_REF_HPA = 1013.25

    /** Exposant de la formule barométrique standard (1 / 5,255). */
    private const val EXPOSANT = 1.0 / 5.255

    /** Seuil de différence d'altitude en dessous duquel on considère le même niveau (m). */
    private const val SEUIL_MEME_NIVEAU_M = 1.0

    /**
     * Altitude relative entre deux pressions, en mètres, par la formule barométrique
     * standard : h = 44330 * (1 - (p / p0) ^ (1/5,255)).
     *
     * Retourne altitude(p2) - altitude(p1) : résultat positif si p2 est plus faible que p1,
     * c'est-à-dire si le point 2 est plus haut que le point 1. À 1013,25 hPa, une baisse
     * de 1 hPa correspond à environ +8,3 m.
     */
    fun hauteurRelativeM(p1: Double, p2: Double): Double {
        if (!p1.isFinite() || !p2.isFinite() || p1 <= 0.0 || p2 <= 0.0) return 0.0
        val h1 = 44330.0 * (1.0 - (p1 / PRESSION_REF_HPA).pow(EXPOSANT))
        val h2 = 44330.0 * (1.0 - (p2 / PRESSION_REF_HPA).pow(EXPOSANT))
        return h2 - h1
    }

    /**
     * Propose un niveau à partir de la mesure précédente et de la mesure courante :
     *  - null si les mesures sont séparées de plus de [DELAI_MAX_MS] (10 minutes) ;
     *  - "meme_niveau" si la différence d'altitude est inférieure à 1,0 m en valeur absolue ;
     *  - "au_dessus" si le point courant est plus haut ;
     *  - "en_dessous" s'il est plus bas.
     *
     * [hauteurEtageM] (2,7 m par défaut) est conservé pour la calibration et une future
     * estimation du nombre de niveaux ; la proposition courante reste binaire au-dessus /
     * en dessous comme prévu par EF-192.
     */
    fun proposer(precedente: Mesure, courante: Mesure, hauteurEtageM: Double = 2.7): String? {
        val deltaTemps = abs(courante.horodatageMs - precedente.horodatageMs)
        if (deltaTemps > DELAI_MAX_MS) return null
        val dh = hauteurRelativeM(precedente.pressionHpa, courante.pressionHpa)
        if (abs(dh) < SEUIL_MEME_NIVEAU_M) return "meme_niveau"
        return if (dh > 0.0) "au_dessus" else "en_dessous"
    }
}
