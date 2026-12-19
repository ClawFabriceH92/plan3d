package fr.fh.plan3d.view3d

import fr.fh.plan3d.model.V3
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** Point projeté à l'écran : coordonnées en pixels et profondeur (distance le long de l'axe de visée). */
data class Projete(val x: Float, val y: Float, val profondeur: Double)

/**
 * Caméra orbitale autour d'une cible.
 *
 * yawDeg : rotation autour de l'axe vertical Y (0 = caméra du côté +Z).
 * pitchDeg : élévation au-dessus du plan horizontal, borné pour éviter la singularité du zénith.
 * distance : distance entre la caméra et la cible, en mètres.
 */
data class CameraOrbite(
    var yawDeg: Double = 30.0,
    var pitchDeg: Double = 55.0,
    var distance: Double = 12.0,
    var cible: V3 = V3(0.0, 1.0, 0.0)
) {

    /** Orbite : ajoute une rotation en yaw et en pitch (pitch borné entre 1° et 89,5°). */
    fun orbiter(dYawDeg: Double, dPitchDeg: Double) {
        if (dYawDeg.isFinite()) yawDeg = normaliserAngle(yawDeg + dYawDeg)
        if (dPitchDeg.isFinite()) pitchDeg = (pitchDeg + dPitchDeg).coerceIn(1.0, 89.5)
    }

    /** Zoom : facteur < 1 rapproche, facteur > 1 éloigne. */
    fun zoomer(facteur: Double) {
        if (facteur.isFinite() && facteur > 0.0) {
            distance = (distance * facteur).coerceIn(0.3, 500.0)
        }
    }

    /**
     * Panoramique : déplace la cible dans le plan de l'écran. dx et dy sont
     * exprimés en unités d'écran (pixels) et l'amplitude croît avec la distance.
     */
    fun panoramiquer(dx: Double, dy: Double) {
        if (!dx.isFinite() || !dy.isFinite()) return
        val pos = position()
        val avant = v3Normalise(v3Sous(cible, pos))
        var droite = v3Cross(avant, V3(0.0, 1.0, 0.0))
        if (v3Norme(droite) < 1e-7) droite = V3(1.0, 0.0, 0.0)
        droite = v3Normalise(droite)
        val haut = v3Normalise(v3Cross(droite, avant))
        val k = distance * 0.002
        cible = V3(
            cible.x - droite.x * dx * k + haut.x * dy * k,
            cible.y - droite.y * dx * k + haut.y * dy * k,
            cible.z - droite.z * dx * k + haut.z * dy * k
        )
    }

    /** Vue de dessus : caméra presque au zénith, X vers la droite de l'écran. */
    fun vueDessus() {
        yawDeg = 0.0
        pitchDeg = 89.0
    }

    /** Vue « maison de poupée » : trois quarts au-dessus de la pièce, plafond à masquer côté rendu. */
    fun vueMaisonDePoupee() {
        yawDeg = 30.0
        pitchDeg = 45.0
    }

    /** Position de la caméra dans le repère monde (Y vers le haut). */
    fun position(): V3 {
        val yaw = Math.toRadians(yawDeg)
        val pitch = Math.toRadians(pitchDeg)
        val cp = cos(pitch)
        return V3(
            cible.x + distance * cp * sin(yaw),
            cible.y + distance * sin(pitch),
            cible.z + distance * cp * cos(yaw)
        )
    }

    /**
     * Projection perspective (champ vertical de 60°) d'un point du monde vers l'écran.
     * Retourne null si le point est derrière la caméra ou sur le plan de visée.
     */
    fun projeter(p: V3, largeurPx: Float, hauteurPx: Float): Projete? {
        val pos = position()
        val avant = v3Normalise(v3Sous(cible, pos))
        var droite = v3Cross(avant, V3(0.0, 1.0, 0.0))
        if (v3Norme(droite) < 1e-7) droite = V3(1.0, 0.0, 0.0)
        droite = v3Normalise(droite)
        val haut = v3Normalise(v3Cross(droite, avant))

        val rel = v3Sous(p, pos)
        val cz = v3Dot(rel, avant)
        if (cz <= 1e-4) return null
        val cx = v3Dot(rel, droite)
        val cy = v3Dot(rel, haut)
        val focale = (hauteurPx / 2.0) / tan(Math.toRadians(60.0) / 2.0)
        val sx = largeurPx.toDouble() / 2.0 + cx * focale / cz
        val sy = hauteurPx.toDouble() / 2.0 - cy * focale / cz
        return Projete(sx.toFloat(), sy.toFloat(), cz)
    }
}

private fun normaliserAngle(a: Double): Double {
    var x = a % 360.0
    if (x > 180.0) x -= 360.0
    if (x <= -180.0) x += 360.0
    return x
}

/** Rendu logiciel minimal : élimination des faces cachées, tri du peintre et ombrage. */
object Rendu3D {

    data class TriangleTrie(
        val p1: Projete,
        val p2: Projete,
        val p3: Projete,
        val couleur: Int,
        val profondeur: Double,
        val normaleVisible: Boolean
    )

    /**
     * Projette et trie les triangles : seules les faces tournées vers la caméra
     * sont conservées (face culling), puis elles sont triées par profondeur
     * décroissante (algorithme du peintre). Le tri est déterministe : à
     * profondeur égale, l'ordre du modèle est conservé.
     */
    fun trier(
        model: Modele3D,
        camera: CameraOrbite,
        largeurPx: Float,
        hauteurPx: Float
    ): List<TriangleTrie> {
        val posCam = camera.position()
        val visibles = ArrayList<Pair<Int, TriangleTrie>>()
        for ((index, t) in model.triangles.withIndex()) {
            val centre = V3(
                (t.a.x + t.b.x + t.c.x) / 3.0,
                (t.a.y + t.b.y + t.c.y) / 3.0,
                (t.a.z + t.b.z + t.c.z) / 3.0
            )
            val versCam = v3Sous(posCam, centre)
            if (v3Dot(t.normale, versCam) <= 1e-9) continue
            val p1 = camera.projeter(t.a, largeurPx, hauteurPx) ?: continue
            val p2 = camera.projeter(t.b, largeurPx, hauteurPx) ?: continue
            val p3 = camera.projeter(t.c, largeurPx, hauteurPx) ?: continue
            val profondeur = (p1.profondeur + p2.profondeur + p3.profondeur) / 3.0
            visibles.add(
                Pair(
                    index,
                    TriangleTrie(p1, p2, p3, t.couleur, profondeur, true)
                )
            )
        }
        return visibles
            .sortedWith(
                compareByDescending<Pair<Int, TriangleTrie>> { it.second.profondeur }
                    .thenBy { it.first }
            )
            .map { it.second }
    }

    /**
     * Ombrage simple : produit scalaire entre la normale et la direction de la
     * lumière, facteur de luminosité de ±25 %, canal alpha conservé.
     */
    fun eclairage(couleur: Int, normale: V3, lumiereDir: V3 = V3(0.3, 0.8, 0.4)): Int {
        val nn = v3Norme(normale)
        val ll = v3Norme(lumiereDir)
        val k = if (nn < 1e-12 || ll < 1e-12) 0.0 else v3Dot(normale, lumiereDir) / (nn * ll)
        val facteur = 1.0 + 0.25 * k.coerceIn(-1.0, 1.0)
        val a = (couleur ushr 24) and 0xFF
        val r = ((couleur ushr 16) and 0xFF) * facteur
        val g = ((couleur ushr 8) and 0xFF) * facteur
        val b = (couleur and 0xFF) * facteur
        val rr = r.roundToInt().coerceIn(0, 255)
        val gg = g.roundToInt().coerceIn(0, 255)
        val bb = b.roundToInt().coerceIn(0, 255)
        return (a shl 24) or (rr shl 16) or (gg shl 8) or bb
    }
}
