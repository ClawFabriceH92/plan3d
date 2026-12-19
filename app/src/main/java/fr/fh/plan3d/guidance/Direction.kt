package fr.fh.plan3d.guidance

import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.V3
import fr.fh.plan3d.model.Wall
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Pose de la caméra dans le repère de la pièce.
 * Convention ARCore / OpenGL : la caméra regarde vers -Z dans SON repère, +X à droite,
 * +Y en haut. Ici [forward], [up] et [right] sont les axes du repère caméra exprimés
 * dans le repère de la pièce (vecteurs unitaires).
 */
data class CamPose(
    val position: V3,
    val forward: V3,
    val up: V3,
    val right: V3
)

/**
 * Consigne de direction à afficher (EF-10, EF-11).
 *
 * @property texte texte français contenant une seule action
 * @property distanceM distance restante entre la caméra et la position recommandée (mètres)
 * @property rotationDeg angle à corriger en degrés (positif vers la droite ou le haut selon l'action)
 * @property code code technique stable de la consigne
 */
data class DirectionIndic(
    val texte: String,
    val distanceM: Double,
    val rotationDeg: Double,
    val code: String
)

/**
 * Calcul de la direction à indiquer à l'utilisateur (EF-08 à EF-11).
 * Les angles sont en degrés, les distances en mètres.
 */
object DirectionCalcul {

    /** Seuil de translation pour annoncer une composante (EF-11). */
    private const val SEUIL_TRANSLATION_M = 0.3

    /** Seuil de rotation pour annoncer une composante (EF-11). */
    private const val SEUIL_ROTATION_DEG = 15.0

    /** Au-delà de cet angle entre la visée et la cible, l'utilisateur doit se retourner. */
    private const val SEUIL_DEMI_TOUR_DEG = 120.0

    private fun dot(a: V3, b: V3): Double = a.x * b.x + a.y * b.y + a.z * b.z

    private fun sub(a: V3, b: V3): V3 = V3(a.x - b.x, a.y - b.y, a.z - b.z)

    private fun norme(a: V3): Double = sqrt(dot(a, a))

    private fun angleDeg(u: V3, v: V3): Double {
        val nu = norme(u)
        val nv = norme(v)
        if (nu < 1e-9 || nv < 1e-9) return 0.0
        val c = (dot(u, v) / (nu * nv)).coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(c))
    }

    /**
     * Calcule la consigne pour rejoindre [positionRecommandee] et viser [cible].
     *
     * 1. Si la cible est à plus de 120° de l'axe de visée : « Retournez-vous ».
     * 2. Sinon, si la position recommandée s'écarte de plus de 0,3 m en translation
     *    (composante dominante avant/arrière ou latérale) : action de déplacement.
     * 3. Sinon, si la cible est hors champ de plus de 15° en lacet ou en tangage :
     *    action de rotation ou d'inclinaison.
     * 4. Sinon : position correcte.
     */
    fun direction(poseCam: CamPose, positionRecommandee: V3, cible: V3): DirectionIndic {
        val versCible = sub(cible, poseCam.position)
        val angleCible = angleDeg(versCible, poseCam.forward)
        val distanceRecommandee = norme(sub(positionRecommandee, poseCam.position))

        if (norme(versCible) > 1e-9 && angleCible > SEUIL_DEMI_TOUR_DEG) {
            return DirectionIndic(
                texte = "Retournez-vous",
                distanceM = distanceRecommandee,
                rotationDeg = angleCible,
                code = "RETOURNEZ_VOUS"
            )
        }

        // Vecteur position actuelle -> position recommandée, exprimé dans le repère caméra.
        // OpenGL : composante selon forward = profondeur, selon right = latéral, selon up = vertical.
        val deplacement = sub(positionRecommandee, poseCam.position)
        val cx = dot(deplacement, poseCam.right)
        val cy = dot(deplacement, poseCam.up)
        val cz = dot(deplacement, poseCam.forward)

        if (abs(cz) > SEUIL_TRANSLATION_M || abs(cx) > SEUIL_TRANSLATION_M) {
            return if (abs(cz) >= abs(cx)) {
                if (cz > 0) {
                    DirectionIndic("Avancez", distanceRecommandee, 0.0, "AVANCEZ")
                } else {
                    DirectionIndic("Reculez", distanceRecommandee, 0.0, "RECULEZ")
                }
            } else {
                if (cx > 0) {
                    DirectionIndic("Décalez-vous à droite", distanceRecommandee, 0.0, "DECALEZ_DROITE")
                } else {
                    DirectionIndic("Décalez-vous à gauche", distanceRecommandee, 0.0, "DECALEZ_GAUCHE")
                }
            }
        }

        // Position bonne : on oriente la caméra vers la cible.
        if (norme(versCible) < 1e-9) {
            return DirectionIndic("Position correcte", 0.0, 0.0, "POSITION_OK")
        }
        val tx = dot(versCible, poseCam.right)
        val ty = dot(versCible, poseCam.up)
        val tz = dot(versCible, poseCam.forward)
        val lacet = Math.toDegrees(atan2(tx, tz))
        val tangage = Math.toDegrees(atan2(ty, hypot(tx, tz)))

        if (abs(lacet) > SEUIL_ROTATION_DEG) {
            return if (lacet > 0) {
                DirectionIndic("Tournez à droite", distanceRecommandee, lacet, "TOURNEZ_DROITE")
            } else {
                DirectionIndic("Tournez à gauche", distanceRecommandee, lacet, "TOURNEZ_GAUCHE")
            }
        }
        if (abs(tangage) > SEUIL_ROTATION_DEG) {
            return if (tangage > 0) {
                DirectionIndic("Visez plus haut", distanceRecommandee, tangage, "VISEZ_HAUT")
            } else {
                DirectionIndic("Visez plus bas", distanceRecommandee, tangage, "VISEZ_BAS")
            }
        }
        return DirectionIndic("Position correcte", distanceRecommandee, 0.0, "POSITION_OK")
    }

    /**
     * Position de prise de vue recommandée pour viser [cible] sur [mur] : point situé
     * à [distanceM] du mur (borné entre 1,5 et 3 m, EF-09) sur la normale du mur passant
     * par la projection de la cible, du côté de [coteUtilisateur] s'il est fourni,
     * sinon du côté de la normale du mur (normale gauche du vecteur du mur).
     */
    fun positionRecommandee(
        mur: Wall,
        cible: Pt,
        distanceM: Double = 2.0,
        coteUtilisateur: Pt? = null
    ): Pt {
        val d = distanceM.coerceIn(1.5, 3.0)
        val l = mur.longueur()
        val n = mur.normale()
        if (l < 1e-9) return Pt(cible.x, cible.y)

        val vx = mur.fin.x - mur.debut.x
        val vy = mur.fin.y - mur.debut.y
        // Projection orthogonale de la cible sur le segment du mur.
        val t = (((cible.x - mur.debut.x) * vx + (cible.y - mur.debut.y) * vy) / (l * l))
            .coerceIn(0.0, 1.0)
        val proj = Pt(mur.debut.x + vx * t, mur.debut.y + vy * t)

        var cote = 1.0
        if (coteUtilisateur != null) {
            val signe = (coteUtilisateur.x - proj.x) * n.x + (coteUtilisateur.y - proj.y) * n.y
            if (signe < 0.0) cote = -1.0
        }
        return Pt(proj.x + n.x * d * cote, proj.y + n.y * d * cote)
    }
}
