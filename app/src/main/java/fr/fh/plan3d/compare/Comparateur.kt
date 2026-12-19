package fr.fh.plan3d.compare

import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Wall
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Recalage et comparaison avant/après de deux relevés d'une même pièce (EF-170 à EF-174).
 *
 * Convention de [Calage] : la transformation s'applique au plan « nouveau » pour
 * l'amener dans le repère du plan « ancien » :
 *   p' = rotation(rotationDeg) * p + (txM, tyM)
 * où la rotation est trigonométrique (sens anti-horaire) dans le plan X/Y.
 * [recaler] retourne la rotation normalisée dans (-180, 180].
 */
object Comparateur {

    data class Calage(val rotationDeg: Double, val txM: Double, val tyM: Double)

    data class Difference(
        val type: String,
        val description: String,
        val ecartCm: Double,
        val significative: Boolean
    )

    /**
     * Résultat d'un recalage contrôlé. Si l'écart résiduel moyen entre les murs appariés
     * dépasse 0,30 m, [valide] vaut false et l'application proposera le pointage manuel
     * de 3 angles correspondants (EF-171).
     */
    data class RecalageResultat(
        val calage: Calage,
        val ecartResiduelM: Double,
        val valide: Boolean
    )

    private const val TOL_DIRECTION_DEG = 5.0
    private const val PENALITE_M = 10.0
    private const val ECART_RESIDUEL_MAX_M = 0.30
    private const val SEUIL_DEFAUT_CM = 3.0

    // ---------------------------------------------------------------------
    // Outils géométriques
    // ---------------------------------------------------------------------

    private fun milieu(w: Wall): Pt = Pt((w.debut.x + w.fin.x) / 2.0, (w.debut.y + w.fin.y) / 2.0)

    private fun tourner(p: Pt, angleDeg: Double): Pt {
        if (angleDeg == 0.0) return p
        val r = Math.toRadians(angleDeg)
        val c = cos(r)
        val s = sin(r)
        return Pt(p.x * c - p.y * s, p.x * s + p.y * c)
    }

    private fun transformerPoint(p: Pt, calage: Calage): Pt {
        val r = tourner(p, calage.rotationDeg)
        return Pt(r.x + calage.txM, r.y + calage.tyM)
    }

    private fun transformerMur(w: Wall, calage: Calage): Wall = w.copy(
        debut = transformerPoint(w.debut, calage),
        fin = transformerPoint(w.fin, calage)
    )

    private fun angleMod180(deg: Double): Double {
        var a = deg % 180.0
        if (a < 0.0) a += 180.0
        return a
    }

    private fun ecartDirectionDeg(a: Double, b: Double): Double {
        val d = abs(angleMod180(a) - angleMod180(b))
        return minOf(d, 180.0 - d)
    }

    private fun longueurProche(a: Wall, b: Wall): Boolean {
        val la = a.longueur()
        val lb = b.longueur()
        val tolerance = max(0.15, 0.15 * max(la, lb))
        return abs(la - lb) <= tolerance
    }

    /** Normalise un angle dans (-180, 180]. */
    private fun normaliser180(angleDeg: Double): Double {
        var a = ((angleDeg % 360.0) + 360.0) % 360.0
        if (a > 180.0) a -= 360.0
        if (a == -0.0) a = 0.0
        return a
    }

    // ---------------------------------------------------------------------
    // Recalage
    // ---------------------------------------------------------------------

    private class MurInfo(val mid: Pt, val dirDeg: Double, val longueur: Double)

    private fun infos(murs: List<Wall>, rotationDeg: Double, translation: Pt): List<MurInfo> =
        murs.map { w ->
            val m = tourner(milieu(w), rotationDeg)
            MurInfo(
                Pt(m.x + translation.x, m.y + translation.y),
                w.angleDeg() + rotationDeg,
                w.longueur()
            )
        }

    private fun barycentres(ancien: List<Wall>, nouveau: List<Wall>, rotationDeg: Double): Pt {
        val milieuxAncien = ancien.map { milieu(it) }
        val milieuxNouveau = nouveau.map { tourner(milieu(it), rotationDeg) }
        val poidsA = ancien.map { it.longueur() }.let { l -> if (l.sum() > 1e-9) l else ancien.map { 1.0 } }
        val poidsN = nouveau.map { it.longueur() }.let { l -> if (l.sum() > 1e-9) l else nouveau.map { 1.0 } }
        val sA = poidsA.sum()
        val sN = poidsN.sum()
        var bxA = 0.0
        var byA = 0.0
        var bxN = 0.0
        var byN = 0.0
        for (i in ancien.indices) {
            bxA += milieuxAncien[i].x * poidsA[i]
            byA += milieuxAncien[i].y * poidsA[i]
        }
        for (i in nouveau.indices) {
            bxN += milieuxNouveau[i].x * poidsN[i]
            byN += milieuxNouveau[i].y * poidsN[i]
        }
        return Pt(bxA / sA - bxN / sN, byA / sA - byN / sN)
    }

    /** Coût d'appariement pour une rotation donnée, translation recalculée par les barycentres. */
    private fun cout(ancien: List<MurInfo>, nouveau: List<MurInfo>, rotationDeg: Double, t: Pt): Double {
        val nouveaux = infos2(nouveau, rotationDeg, t)
        var total = 0.0
        for (n in nouveaux) {
            var meilleur = Double.MAX_VALUE
            for (a in ancien) {
                if (ecartDirectionDeg(n.dirDeg, a.dirDeg) > TOL_DIRECTION_DEG) continue
                val tol = max(0.15, 0.15 * max(n.longueur, a.longueur))
                if (abs(n.longueur - a.longueur) > tol) continue
                val d = hypot(n.mid.x - a.mid.x, n.mid.y - a.mid.y)
                if (d < meilleur) meilleur = d
            }
            total += if (meilleur == Double.MAX_VALUE) PENALITE_M else meilleur
        }
        return total
    }

    private fun infos2(nouveau: List<MurInfo>, rotationDeg: Double, t: Pt): List<MurInfo> =
        nouveau.map { n ->
            val m = tourner(n.mid, rotationDeg)
            MurInfo(Pt(m.x + t.x, m.y + t.y), n.dirDeg + rotationDeg, n.longueur)
        }

    private fun coutPourAngle(
        ancien: List<MurInfo>,
        nouveauBrut: List<MurInfo>,
        ancienWalls: List<Wall>,
        nouveauWalls: List<Wall>,
        angleDeg: Double
    ): Double {
        val t = barycentres(ancienWalls, nouveauWalls, angleDeg)
        return cout(ancien, nouveauBrut, angleDeg, t)
    }

    /**
     * Recherche la rotation et la translation qui superposent au mieux [nouveau] sur [ancien].
     * Balayage de 0 à 359° par pas de 1°, puis raffinement local (pas 0,5° divisé par 4
     * à chaque itération). Les barycentres sont pondérés par la longueur des murs, puis la
     * translation est affinée par la médiane des écarts de milieux appariés (robuste à un
     * mur déplacé).
     */
    fun recaler(ancien: List<Wall>, nouveau: List<Wall>): Calage {
        if (ancien.isEmpty() || nouveau.isEmpty()) return Calage(0.0, 0.0, 0.0)

        val ancienInfos = ancien.map { MurInfo(milieu(it), it.angleDeg(), it.longueur()) }
        val nouveauInfos = nouveau.map { MurInfo(milieu(it), it.angleDeg(), it.longueur()) }

        var meilleurAngle = 0.0
        var meilleurCout = Double.MAX_VALUE
        for (deg in 0 until 360) {
            val c = coutPourAngle(ancienInfos, nouveauInfos, ancien, nouveau, deg.toDouble())
            val meilleurAbs = abs(normaliser180(meilleurAngle))
            val candidatAbs = abs(normaliser180(deg.toDouble()))
            val coutEgal = abs(c - meilleurCout) <= 1e-12
            // À coût égal (symétrie du plan), on préfère la rotation la plus petite en valeur absolue.
            if (c < meilleurCout - 1e-12 || (coutEgal && candidatAbs < meilleurAbs - 1e-12)) {
                meilleurCout = c
                meilleurAngle = deg.toDouble()
            }
        }

        // Raffinement local de la rotation.
        var angle = meilleurAngle
        var pas = 0.5
        repeat(5) {
            var meilleurLocal = angle
            var coutLocal = coutPourAngle(ancienInfos, nouveauInfos, ancien, nouveau, angle)
            for (candidat in listOf(angle - pas, angle + pas)) {
                val c = coutPourAngle(ancienInfos, nouveauInfos, ancien, nouveau, candidat)
                if (c < coutLocal - 1e-12) {
                    coutLocal = c
                    meilleurLocal = candidat
                }
            }
            angle = meilleurLocal
            pas /= 4.0
        }

        // Translation initiale par barycentres pondérés, puis affinage robuste par médiane.
        var t = barycentres(ancien, nouveau, angle)
        repeat(4) {
            val nouveaux = infos2(nouveauInfos, angle, t)
            val dxs = mutableListOf<Double>()
            val dys = mutableListOf<Double>()
            for (n in nouveaux) {
                var meilleur: MurInfo? = null
                var meilleureDist = Double.MAX_VALUE
                for (a in ancienInfos) {
                    if (ecartDirectionDeg(n.dirDeg, a.dirDeg) > TOL_DIRECTION_DEG) continue
                    val tol = max(0.15, 0.15 * max(n.longueur, a.longueur))
                    if (abs(n.longueur - a.longueur) > tol) continue
                    val d = hypot(n.mid.x - a.mid.x, n.mid.y - a.mid.y)
                    if (d < meilleureDist) {
                        meilleureDist = d
                        meilleur = a
                    }
                }
                if (meilleur != null) {
                    dxs.add(meilleur.mid.x - n.mid.x)
                    dys.add(meilleur.mid.y - n.mid.y)
                }
            }
            if (dxs.isNotEmpty()) {
                t = Pt(t.x + mediane(dxs), t.y + mediane(dys))
            }
        }

        return Calage(normaliser180(angle), t.x, t.y)
    }

    private fun mediane(valeurs: List<Double>): Double {
        if (valeurs.isEmpty()) return 0.0
        val tri = valeurs.sorted()
        val n = tri.size
        return if (n % 2 == 1) tri[n / 2] else (tri[n / 2 - 1] + tri[n / 2]) / 2.0
    }

    /** Applique un [calage] à une liste de murs (rotation puis translation). */
    fun appliquer(murs: List<Wall>, calage: Calage): List<Wall> =
        murs.map { transformerMur(it, calage) }

    /**
     * Écart résiduel moyen (m) entre les milieux des murs du nouveau plan recalé et
     * ceux des murs de l'ancien plan. Un mur sans correspondance (direction à 5° près
     * et longueur proche) compte pour 1,0 m, ce qui rend le recalage invalide.
     */
    fun ecartResiduel(ancien: List<Wall>, nouveau: List<Wall>, calage: Calage): Double {
        if (ancien.isEmpty() || nouveau.isEmpty()) return if (ancien.isEmpty() && nouveau.isEmpty()) 0.0 else 1.0
        val ancienInfos = ancien.map { MurInfo(milieu(it), it.angleDeg(), it.longueur()) }
        val cales = appliquer(nouveau, calage)
        val nouveauxInfos = cales.map { MurInfo(milieu(it), it.angleDeg(), it.longueur()) }
        var total = 0.0
        for (n in nouveauxInfos) {
            var meilleur = Double.MAX_VALUE
            for (a in ancienInfos) {
                if (ecartDirectionDeg(n.dirDeg, a.dirDeg) > TOL_DIRECTION_DEG) continue
                val tol = max(0.15, 0.15 * max(n.longueur, a.longueur))
                if (abs(n.longueur - a.longueur) > tol) continue
                val d = hypot(n.mid.x - a.mid.x, n.mid.y - a.mid.y)
                if (d < meilleur) meilleur = d
            }
            total += if (meilleur == Double.MAX_VALUE) 1.0 else meilleur
        }
        return total / nouveauxInfos.size
    }

    /**
     * Recalage complet avec contrôle de fiabilité : [RecalageResultat.valide] vaut false
     * si l'écart résiduel dépasse 0,30 m.
     */
    fun verifierRecalage(ancien: List<Wall>, nouveau: List<Wall>): RecalageResultat {
        val calage = recaler(ancien, nouveau)
        val residuel = ecartResiduel(ancien, nouveau, calage)
        return RecalageResultat(calage, residuel, residuel <= ECART_RESIDUEL_MAX_M)
    }

    // ---------------------------------------------------------------------
    // Comparaison
    // ---------------------------------------------------------------------

    private fun fmt(valeur: Double): String = String.format(Locale.FRANCE, "%.1f", valeur)

    private fun apparierMurs(
        ancien: List<Wall>,
        nouveaux: List<Wall>
    ): Pair<Map<Int, Int>, List<Int>> {
        // Côté ancien : index -> index nouveau. Liste des index nouveaux non appariés.
        val ancienVersNouveau = mutableMapOf<Int, Int>()
        val utilisesAncien = mutableSetOf<Int>()
        val utilisesNouveau = mutableSetOf<Int>()

        // Passe 1 : identifiants identiques.
        for ((jn, wn) in nouveaux.withIndex()) {
            val idx = ancien.indices.firstOrNull { i ->
                i !in utilisesAncien && ancien[i].id == wn.id
            }
            if (idx != null) {
                ancienVersNouveau[idx] = jn
                utilisesAncien.add(idx)
                utilisesNouveau.add(jn)
            }
        }

        // Passe 2 : appariement géométrique (direction à 5° près, longueur proche, milieu le plus proche).
        for ((jn, wn) in nouveaux.withIndex()) {
            if (jn in utilisesNouveau) continue
            var meilleur = -1
            var meilleureDist = Double.MAX_VALUE
            for (i in ancien.indices) {
                if (i in utilisesAncien) continue
                val wa = ancien[i]
                if (ecartDirectionDeg(wa.angleDeg(), wn.angleDeg()) > TOL_DIRECTION_DEG) continue
                if (!longueurProche(wa, wn)) continue
                val d = hypot(milieu(wa).x - milieu(wn).x, milieu(wa).y - milieu(wn).y)
                if (d < meilleureDist) {
                    meilleureDist = d
                    meilleur = i
                }
            }
            if (meilleur >= 0 && meilleureDist <= 2.0) {
                ancienVersNouveau[meilleur] = jn
                utilisesAncien.add(meilleur)
                utilisesNouveau.add(jn)
            }
        }

        val ajoutes = nouveaux.indices.filter { it !in utilisesNouveau }
        return Pair(ancienVersNouveau, ajoutes)
    }

    private fun comparerOuvertures(
        anciennes: List<Opening>,
        nouvelles: List<Opening>,
        seuilCm: Double,
        incertitudeCm: Double
    ): List<Difference> {
        val differences = mutableListOf<Difference>()
        val utiliseesAnciennes = mutableSetOf<Int>()
        val utiliseesNouvelles = mutableSetOf<Int>()

        // Appariement par identifiant, puis par type et position.
        val paires = mutableListOf<Pair<Int, Int>>()
        for ((jn, on) in nouvelles.withIndex()) {
            val ia = anciennes.indices.firstOrNull { it !in utiliseesAnciennes && anciennes[it].id == on.id }
            if (ia != null) {
                paires.add(Pair(ia, jn))
                utiliseesAnciennes.add(ia)
                utiliseesNouvelles.add(jn)
            }
        }
        for ((jn, on) in nouvelles.withIndex()) {
            if (jn in utiliseesNouvelles) continue
            var meilleur = -1
            var meilleureDist = Double.MAX_VALUE
            for (i in anciennes.indices) {
                if (i in utiliseesAnciennes) continue
                val oa = anciennes[i]
                if (oa.type != on.type) continue
                val d = if (oa.murId == on.murId) abs(oa.positionM - on.positionM) else 10.0
                if (d <= 0.30 && d < meilleureDist) {
                    meilleureDist = d
                    meilleur = i
                }
            }
            if (meilleur >= 0) {
                paires.add(Pair(meilleur, jn))
                utiliseesAnciennes.add(meilleur)
                utiliseesNouvelles.add(jn)
            }
        }

        for ((ia, jn) in paires) {
            val oa = anciennes[ia]
            val on = nouvelles[jn]
            val dLargeur = abs(oa.largeurM - on.largeurM)
            val dHauteur = abs(oa.hauteurM - on.hauteurM)
            val ecartCm = max(dLargeur, dHauteur) * 100.0
            if (ecartCm > seuilCm) {
                differences.add(
                    Difference(
                        type = "ouverture_redimensionnee",
                        description = "Ouverture ${on.id} redimensionnée de ${fmt(ecartCm)} cm.",
                        ecartCm = ecartCm,
                        significative = ecartCm > incertitudeCm
                    )
                )
            }
        }
        for (i in anciennes.indices) {
            if (i in utiliseesAnciennes) continue
            val oa = anciennes[i]
            differences.add(
                Difference(
                    type = "ouverture_supprimee",
                    description = "Ouverture ${oa.id} supprimée (${oa.type}, ${fmt(oa.largeurM * 100.0)} cm).",
                    ecartCm = 0.0,
                    significative = true
                )
            )
        }
        for (j in nouvelles.indices) {
            if (j in utiliseesNouvelles) continue
            val on = nouvelles[j]
            differences.add(
                Difference(
                    type = "ouverture_ajoutee",
                    description = "Ouverture ${on.id} ajoutée (${on.type}, ${fmt(on.largeurM * 100.0)} cm).",
                    ecartCm = 0.0,
                    significative = true
                )
            )
        }
        return differences
    }

    /**
     * Compare deux pièces après recalage automatique du nouveau plan sur l'ancien.
     *
     * Produit des différences de type "mur_deplace", "mur_ajoute", "mur_supprime",
     * "ouverture_redimensionnee", "ouverture_ajoutee", "ouverture_supprimee".
     * Un écart n'est listé que s'il dépasse [seuilCm] (3 cm par défaut), et il est marqué
     * significatif seulement s'il dépasse aussi l'incertitude combinée
     * sqrt(incertitudeAncienM² + incertitudeNouveauM²) (EF-173).
     */
    fun comparer(
        ancien: Piece,
        nouveau: Piece,
        incertitudeAncienM: Double,
        incertitudeNouveauM: Double,
        seuilCm: Double = 3.0
    ): List<Difference> {
        val mursAncien = ancien.murs.toList()
        val mursNouveau = nouveau.murs.toList()
        val calage = recaler(mursAncien, mursNouveau)
        val nouveauxAlignes = appliquer(mursNouveau, calage)
        val incertitudeCm = hypot(incertitudeAncienM, incertitudeNouveauM) * 100.0

        val differences = mutableListOf<Difference>()
        val (paires, ajoutes) = apparierMurs(mursAncien, nouveauxAlignes)
        val anciensApparies = paires.keys

        for ((ia, jn) in paires) {
            val wa = mursAncien[ia]
            val wn = nouveauxAlignes[jn]
            val ma = milieu(wa)
            val mn = milieu(wn)
            val ecartCm = hypot(ma.x - mn.x, ma.y - mn.y) * 100.0
            if (ecartCm > seuilCm) {
                differences.add(
                    Difference(
                        type = "mur_deplace",
                        description = "Mur ${wa.id} déplacé de ${fmt(ecartCm)} cm.",
                        ecartCm = ecartCm,
                        significative = ecartCm > incertitudeCm
                    )
                )
            }
        }
        for (i in mursAncien.indices) {
            if (i in anciensApparies) continue
            val wa = mursAncien[i]
            differences.add(
                Difference(
                    type = "mur_supprime",
                    description = "Mur ${wa.id} supprimé (${fmt(wa.longueur())} m).",
                    ecartCm = 0.0,
                    significative = true
                )
            )
        }
        for (jn in ajoutes) {
            val wn = nouveauxAlignes[jn]
            differences.add(
                Difference(
                    type = "mur_ajoute",
                    description = "Mur ${wn.id} ajouté (${fmt(wn.longueur())} m).",
                    ecartCm = 0.0,
                    significative = true
                )
            )
        }

        differences.addAll(
            comparerOuvertures(
                ancien.ouvertures.toList(),
                nouveau.ouvertures.toList(),
                seuilCm,
                incertitudeCm
            )
        )
        return differences
    }

    /**
     * Compare uniquement les ouvertures, après application du [calage] au nouveau plan.
     * Seuil par défaut de 3 cm, sans incertitude combinée (significatif dès que l'écart
     * dépasse le seuil).
     */
    fun recalerOuvertures(ancien: Piece, nouveau: Piece, calage: Calage): List<Difference> {
        // Le calage est une transformation rigide : il ne change ni le mur de rattachement
        // ni la position des ouvertures le long de leur mur. On vérifie toutefois que le
        // calage est exploitable (fini) avant de comparer.
        if (!calage.rotationDeg.isFinite() || !calage.txM.isFinite() || !calage.tyM.isFinite()) {
            return emptyList()
        }
        return comparerOuvertures(
            ancien.ouvertures.toList(),
            nouveau.ouvertures.toList(),
            SEUIL_DEFAUT_CM,
            0.0
        )
    }
}
