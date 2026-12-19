package fr.fh.plan3d.floorplan

import fr.fh.plan3d.model.Correction
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Wall
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Paramètres du nettoyage du plan 2D propre (§ 7.7, EF-60 à EF-65).
 */
data class CleanOptions(
    val orthogonaliser: Boolean = true,
    val toleranceAngleDeg: Double = 3.0,   // angle entre 87 et 93 -> forcé à 90
    val parallelismeDeg: Double = 3.0,
    val alignerGlobal: Boolean = true,
    val minSegmentM: Double = 0.10,
    val compensation: Boolean = true,
    val seuilAlerteCm: Double = 5.0,
    val seuilAlerteDeg: Double = 3.0
)

/**
 * Résultat du nettoyage.
 * Convention des mesures : pour les types d'angle (orthogonalisation, parallelisme, alignement)
 * `avant` et `apres` sont des angles en degrés (valeur absolue de l'angle ou de la rotation) ;
 * pour les translations et compensations (fusion, compensation) ils sont exprimés en centimètres.
 */
data class CleanResult(
    val murs: List<Wall>,                 // polygone fermé, ordonné
    val corrections: List<Correction>,    // corrections appliquées automatiquement
    val propositions: List<Correction>,   // corrections > seuil, NON appliquées (appliquee = false), à proposer à l'utilisateur
    val ecartBouclageInitialCm: Double,
    val ecartBouclageFinalCm: Double,
    val surfaceM2: Double,
    val perimetreM: Double
)

object FloorplanCleaner {

    // Types normalisés des corrections (utilisés dans le JSON natif et l'UI).
    const val TYPE_ORTHO = "orthogonalisation"
    const val TYPE_PARALLELE = "parallelisme"
    const val TYPE_ALIGNEMENT = "alignement"
    const val TYPE_FUSION = "fusion"
    const val TYPE_COMPENSATION = "compensation"

    /** Polygone fermé : murs i -> i+1 pour i dans 0..n-1 (n murs, le dernier revient au premier sommet). */
    fun polygoneDepuisSommets(sommets: List<Pt>): List<Wall> {
        val bruts = nettoyerSommetsNuls(sommets)
        // Sommets utiles : doublons consécutifs retirés, sommet final identique au premier retiré.
        val pts = ArrayList<Pt>()
        for (p in bruts) if (pts.isEmpty() || dist(pts.last(), p) > 1e-9) pts.add(p)
        if (pts.size > 1 && dist(pts.first(), pts.last()) < 1e-9) pts.removeAt(pts.size - 1)
        val n = pts.size
        if (n < 2) return emptyList()
        val res = ArrayList<Wall>(n)
        for (i in 0 until n) {
            val a = pts[i]
            val b = pts[(i + 1) % n]
            res.add(Wall(id = "m${i + 1}", debut = a, fin = b))
        }
        return res
    }

    /** Nettoie directement une liste de sommets (contour fermé implicitement). */
    fun nettoyerSommets(sommets: List<Pt>, opts: CleanOptions = CleanOptions()): CleanResult {
        val pts = nettoyerSommetsNuls(sommets)
        // Une liste de sommets décrit un contour fermé : si le dernier ne répète pas le premier,
        // on ajoute le sommet de fermeture (aucun écart de bouclage initial).
        val fermes = if (pts.size >= 2 && dist(pts.first(), pts.last()) > 1e-9) pts + pts.first() else pts
        return nettoyerDepuisPoints(fermes, opts)
    }

    /** Nettoyage complet d'une liste de murs (brute, éventuellement ouverte). */
    fun nettoyer(murs: List<Wall>, opts: CleanOptions = CleanOptions()): CleanResult {
        // (a) On reconstruit la suite de sommets à partir des murs. Un trou entre la fin d'un mur
        // et le début du suivant est considéré comme déjà fermé par la géométrie (on garde les
        // commencements de murs), et le dernier sommet est relié au premier.
        val pts = ArrayList<Pt>()
        for (m in murs) {
            if (pts.isEmpty() || dist(pts.last(), m.debut) > 1e-9) pts.add(m.debut)
        }
        // Le contour est défini par les débuts de murs (boucle implicite). La fin du dernier mur
        // sert uniquement à mesurer l'écart de bouclage (avant compensation).
        return nettoyerDepuisPoints(pts, opts, murs.lastOrNull()?.fin)
    }

    /** Surface du polygone (formule du lacet, valeur absolue). */
    fun surface(murs: List<Wall>): Double {
        if (murs.size < 3) return 0.0
        var s = 0.0
        for (m in murs) s += m.debut.x * m.fin.y - m.fin.x * m.debut.y
        return abs(s) / 2.0
    }

    /** Périmètre (somme des longueurs des murs). */
    fun perimetre(murs: List<Wall>): Double = murs.sumOf { it.longueur() }

    // ---------------------------------------------------------------------------------------
    // Implémentation interne
    // ---------------------------------------------------------------------------------------

    private fun nettoyerSommetsNuls(sommets: List<Pt>): List<Pt> =
        sommets.filter { it.x.isFinite() && it.y.isFinite() }

    private fun dist(a: Pt, b: Pt): Double = hypot(a.x - b.x, a.y - b.y)

    private fun ecartCm(a: Pt, b: Pt): Double = dist(a, b) * 100.0

    private fun arrondi2(v: Double): Double = Math.round(v * 100.0) / 100.0

    private fun normDeg(a: Double): Double {
        var x = a % 360.0
        if (x < 0) x += 360.0
        return x
    }

    /** Écart signé entre deux directions modulo 90°, dans [-45, 45]. */
    private fun ecartModulo90(aDeg: Double, bDeg: Double): Double {
        var d = (aDeg - bDeg) % 90.0
        if (d > 45.0) d -= 90.0
        if (d < -45.0) d += 90.0
        return d
    }

    /** Écart signé modulo 180° dans [-90, 90] (parallélisme, colinéarité). */
    private fun ecartModulo180(aDeg: Double, bDeg: Double): Double {
        var d = (aDeg - bDeg) % 180.0
        if (d > 90.0) d -= 180.0
        if (d < -90.0) d += 180.0
        return d
    }

    private class Trace(
        val corrections: MutableList<Correction> = mutableListOf(),
        val propositions: MutableList<Correction> = mutableListOf()
    ) {
        fun ajoute(type: String, avant: Double, apres: Double, desc: String) {
            corrections.add(Correction(type, arrondi2(avant), arrondi2(apres), true, desc))
        }

        fun propose(type: String, avant: Double, apres: Double, desc: String) {
            propositions.add(Correction(type, arrondi2(avant), arrondi2(apres), false, desc))
        }
    }

    /**
     * Cœur du nettoyage. `points` est une suite de sommets fermée : le dernier élément répète le
     * premier. Les sommets de travail sont `pts[0 until n]` et les murs sont i -> i+1 mod n.
     */
    private fun nettoyerDepuisPoints(points: List<Pt>, opts: CleanOptions, finBrute: Pt? = null): CleanResult {
        val trace = Trace()
        if (points.isEmpty()) {
            return CleanResult(emptyList(), emptyList(), emptyList(), 0.0, 0.0, 0.0, 0.0)
        }
        // (a) fermeture du polygone + suppression des doublons consécutifs.
        val pts = ArrayList<Pt>()
        for (p in points) if (pts.isEmpty() || dist(pts.last(), p) > 1e-9) pts.add(p)
        if (pts.size > 1 && dist(pts.first(), pts.last()) < 1e-9) pts.removeAt(pts.size - 1)
        val n = pts.size
        if (n < 3) {
            val murs = polygoneDepuisSommets(pts)
            return CleanResult(murs, emptyList(), emptyList(), 0.0, 0.0, surface(murs), perimetre(murs))
        }
        val p = DoubleArray(n * 2)
        for (i in 0 until n) {
            p[2 * i] = pts[i].x
            p[2 * i + 1] = pts[i].y
        }

        // Écart de bouclage initial : vecteur de la fin brute du dernier mur vers le premier sommet.
        // Ce vecteur est réparti sur tous les murs à l'étape (f) et suit la rotation d'alignement.
        var gx = 0.0
        var gy = 0.0
        if (finBrute != null) {
            val dx = pts[0].x - finBrute.x
            val dy = pts[0].y - finBrute.y
            if (hypot(dx, dy) > 1e-9) { gx = dx; gy = dy }
        }
        val ecartInitialCm = hypot(gx, gy) * 100.0

        // (b) Alignement global : orientation dominante modulo 90° calée sur l'axe X.
        if (opts.alignerGlobal) {
            var total = 0.0
            for (i in 0 until n) {
                val j = (i + 1) % n
                total += hypot(p[2 * j] - p[2 * i], p[2 * j + 1] - p[2 * i + 1])
            }
            val dominante = orientationDominante(p, n)
            // Direction dominante modulo 90°, ramenée dans [-45, 45].
            val rot = ecartModulo90(dominante, 0.0)
            // La rotation globale ne modifie ni les longueurs ni les angles relatifs : elle est
            // toujours appliquée (ce n'est pas une alteration de cote ou d'angle entre murs).
            if (total > 0.0 && abs(rot) > 0.05) {
                val rad = Math.toRadians(-rot)
                val c = cos(rad)
                val s = sin(rad)
                for (i in 0 until n) {
                    val x = p[2 * i]
                    val y = p[2 * i + 1]
                    p[2 * i] = x * c - y * s
                    p[2 * i + 1] = x * s + y * c
                }
                val gxRot = gx * c - gy * s
                val gyRot = gx * s + gy * c
                gx = gxRot; gy = gyRot
                trace.ajoute(
                    TYPE_ALIGNEMENT, abs(rot), 0.0,
                    String.format(java.util.Locale.ROOT,
                        "Rotation globale de %.2f deg pour caler l'orientation dominante sur l'axe X (avant : %.2f deg)",
                        abs(rot), rot)
                )
            }
        }

        // Section efficace : angle par sommet. Pour le sommet i, les murs arrivée (i-1 -> i) et
        // départ (i -> i+1) doivent être perpendiculaires (90° ou 270° selon l'orientation du contour).
        if (opts.orthogonaliser) {
            val orient = orientationContour(p, n)
            if (orient != 0) {
                val verrouilles = HashSet<Int>()
                var passe = 0
                while (passe < 8) {
                    var bouge = false
                    for (i in 0 until n) {
                        if (i in verrouilles) continue
                        val r = alignerSommet(p, i, n, orient, opts, trace, passe == 0)
                        if (r == 1) bouge = true
                        if (r == 2) verrouilles.add(i)
                    }
                    passe++
                    if (!bouge) break
                }
            }
        }

        // (d) Parallélisme : un ajustement global rendu simple => chaque mur est ramené à la
        // direction dominante de sa famille (les deux familles orthogonales sont déjà calées).
        // On applique une rotation de chaque mur autour de son milieu si l'écart est sous le seuil ;
        // sinon on propose. Cette rotation déplace les deux sommets du mur ; on itère de façon
        // bornée pour converger.
        if (opts.parallelismeDeg > 0.0) {
            val orient = orientationContour(p, n)
            if (orient != 0) {
                for (pass in 0 until 2) {
                    var modifie = false
                    for (i in 0 until n) {
                        val j = (i + 1) % n
                        var dx = p[2 * j] - p[2 * i]
                        var dy = p[2 * j + 1] - p[2 * i + 1]
                        val l = hypot(dx, dy)
                        if (l < 1e-9) continue
                        var a = normDeg(Math.toDegrees(atan2(dy, dx)))
                        // Direction cible : multiple de 90° le plus proche.
                        val cible = (Math.round(a / 90.0) * 90.0)
                        var delta = a - cible
                        if (delta > 180) delta -= 360
                        if (delta < -180) delta += 360
                        if (abs(delta) < 0.05) continue
                        // On ne touche que les écarts dans la tolérance de parallélisme, et dans
                        // le seuil d'alerte angulaire (EF-65).
                        if (abs(delta) > opts.parallelismeDeg || abs(delta) > opts.seuilAlerteDeg) {
                            if (pass == 0) trace.propose(
                                TYPE_PARALLELE, abs(delta), 0.0,
                                String.format(java.util.Locale.ROOT,
                                    "Mur %d : ecart de %.2f deg a la direction d'axe, au-dela du seuil de %.1f deg",
                                    i + 1, abs(delta), opts.parallelismeDeg)
                            )
                            continue
                        }
                        // Rotation du mur autour de son milieu, puis correction des deux sommets
                        // par moitié : le sommet partagé n'est déplacé que d'une fraction.
                        val rad = Math.toRadians(-delta)
                        val c = cos(rad)
                        val s = sin(rad)
                        val mx = (p[2 * i] + p[2 * j]) / 2.0
                        val my = (p[2 * i + 1] + p[2 * j + 1]) / 2.0
                        val nx1 = mx + (p[2 * i] - mx) * c - (p[2 * i + 1] - my) * s
                        val ny1 = my + (p[2 * i] - mx) * s + (p[2 * i + 1] - my) * c
                        val nx2 = mx + (p[2 * j] - mx) * c - (p[2 * j + 1] - my) * s
                        val ny2 = my + (p[2 * j] - mx) * s + (p[2 * j + 1] - my) * c
                        // Déplacement max des deux sommets.
                        val depMax = maxOf(hypot(nx1 - p[2 * i], ny1 - p[2 * i + 1]),
                            hypot(nx2 - p[2 * j], ny2 - p[2 * j + 1])) * 100.0
                        if (depMax > opts.seuilAlerteCm) {
                            if (pass == 0) trace.propose(
                                TYPE_PARALLELE, abs(delta), 0.0,
                                String.format(java.util.Locale.ROOT,
                                    "Mur %d : ecart de %.2f deg, deplacement de %.1f cm au-dela du seuil de %.1f cm",
                                    i + 1, abs(delta), depMax, opts.seuilAlerteCm)
                            )
                            continue
                        }
                        p[2 * i] = nx1; p[2 * i + 1] = ny1
                        p[2 * j] = nx2; p[2 * j + 1] = ny2
                        modifie = true
                        a = normDeg(Math.toDegrees(atan2(ny2 - ny1, nx2 - nx1)))
                        val apres = abs(ecartModulo90(a, cible))
                        if (pass == 0) trace.ajoute(
                            TYPE_PARALLELE, abs(delta), apres,
                            String.format(java.util.Locale.ROOT,
                                "Mur %d rendu parallele aux axes : %.2f deg vers %.2f deg",
                                i + 1, abs(delta), apres)
                        )
                    }
                    if (!modifie) break
                }
            }
        }

        // (e) Fusion des segments colinéaires et suppression des segments trop courts.
        var sommets = ArrayList<Pt>()
        for (i in 0 until n) sommets.add(Pt(p[2 * i], p[2 * i + 1]))
        val apresFusion = fusionnerEtNettoyer(sommets, opts, trace, ferme = true)
        sommets = ArrayList(apresFusion)

        // (f) Compensation de fermeture : l'écart résiduel est réparti sur tous les segments.
        var m = sommets.size
        if (m < 3) {
            val murs = polygoneDepuisSommets(sommets)
            return CleanResult(murs, trace.corrections, trace.propositions,
                ecartInitialCm, 0.0, surface(murs), perimetre(murs))
        }
        val ecartFinalCm = compenser(sommets, opts, trace, gx, gy)
        m = sommets.size

        val murs = ArrayList<Wall>(m)
        for (i in 0 until m) {
            val a = sommets[i]
            val b = sommets[(i + 1) % m]
            murs.add(Wall(id = "m${i + 1}", debut = Pt(arrondi6(a.x), arrondi6(a.y)),
                fin = Pt(arrondi6(b.x), arrondi6(b.y))))
        }
        val surf = surface(murs)
        return CleanResult(murs, trace.corrections, trace.propositions,
            arrondi2(ecartInitialCm), arrondi2(ecartFinalCm), surf, perimetre(murs))
    }

    private fun arrondi6(v: Double): Double = Math.round(v * 1e6) / 1e6

    /** Orientation dominante (modulo 90°) : bin de 1° le plus lourd pondéré par les longueurs. */
    private fun orientationDominante(p: DoubleArray, n: Int): Double {
        val poids = DoubleArray(90)
        for (i in 0 until n) {
            val j = (i + 1) % n
            val dx = p[2 * j] - p[2 * i]
            val dy = p[2 * j + 1] - p[2 * i + 1]
            val l = hypot(dx, dy)
            if (l < 1e-9) continue
            val a = normDeg(Math.toDegrees(atan2(dy, dx)))
            val b = floor(a).toInt().coerceIn(0, 359) % 90
            poids[b] += l
        }
        var meilleur = 0
        for (k in 1..89) if (poids[k] > poids[meilleur]) meilleur = k
        // Moyenne circulaire des longueurs dans le bin gagnant et ses voisins (affinage).
        var sx = 0.0
        var sy = 0.0
        for (i in 0 until n) {
            val j = (i + 1) % n
            val dx = p[2 * j] - p[2 * i]
            val dy = p[2 * j + 1] - p[2 * i + 1]
            val l = hypot(dx, dy)
            if (l < 1e-9) continue
            val a = normDeg(Math.toDegrees(atan2(dy, dx)))
            val b = floor(a).toInt().coerceIn(0, 359) % 90
            if (b == meilleur) {
                val rad = Math.toRadians(a * 4.0)
                sx += l * cos(rad)
                sy += l * sin(rad)
            }
        }
        if (abs(sx) < 1e-12 && abs(sy) < 1e-12) return meilleur.toDouble()
        var deg = Math.toDegrees(atan2(sy, sx)) / 4.0
        deg = normDeg(deg)
        return deg
    }

    /** Orientation du contour : +1 si anti-horaire (aire signée > 0), -1 si horaire, 0 si indéterminé. */
    private fun orientationContour(p: DoubleArray, n: Int): Int {
        var s = 0.0
        for (i in 0 until n) {
            val j = (i + 1) % n
            s += p[2 * i] * p[2 * j + 1] - p[2 * j] * p[2 * i + 1]
        }
        return when {
            s > 1e-9 -> 1
            s < -1e-9 -> -1
            else -> 0
        }
    }

    /**
     * Aligne le sommet i pour que l'angle entre les murs (i-1 -> i) et (i -> i+1) soit droit.
     * Le virage signé (a2 - a1) vaut +90° pour un contour anti-horaire et -90° pour un contour
     * horaire. On tourne le mur sortant autour du sommet i : le sommet partagé i se déplace (et
     * le sommet i+1 aussi), le mur précédent n'est pas tourné.
     * Retourne 0 si rien à faire, 1 si corrigé, 2 si bloqué (proposé à l'utilisateur).
     */
    private fun alignerSommet(
        p: DoubleArray, i: Int, n: Int, orient: Int, opts: CleanOptions, trace: Trace, tracer: Boolean
    ): Int {
        val prev = (i - 1 + n) % n
        val next = (i + 1) % n
        val ax = p[2 * prev]; val ay = p[2 * prev + 1]
        val bx = p[2 * i]; val by = p[2 * i + 1]
        val cx = p[2 * next]; val cy = p[2 * next + 1]
        val v1x = bx - ax; val v1y = by - ay
        val v2x = cx - bx; val v2y = cy - by
        val l1 = hypot(v1x, v1y)
        val l2 = hypot(v2x, v2y)
        if (l1 < 1e-9 || l2 < 1e-9) return 0
        val a1 = Math.toDegrees(atan2(v1y, v1x))
        val a2 = Math.toDegrees(atan2(v2y, v2x))
        // Virage signé dans ]-180, 180].
        var virage = normDeg(a2 - a1)
        if (virage > 180.0) virage -= 360.0
        val cible = if (orient > 0) 90.0 else -90.0
        val d = virage - cible
        if (abs(d) < 0.05) return 0
        if (abs(d) > opts.toleranceAngleDeg) return 0
        val interieur = if (orient > 0) normDeg(virage) else normDeg(-virage)
        // Rotation du mur sortant autour de i, de -d pour ramener le virage à la cible.
        val rad = Math.toRadians(-d)
        val c = cos(rad)
        val s = sin(rad)
        val nx = bx + v2x * c - v2y * s
        val ny = by + v2x * s + v2y * c
        // Variation de la cote du mur sortant (longueur avant / apres).
        val dep = abs(hypot(nx - bx, ny - by) - l2) * 100.0
        val avantDeg = abs(d)
        val apresDeg = abs(ecartModulo90(normDeg(Math.toDegrees(atan2(ny - by, nx - bx)) - a1), 90.0))
        if (dep > opts.seuilAlerteCm || avantDeg > opts.seuilAlerteDeg) {
            if (tracer) {
                trace.propose(
                    TYPE_ORTHO, avantDeg, apresDeg,
                    String.format(java.util.Locale.ROOT,
                        "Sommet %d : angle %.2f deg a ramener a 90 deg ; variation de cote %.1f cm, seuil %.1f cm / %.1f deg",
                        i + 1, interieur, dep, opts.seuilAlerteCm, opts.seuilAlerteDeg)
                )
            }
            return 2
        }
        p[2 * next] = nx
        p[2 * next + 1] = ny
        if (tracer) {
            trace.ajoute(
                TYPE_ORTHO, avantDeg, apresDeg,
                String.format(java.util.Locale.ROOT,
                    "Sommet %d : angle %.2f deg force a 90 deg (variation de cote %.1f cm)",
                    i + 1, interieur, dep)
            )
        }
        return 1
    }

    /**
     * Fusionne les segments colinéaires (direction à 0,5° et écart < 2 cm) puis supprime les
     * sommets qui créent un segment plus court que minSegmentM.
     */
    private fun fusionnerEtNettoyer(sommetsIn: List<Pt>, opts: CleanOptions, trace: Trace, ferme: Boolean): List<Pt> {
        val s = ArrayList(sommetsIn)
        var modifie = true
        var garde = 0
        while (modifie && s.size > 3 && garde < 50) {
            modifie = false
            garde++
            // Fusion d'un sommet dont les deux murs adjacents sont colinéaires. Pour un contour
            // ouvert, on ne touche pas aux extrémités (le sommet 0 et le sommet de bouclage).
            for (i in s.indices) {
                val m = s.size
                if (m <= 3) break
                if (!ferme && i == 0) continue
                val a = s[(i - 1 + m) % m]
                val b = s[i]
                val c = s[(i + 1) % m]
                val ux = b.x - a.x; val uy = b.y - a.y
                val vx = c.x - b.x; val vy = c.y - b.y
                val lu = hypot(ux, uy); val lv = hypot(vx, vy)
                if (lu < 1e-9 || lv < 1e-9) continue
                val ang = ecartModulo180(Math.toDegrees(atan2(uy, ux)), Math.toDegrees(atan2(vy, vx)))
                if (abs(ang) > 0.5) continue
                // Écart perpendiculaire du sommet b à la droite ac, en cm.
                val wx = c.x - a.x; val wy = c.y - a.y
                val lw = hypot(wx, wy)
                if (lw < 1e-9) continue
                val ecart = abs(wx * (b.y - a.y) - wy * (b.x - a.x)) / lw * 100.0
                if (ecart >= 2.0) continue
                // Les deux murs doivent être dans le même sens (sinon c'est un demi-tour).
                if (ux * vx + uy * vy < 0) continue
                s.removeAt(i)
                trace.ajoute(
                    TYPE_FUSION, ecart, 0.0,
                    String.format(java.util.Locale.ROOT,
                        "Fusion de deux segments colineaires (ecart %.2f cm) : sommet intermediaire supprime", ecart)
                )
                modifie = true
                break
            }
            if (modifie) continue
            // Suppression des segments plus courts que minSegmentM : on retire le sommet de départ
            // du segment trop court, ce qui raccorde le segment précédent au suivant.
            if (opts.minSegmentM > 0.0) {
                val m = s.size
                for (i in 0 until m) {
                    if (s.size <= 3) break
                    // Pour un contour ouvert, l'arête (dernier sommet -> premier) est l'écart de
                    // bouclage, pas un mur : on ne la traite pas comme un artefact.
                    if (!ferme && (i + 1) % s.size == 0) continue
                    val a = s[i]
                    val b = s[(i + 1) % s.size]
                    val l = dist(a, b)
                    if (l < opts.minSegmentM) {
                        val ecart = l * 100.0
                        s.removeAt((i + 1) % s.size)
                        trace.ajoute(
                            TYPE_FUSION, ecart, 0.0,
                            String.format(java.util.Locale.ROOT,
                                "Segment de %.1f cm inferieur a %.0f cm supprime (artefact)", ecart, opts.minSegmentM * 100)
                        )
                        modifie = true
                        break
                    }
                }
            }
        }
        // Suppression des doublons résiduels.
        val res = ArrayList<Pt>()
        for (p in s) if (res.isEmpty() || dist(res.last(), p) > 1e-9) res.add(p)
        if (res.size > 1 && dist(res.first(), res.last()) < 1e-9) res.removeAt(res.size - 1)
        return res
    }

    /**
     * Compensation de fermeture : le vecteur d'écart (gx, gy), de la fin brute du dernier mur vers
     * le premier sommet, est réparti sur tous les segments proportionnellement à leur longueur
     * (déplacement cumulé). Retourne l'écart résiduel final en cm (0 si appliquée, écart initial
     * si désactivée ou proposée).
     */
    private fun compenser(s: MutableList<Pt>, opts: CleanOptions, trace: Trace, gx: Double, gy: Double): Double {
        val n = s.size
        if (n < 3) return 0.0
        val ecart = hypot(gx, gy)
        if (ecart < 1e-9) return 0.0
        val ecartCm = ecart * 100.0
        if (!opts.compensation) return ecartCm
        // Longueurs des segments du contour (n segments, y compris la fermeture).
        val longueurs = DoubleArray(n)
        var total = 0.0
        for (i in 0 until n) {
            val j = (i + 1) % n
            val l = hypot(s[j].x - s[i].x, s[j].y - s[i].y)
            longueurs[i] = l
            total += l
        }
        if (total < 1e-9) return ecartCm
        // Déplacement maximal subi par un segment (si un seul mur absorbait tout l'écart).
        var maxPart = 0.0
        for (l in longueurs) maxPart = maxOf(maxPart, l / total)
        val depMaxCm = ecartCm * maxPart
        if (depMaxCm > opts.seuilAlerteCm) {
            trace.propose(
                TYPE_COMPENSATION, ecartCm, ecartCm,
                String.format(java.util.Locale.ROOT,
                    "Compensation de fermeture : ecart de %.2f cm (deplacement max %.1f cm) au-dela du seuil de %.1f cm, non appliquee",
                    ecartCm, depMaxCm, opts.seuilAlerteCm)
            )
            return ecartCm
        }
        var cumul = 0.0
        for (i in 1 until n) {
            cumul += longueurs[i - 1]
            val f = cumul / total
            val p = s[i]
            s[i] = Pt(p.x + gx * f, p.y + gy * f)
        }
        trace.ajoute(
            TYPE_COMPENSATION, ecartCm, 0.0,
            String.format(java.util.Locale.ROOT,
                "Compensation de fermeture : ecart de %.2f cm reparti sur %d segments proportionnellement a leur longueur",
                ecartCm, n)
        )
        return 0.0
    }
}

/**
 * Classification EF-53 des ouvertures à partir de leurs dimensions.
 * - touche le sol + hauteur 1,90..2,30 + largeur 0,60..1,60 -> porte ;
 * - ne touche pas le sol + allège 0,40..1,40 -> fenetre ;
 * - touche le sol + hauteur > 2,00 + largeur > 1,60 -> baie ;
 * - sinon ouverture.
 */
object OuvertureClassifier {
    fun classer(toucheSol: Boolean, hauteurM: Double, largeurM: Double, allegeM: Double): String {
        if (toucheSol) {
            if (hauteurM > 2.00 && largeurM > 1.60) return "baie"
            if (hauteurM in 1.90..2.30 && largeurM in 0.60..1.60) return "porte"
            return "ouverture"
        }
        if (allegeM in 0.40..1.40) return "fenetre"
        return "ouverture"
    }
}
