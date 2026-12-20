package fr.fh.plan3d.ui

import fr.fh.plan3d.capture.ArSnapshot
import fr.fh.plan3d.guidance.CoverageMap
import fr.fh.plan3d.guidance.GuidanceMessage
import fr.fh.plan3d.guidance.EtatTroncon
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.V3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Sens de la flèche à superposer à l'image caméra. */
enum class SensFleche { AVANT, ARRIERE, GAUCHE, DROITE, HAUT, BAS, TOURNE_GAUCHE, TOURNE_DROITE, DEMI_TOUR, AUCUNE }

/**
 * Consigne directionnelle affichée en superposition de la caméra.
 *
 * @property texte phrase courte (un seul verbe d'action)
 * @property sens direction de la flèche à dessiner
 * @property distanceM distance au sol jusqu'à la cible
 * @property cible point au sol visé (repère de la pièce)
 * @property code code technique stable
 */
data class Consigne(
    val texte: String,
    val sens: SensFleche,
    val distanceM: Double,
    val cible: Pt? = null,
    val code: String = ""
)

/**
 * Calcule la consigne directionnelle vers la prochaine zone à filmer.
 *
 * Règles : d'abord le prochain tronçon de mur non validé ; quand tout est couvert
 * (ou quand il n'y a pas de carte), le point de départ pour boucler. Les angles sont
 * comptés positifs vers la droite de l'utilisateur (repère caméra ARCore).
 */
object Consignes {

    const val DIST_ARRIVEE_M = 0.9
    const val DIST_PROCHER_M = 1.4
    const val ANGLE_VISEE_DEG = 25.0
    const val ANGLE_DEMI_TOUR_DEG = 110.0
    const val PROGRESSION_CIBLE = 0.85

    /** Cible au sol et libellé de la zone, ou null si l'utilisateur doit d'abord relever des angles. */
    fun cible(
        snapshot: ArSnapshot,
        coins: List<Pt>,
        couverture: CoverageMap?,
        aFaitPleinTour: Boolean
    ): Pair<Pt, String>? {
        if (coins.size < 3) return null
        val pos = V3(snapshot.position.x, 0.0, snapshot.position.z)
        if (couverture != null && couverture.progression() < PROGRESSION_CIBLE) {
            val troncon = couverture.prochainTroncon(pos)
            if (troncon != null) {
                val mur = mursDepuisCoins(coins).firstOrNull { it.id == troncon.murId }
                if (mur != null) {
                    val p = mur.pointA((troncon.debutM + troncon.finM) / 2.0)
                    return p to "Zone à filmer"
                }
            }
        }
        if (!aFaitPleinTour && coins.isNotEmpty()) {
            return coins.first() to "Revenez au point de départ"
        }
        return null
    }

    fun calculer(
        snapshot: ArSnapshot,
        coins: List<Pt>,
        couverture: CoverageMap?,
        aFaitPleinTour: Boolean
    ): Consigne? {
        if (!snapshot.trackingOk) return null
        val (cible, quoi) = cible(snapshot, coins, couverture, aFaitPleinTour) ?: return null
        return vers(snapshot, cible, quoi)
    }

    /** Consigne pour rejoindre [cible] (point au sol du repère de la pièce). */
    fun vers(snapshot: ArSnapshot, cible: Pt, quoi: String): Consigne {
        val dx = cible.x - snapshot.position.x
        val dz = cible.y - snapshot.position.z
        val dist = hypot(dx, dz)
        val retourDepart = quoi.contains("départ", ignoreCase = true)

        if (dist < DIST_ARRIVEE_M) {
            return if (retourDepart) {
                Consigne("Point de départ atteint", SensFleche.AUCUNE, dist, cible, "ARRIVE")
            } else {
                Consigne("Zone atteinte : visez le mur et balayez", SensFleche.AUCUNE, dist, cible, "ARRIVE")
            }
        }

        val fx = snapshot.forward.x
        val fz = snapshot.forward.z
        val rx = snapshot.right.x
        val rz = snapshot.right.z
        val avant = dx * fx + dz * fz
        val lateral = dx * rx + dz * rz
        val angle = Math.toDegrees(atan2(lateral, avant))

        val metres = String.format(java.util.Locale.FRANCE, "%.1f m", dist)

        if (abs(angle) > ANGLE_DEMI_TOUR_DEG) {
            return Consigne(
                if (retourDepart) "Retournez-vous, le départ est derrière" else "Retournez-vous",
                SensFleche.DEMI_TOUR, dist, cible, "RETOURNEZ_VOUS"
            )
        }
        if (angle > ANGLE_VISEE_DEG) {
            return Consigne(
                if (retourDepart) "Tournez à droite vers le départ" else "Tournez à droite · $metres",
                SensFleche.TOURNE_DROITE, dist, cible, "TOURNEZ_DROITE"
            )
        }
        if (angle < -ANGLE_VISEE_DEG) {
            return Consigne(
                if (retourDepart) "Tournez à gauche vers le départ" else "Tournez à gauche · $metres",
                SensFleche.TOURNE_GAUCHE, dist, cible, "TOURNEZ_GAUCHE"
            )
        }
        if (snapshot.inclinaisonDeg < -35.0) {
            return Consigne("Relevez le téléphone", SensFleche.HAUT, dist, cible, "VISEZ_HAUT")
        }
        if (dist > DIST_PROCHER_M) {
            return Consigne(
                if (retourDepart) "Revenez au point de départ · $metres" else "Avancez · $metres",
                SensFleche.AVANT, dist, cible, "AVANCEZ"
            )
        }
        return Consigne(
            if (retourDepart) "Point de départ tout proche" else "Approchez-vous encore un peu",
            SensFleche.AVANT, dist, cible, "APPROCHEZ"
        )
    }

    /**
     * Consigne de repli quand aucune cible géométrique n'existe encore (moins de 3 angles
     * relevés) ou que le suivi est mauvais : on s'appuie sur le message du moteur de guidage
     * et sur la profondeur pour indiquer une direction utile.
     */
    fun repli(snapshot: ArSnapshot, message: GuidanceMessage?): Consigne? {
        if (!snapshot.trackingOk) return null
        when (message?.code) {
            "G-08" -> return Consigne("Reculez d'un pas", SensFleche.ARRIERE, 0.0, null, "G-08")
            "G-10" -> return Consigne("Avancez vers le mur", SensFleche.AVANT, 0.0, null, "G-10")
            "G-14" -> return Consigne("Visez plus bas, jusqu'au sol", SensFleche.BAS, 0.0, null, "G-14")
            "G-15" -> return Consigne("Visez plus haut, jusqu'au plafond", SensFleche.HAUT, 0.0, null, "G-15")
            "G-23" -> return Consigne("Relevez le téléphone vers les murs", SensFleche.HAUT, 0.0, null, "G-23")
            "G-16" -> return Consigne("Filmez cet angle", SensFleche.AVANT, 0.0, null, "G-16")
        }
        if (snapshot.depth.valide) {
            if (snapshot.depth.distanceMedianeM < 0.5) {
                return Consigne("Reculez d'un pas", SensFleche.ARRIERE, snapshot.depth.distanceMedianeM, null, "PROCHE")
            }
            if (snapshot.depth.distanceMedianeM > 5.0) {
                return Consigne("Avancez vers le mur", SensFleche.AVANT, snapshot.depth.distanceMedianeM, null, "LOIN")
            }
        }
        if (snapshot.inclinaisonDeg < -35.0) {
            return Consigne("Relevez le téléphone", SensFleche.HAUT, 0.0, null, "INCLINE")
        }
        return Consigne("Avancez vers le coin suivant, puis « Relever un angle »", SensFleche.AVANT, 0.0, null, "INIT")
    }

    /** Vrai si un tronçon au moins n'est pas validé (utile au calcul de progression). */
    fun resteAFilmer(couverture: CoverageMap): Boolean = couverture.progression() < PROGRESSION_CIBLE ||
        couverture.troncons().any { it.etat != EtatTroncon.VALIDE }
}
