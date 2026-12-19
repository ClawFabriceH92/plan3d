package fr.fh.plan3d.view3d

import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.V3
import fr.fh.plan3d.model.Wall
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Triangle du maillage 3D, couleur ARGB, groupe de rendu ("sol", "plafond", "murs", "tableaux", "maillage"). */
data class Triangle(
    val a: V3,
    val b: V3,
    val c: V3,
    val normale: V3,
    val couleur: Int,
    val groupe: String
)

/** Modèle 3D en triangles, sans aucune dépendance graphique. */
class Modele3D(val triangles: List<Triangle>) {

    fun nbTriangles(): Int = triangles.size

    /** Boîte englobante (minimum, maximum). Un modèle vide donne deux points à l'origine. */
    fun boiteEnglobante(): Pair<V3, V3> {
        if (triangles.isEmpty()) return Pair(V3(0.0, 0.0, 0.0), V3(0.0, 0.0, 0.0))
        var minX = Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var minZ = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        var maxZ = -Double.MAX_VALUE
        for (t in triangles) {
            for (p in listOf(t.a, t.b, t.c)) {
                minX = min(minX, p.x); maxX = max(maxX, p.x)
                minY = min(minY, p.y); maxY = max(maxY, p.y)
                minZ = min(minZ, p.z); maxZ = max(maxZ, p.z)
            }
        }
        return Pair(V3(minX, minY, minZ), V3(maxX, maxY, maxZ))
    }
}

// -------------------------------------------------------------------------
// Petites opérations vectorielles partagées par les fichiers du paquet view3d
// -------------------------------------------------------------------------

internal fun v3Sous(a: V3, b: V3): V3 = V3(a.x - b.x, a.y - b.y, a.z - b.z)

internal fun v3Cross(a: V3, b: V3): V3 = V3(
    a.y * b.z - a.z * b.y,
    a.z * b.x - a.x * b.z,
    a.x * b.y - a.y * b.x
)

internal fun v3Dot(a: V3, b: V3): Double = a.x * b.x + a.y * b.y + a.z * b.z

internal fun v3Norme(a: V3): Double = sqrt(a.x * a.x + a.y * a.y + a.z * a.z)

internal fun v3Normalise(a: V3): V3 {
    val n = v3Norme(a)
    if (n < 1e-12) return V3(0.0, 0.0, 0.0)
    return V3(a.x / n, a.y / n, a.z / n)
}

/**
 * Générateur de maquette 3D architecturale à partir du plan 2D.
 *
 * Conventions : Y vers le haut ; le plan 2D (x, y) devient (x, 0, y) en 3D.
 * Les murs sont extrudés à [Piece.hauteurM] et leur épaisseur est prise
 * vers l'intérieur du contour, de sorte que la boîte englobante reste
 * exactement celle du polygone du plan.
 */
object Generateur3D {

    const val COULEUR_SOL: Int = 0xFF9E9E9E.toInt()
    const val COULEUR_PLAFOND: Int = 0xFFE9E9E9.toInt()
    const val COULEUR_MURS: Int = 0xFFD8D2C8.toInt()
    const val COULEUR_TABLEAUX: Int = 0xFFB9AEA1.toInt()
    const val COULEUR_MAILLAGE: Int = 0xFFB0BEC5.toInt()

    /** Version architecturale : murs extrudés, ouvertures percées, sol et plafond. */
    fun architectural(piece: Piece): Modele3D = construire(piece, percer = true, groupeUnique = null)

    /** Version simplifiée « maillage » : mêmes murs sans percées, groupe unique "maillage". */
    fun maillageBrut(piece: Piece): Modele3D = construire(piece, percer = false, groupeUnique = "maillage")

    private data class Trou(val s0: Double, val s1: Double, val y0: Double, val y1: Double)

    private fun construire(piece: Piece, percer: Boolean, groupeUnique: String?): Modele3D {
        val tris = mutableListOf<Triangle>()
        val h = piece.hauteurM.coerceAtLeast(0.0)
        val murs = piece.murs
        val contour = contourPolygone(murs)
        val centre = centreContour(contour)

        // Sol et plafond par triangulation du polygone (oreilles)
        if (contour.size >= 3) {
            val triangulation = trianguler(contour)
            val couleurSol = if (groupeUnique != null) COULEUR_MAILLAGE else COULEUR_SOL
            val couleurPlafond = if (groupeUnique != null) COULEUR_MAILLAGE else COULEUR_PLAFOND
            val grpSol = groupeUnique ?: "sol"
            val grpPlafond = groupeUnique ?: "plafond"
            for (t in triangulation) {
                val p0 = contour[t.first]
                val p1 = contour[t.second]
                val p2 = contour[t.third]
                ajouterTriangle(
                    tris,
                    V3(p0.x, 0.0, p0.y), V3(p1.x, 0.0, p1.y), V3(p2.x, 0.0, p2.y),
                    V3(0.0, 1.0, 0.0), couleurSol, grpSol
                )
                if (h > 1e-9) {
                    ajouterTriangle(
                        tris,
                        V3(p0.x, h, p0.y), V3(p1.x, h, p1.y), V3(p2.x, h, p2.y),
                        V3(0.0, -1.0, 0.0), couleurPlafond, grpPlafond
                    )
                }
            }
        }

        if (h <= 1e-9) return Modele3D(tris)

        val couleurMur = if (groupeUnique != null) COULEUR_MAILLAGE else COULEUR_MURS
        val couleurTab = if (groupeUnique != null) COULEUR_MAILLAGE else COULEUR_TABLEAUX
        val grpMur = groupeUnique ?: "murs"
        val grpTab = groupeUnique ?: "tableaux"

        for (m in murs) {
            val l = m.longueur()
            if (l < 1e-9) continue
            val ux = (m.fin.x - m.debut.x) / l
            val uz = (m.fin.y - m.debut.y) / l
            // Normale intérieure : perpendiculaire orientée vers le centre du contour
            var nx = -uz
            var nz = ux
            val mx = (m.debut.x + m.fin.x) / 2.0
            val mz = (m.debut.y + m.fin.y) / 2.0
            if ((mx - centre.x) * nx + (mz - centre.y) * nz > 0.0) {
                nx = -nx
                nz = -nz
            }
            val ep = if (m.epaisseurM > 1e-6) m.epaisseurM else 0.02

            fun pos(s: Double, t: Double, y: Double): V3 = V3(
                m.debut.x + ux * s + nx * t,
                y,
                m.debut.y + uz * s + nz * t
            )

            // Ouvertures de ce mur, ramenées à des trous rectangulaires (s, y)
            val trous = mutableListOf<Trou>()
            if (percer) {
                for (o in piece.ouvertures) {
                    if (o.murId != m.id) continue
                    val s0 = o.positionM.coerceIn(0.0, l)
                    val s1 = (o.positionM + o.largeurM).coerceIn(s0, l)
                    if (s1 - s0 < 1e-4) continue
                    val type = o.type.lowercase()
                    val y0 = if (type == "porte") 0.0 else o.allegeM.coerceIn(0.0, h)
                    val y1 = (y0 + o.hauteurM.coerceAtLeast(0.0)).coerceAtMost(h)
                    if (y1 - y0 < 1e-4) continue
                    trous.add(Trou(s0, s1, y0, y1))
                }
            }

            // Découpage en bandes verticales aux bords des ouvertures
            val bornes = mutableListOf(0.0, l)
            for (t in trous) {
                if (t.s0 > 1e-6 && t.s0 < l - 1e-6) bornes.add(t.s0)
                if (t.s1 > 1e-6 && t.s1 < l - 1e-6) bornes.add(t.s1)
            }
            val bandes = mutableListOf<Double>()
            for (b in bornes.sorted()) {
                if (bandes.isEmpty() || b - bandes.last() > 1e-6) bandes.add(b)
            }

            for (i in 0 until bandes.size - 1) {
                val sa = bandes[i]
                val sb = bandes[i + 1]
                if (sb - sa < 1e-6) continue
                val actifs = trous
                    .filter { it.s0 <= sa + 1e-6 && it.s1 >= sb - 1e-6 }
                    .map { Pair(it.y0, it.y1) }
                    .sortedBy { it.first }
                val pleins = mutableListOf<Pair<Double, Double>>()
                var y = 0.0
                for (t in actifs) {
                    if (t.first > y + 1e-6) pleins.add(Pair(y, t.first))
                    y = max(y, t.second)
                }
                if (y < h - 1e-6) pleins.add(Pair(y, h))

                for (p in pleins) {
                    val ya = p.first
                    val yb = p.second
                    if (yb - ya < 1e-6) continue
                    // Face extérieure (t = 0), normale sortante -n
                    ajouterQuad(
                        tris,
                        pos(sa, 0.0, ya), pos(sb, 0.0, ya), pos(sb, 0.0, yb), pos(sa, 0.0, yb),
                        V3(-nx, 0.0, -nz), couleurMur, grpMur
                    )
                    // Face intérieure (t = ep), normale entrante +n
                    ajouterQuad(
                        tris,
                        pos(sa, ep, ya), pos(sb, ep, ya), pos(sb, ep, yb), pos(sa, ep, yb),
                        V3(nx, 0.0, nz), couleurMur, grpMur
                    )
                }
            }

            // Dessus du mur
            ajouterQuad(
                tris,
                pos(0.0, 0.0, h), pos(l, 0.0, h), pos(l, ep, h), pos(0.0, ep, h),
                V3(0.0, 1.0, 0.0), couleurMur, grpMur
            )
            // Abouts (extrémités) pour fermer le volume
            ajouterQuad(
                tris,
                pos(0.0, 0.0, 0.0), pos(0.0, ep, 0.0), pos(0.0, ep, h), pos(0.0, 0.0, h),
                V3(-ux, 0.0, -uz), couleurMur, grpMur
            )
            ajouterQuad(
                tris,
                pos(l, 0.0, 0.0), pos(l, ep, 0.0), pos(l, ep, h), pos(l, 0.0, h),
                V3(ux, 0.0, uz), couleurMur, grpMur
            )

            // Tableaux (retours d'épaisseur) autour de chaque ouverture
            if (percer) {
                for (t in trous) {
                    // Joue côté s0 : normale +u
                    ajouterQuad(
                        tris,
                        pos(t.s0, 0.0, t.y0), pos(t.s0, ep, t.y0), pos(t.s0, ep, t.y1), pos(t.s0, 0.0, t.y1),
                        V3(ux, 0.0, uz), couleurTab, grpTab
                    )
                    // Joue côté s1 : normale -u
                    ajouterQuad(
                        tris,
                        pos(t.s1, 0.0, t.y0), pos(t.s1, ep, t.y0), pos(t.s1, ep, t.y1), pos(t.s1, 0.0, t.y1),
                        V3(-ux, 0.0, -uz), couleurTab, grpTab
                    )
                    // Linteau (dessous) à y = y1 : normale vers le bas
                    ajouterQuad(
                        tris,
                        pos(t.s0, 0.0, t.y1), pos(t.s1, 0.0, t.y1), pos(t.s1, ep, t.y1), pos(t.s0, ep, t.y1),
                        V3(0.0, -1.0, 0.0), couleurTab, grpTab
                    )
                    // Appui de fenêtre à y = y0 : normale vers le haut
                    if (t.y0 > 1e-6) {
                        ajouterQuad(
                            tris,
                            pos(t.s0, 0.0, t.y0), pos(t.s1, 0.0, t.y0), pos(t.s1, ep, t.y0), pos(t.s0, ep, t.y0),
                            V3(0.0, 1.0, 0.0), couleurTab, grpTab
                        )
                    }
                }
            }
        }
        return Modele3D(tris)
    }

    // ---------------------------------------------------------------------
    // Construction des triangles
    // ---------------------------------------------------------------------

    /** Ajoute un triangle en réorientant ses sommets pour que la normale aille dans le sens de [hint]. */
    private fun ajouterTriangle(
        tris: MutableList<Triangle>,
        a: V3,
        b: V3,
        c: V3,
        hint: V3,
        couleur: Int,
        groupe: String
    ) {
        var n = v3Cross(v3Sous(b, a), v3Sous(c, a))
        if (v3Norme(n) < 1e-12) return
        var bb = b
        var cc = c
        if (v3Dot(n, hint) < 0.0) {
            bb = c
            cc = b
            n = V3(-n.x, -n.y, -n.z)
        }
        tris.add(Triangle(a, bb, cc, v3Normalise(n), couleur, groupe))
    }

    private fun ajouterQuad(
        tris: MutableList<Triangle>,
        a: V3,
        b: V3,
        c: V3,
        d: V3,
        hint: V3,
        couleur: Int,
        groupe: String
    ) {
        ajouterTriangle(tris, a, b, c, hint, couleur, groupe)
        ajouterTriangle(tris, a, c, d, hint, couleur, groupe)
    }

    // ---------------------------------------------------------------------
    // Polygone : contour et triangulation par oreilles
    // ---------------------------------------------------------------------

    private fun distance(a: Pt, b: Pt): Double {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }

    private fun contourPolygone(murs: List<Wall>): List<Pt> {
        if (murs.isEmpty()) return emptyList()
        val pts = mutableListOf<Pt>()
        fun ajouter(p: Pt) {
            if (pts.isEmpty() || distance(pts.last(), p) > 1e-4) pts.add(p)
        }
        for (m in murs) ajouter(m.debut)
        ajouter(murs.last().fin)
        if (pts.size > 1 && distance(pts.first(), pts.last()) <= 1e-4) {
            pts.removeAt(pts.size - 1)
        }
        return pts
    }

    private fun centreContour(pts: List<Pt>): Pt {
        if (pts.isEmpty()) return Pt(0.0, 0.0)
        return Pt(pts.sumOf { it.x } / pts.size, pts.sumOf { it.y } / pts.size)
    }

    private fun aireSignee(pts: List<Pt>): Double {
        var s = 0.0
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            s += a.x * b.y - b.x * a.y
        }
        return s / 2.0
    }

    private fun signe(p: Pt, a: Pt, b: Pt): Double =
        (p.x - b.x) * (a.y - b.y) - (a.x - b.x) * (p.y - b.y)

    private fun pointDansTriangle(p: Pt, a: Pt, b: Pt, c: Pt): Boolean {
        val d1 = signe(p, a, b)
        val d2 = signe(p, b, c)
        val d3 = signe(p, c, a)
        val neg = d1 < -1e-9 || d2 < -1e-9 || d3 < -1e-9
        val pos = d1 > 1e-9 || d2 > 1e-9 || d3 > 1e-9
        return !(neg && pos)
    }

    /** Triangulation par oreilles (fonctionne aussi pour un polygone concave simple). */
    private fun trianguler(pts: List<Pt>): List<Triple<Int, Int, Int>> {
        val n = pts.size
        if (n < 3) return emptyList()
        val aire = aireSignee(pts)
        if (abs(aire) < 1e-9) return emptyList()
        val indices = MutableList(n) { it }
        if (aire < 0.0) indices.reverse()

        val resultat = mutableListOf<Triple<Int, Int, Int>>()
        var garde = 0
        val gardeMax = n * n + 16
        while (indices.size > 3 && garde < gardeMax) {
            garde++
            var trouve = false
            for (i in indices.indices) {
                val ia = indices[(i - 1 + indices.size) % indices.size]
                val ib = indices[i]
                val ic = indices[(i + 1) % indices.size]
                val a = pts[ia]
                val b = pts[ib]
                val c = pts[ic]
                val cross = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
                if (cross <= 1e-9) continue
                var contient = false
                for (j in indices) {
                    if (j == ia || j == ib || j == ic) continue
                    if (pointDansTriangle(pts[j], a, b, c)) {
                        contient = true
                        break
                    }
                }
                if (contient) continue
                resultat.add(Triple(ia, ib, ic))
                indices.removeAt(i)
                trouve = true
                break
            }
            if (!trouve) {
                // Sommet colinéaire ou configuration dégénérée : on retire un point aligné
                var retire = false
                for (i in indices.indices) {
                    val ia = indices[(i - 1 + indices.size) % indices.size]
                    val ib = indices[i]
                    val ic = indices[(i + 1) % indices.size]
                    val a = pts[ia]
                    val b = pts[ib]
                    val c = pts[ic]
                    val cross = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
                    if (abs(cross) <= 1e-9) {
                        indices.removeAt(i)
                        retire = true
                        break
                    }
                }
                if (!retire) break
            }
        }
        if (indices.size == 3) {
            val a = pts[indices[0]]
            val b = pts[indices[1]]
            val c = pts[indices[2]]
            val cross = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
            if (cross > 1e-9) resultat.add(Triple(indices[0], indices[1], indices[2]))
        }
        return resultat
    }
}
