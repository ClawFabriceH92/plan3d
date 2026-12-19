package fr.fh.plan3d.export

import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Poi
import fr.fh.plan3d.model.Wall
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Export SVG 1.1 du plan 2D d'une pièce (EF-66, EF-67, EF-164).
 * Unité : millimètre (1 m = 1000 mm), viewBox calé sur la pièce avec marge.
 * Groupes : murs, ouvertures, cotes, textes, points.
 */
object PlanSvg {

    private const val MM = 1000.0
    private const val MARGE_M = 1.15

    fun exporter(piece: Piece, avecCotes: Boolean = true): String {
        val murs = piece.murs
        // Bornes de la pièce (murs + points d'intérêt), repli sur un carré de 1 m si vide.
        var minX = Double.MAX_VALUE; var maxX = -Double.MAX_VALUE
        var minY = Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
        fun ajoute(x: Double, y: Double) {
            if (!x.isFinite() || !y.isFinite()) return
            minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
        }
        for (m in murs) { ajoute(m.debut.x, m.debut.y); ajoute(m.fin.x, m.fin.y) }
        for (p in piece.pointsInteret) { ajoute(p.x, p.y) }
        if (minX == Double.MAX_VALUE) { minX = 0.0; maxY = 0.0; maxX = 1.0; minY = 1.0 }
        val largeurM = max(1.0, maxX - minX)
        val hauteurM = max(1.0, maxY - minY)
        val w = (largeurM + 2 * MARGE_M) * MM
        val h = (hauteurM + 2 * MARGE_M) * MM

        fun sx(x: Double): Double = (x - minX + MARGE_M) * MM
        fun sy(y: Double): Double = (maxY - y + MARGE_M) * MM

        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append(String.format(Locale.ROOT,
            "<svg xmlns=\"http://www.w3.org/2000/svg\" version=\"1.1\" width=\"%smm\" height=\"%smm\" viewBox=\"0 0 %s %s\">\n",
            n(w), n(h), n(w), n(h)))
        sb.append("<title>").append(esc(piece.nom.ifEmpty { "Pièce" })).append("</title>\n")
        sb.append("<desc>Plan 2D Plan3D, unités en millimètres</desc>\n")
        sb.append("<rect x=\"0\" y=\"0\" width=\"").append(n(w)).append("\" height=\"").append(n(h))
            .append("\" fill=\"#ffffff\"/>\n")

        // ---- Murs ----
        sb.append("<g id=\"murs\">\n")
        for (m in murs) {
            val ep = (if (m.epaisseurM.isFinite() && m.epaisseurM > 0) m.epaisseurM else 0.10) * MM
            val trait = max(60.0, min(300.0, ep))
            val dash = if (m.statut == "extrapole") " stroke-dasharray=\"120 80\"" else ""
            sb.append(String.format(Locale.ROOT,
                "  <line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#1f2937\" stroke-width=\"%s\" stroke-linecap=\"square\"%s/>\n",
                n(sx(m.debut.x)), n(sy(m.debut.y)), n(sx(m.fin.x)), n(sy(m.fin.y)), n(trait), dash))
        }
        sb.append("</g>\n")

        // ---- Ouvertures ----
        sb.append("<g id=\"ouvertures\">\n")
        for (o in piece.ouvertures) {
            val mur = piece.mur(o.murId) ?: murs.firstOrNull() ?: continue
            sb.append(ouvertureSvg(o, mur, piece, "  ", ::sx, ::sy))
        }
        sb.append("</g>\n")

        // ---- Cotes ----
        sb.append("<g id=\"cotes\">\n")
        if (avecCotes) {
            for (m in murs) sb.append(coteSvg(m, murs, "  ", ::sx, ::sy))
        }
        sb.append("</g>\n")

        // ---- Textes (surface, périmètre, hauteur, échelle, nord, avertissement) ----
        sb.append("<g id=\"textes\">\n")
        val surf = piece.surfaceM2()
        val perim = piece.perimetreM()
        val x0 = MARGE_M * MM * 0.35
        var ty = 340.0
        sb.append(String.format(Locale.ROOT,
            "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"170\" fill=\"#111827\">%s</text>\n",
            n(x0), n(ty), esc(piece.nom.ifEmpty { "Pièce" })))
        ty += 210
        sb.append(String.format(Locale.ROOT,
            "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"140\" fill=\"#111827\">Surface : %s m²</text>\n",
            n(x0), n(ty), fr2(surf)))
        ty += 190
        sb.append(String.format(Locale.ROOT,
            "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"140\" fill=\"#111827\">Périmètre : %s m</text>\n",
            n(x0), n(ty), fr2(perim)))
        ty += 190
        sb.append(String.format(Locale.ROOT,
            "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"140\" fill=\"#111827\">Hauteur : %s m</text>\n",
            n(x0), n(ty), fr2(piece.hauteurM)))
        ty += 190
        sb.append(String.format(Locale.ROOT,
            "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"120\" fill=\"#6b7280\">Cotes indicatives, ne constitue pas un mesurage légal</text>\n",
            n(x0), n(ty)))

        // Échelle graphique : 1 m.
        val ex = x0
        val ey = h - 260.0
        sb.append(String.format(Locale.ROOT,
            "  <line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#111827\" stroke-width=\"30\"/>\n",
            n(ex), n(ey), n(ex + MM), n(ey)))
        for (i in 0..2) {
            val xx = ex + i * MM / 2.0
            sb.append(String.format(Locale.ROOT,
                "  <line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#111827\" stroke-width=\"20\"/>\n",
                n(xx), n(ey - 60), n(xx), n(ey + 60)))
        }
        sb.append(String.format(Locale.ROOT,
            "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"120\" fill=\"#111827\">0</text>\n",
            n(ex - 20), n(ey + 190)))
        sb.append(String.format(Locale.ROOT,
            "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"120\" fill=\"#111827\">1 m</text>\n",
            n(ex + MM - 60), n(ey + 190)))

        // Flèche du nord (EF-120) si une info nord existe.
        val nord = piece.nord
        if (nord != null) {
            val cx = w - 420.0
            val cy = 480.0
            val ang = Math.toRadians(nord.angleAxeXDeg)
            // L'angle de l'axe X par rapport au nord : la flèche est l'opposé de la rotation.
            val dx = sin(ang)
            val dy = -cos(ang)
            val px = -dy
            val py = dx
            val pointeX = cx + dx * 190
            val pointeY = cy + dy * 190
            val gx = cx - dx * 110
            val gy = cy - dy * 110
            sb.append(String.format(Locale.ROOT,
                "  <polygon points=\"%s,%s %s,%s %s,%s %s,%s\" fill=\"#111827\"/>\n",
                n(pointeX), n(pointeY),
                n(gx + px * 70), n(gy + py * 70),
                n(cx), n(cy),
                n(gx - px * 70), n(gy - py * 70)))
            val ref = if (nord.reference == "geographique") "N géographique" else "N magnétique"
            val approx = if (nord.statut != "fiable") " (approximatif)" else ""
            sb.append(String.format(Locale.ROOT,
                "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"120\" text-anchor=\"middle\" fill=\"#111827\">%s%s</text>\n",
                n(cx), n(pointeY + 190), esc(ref), esc(approx)))
            sb.append(String.format(Locale.ROOT,
                "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"110\" text-anchor=\"middle\" fill=\"#6b7280\">%s deg</text>\n",
                n(cx), n(pointeY + 330), fr2(nord.angleAxeXDeg)))
        }
        sb.append("</g>\n")

        // ---- Points d'intérêt + légende ----
        sb.append("<g id=\"points\">\n")
        val typesPresents = LinkedHashMap<String, Int>()
        for (p in piece.pointsInteret) {
            val estValide = p.statut == "valide"
            val couleur = if (estValide) "#b91c1c" else "#9ca3af"
            val cx = sx(p.x)
            val cy = sy(p.y)
            sb.append(String.format(Locale.ROOT,
                "  <circle cx=\"%s\" cy=\"%s\" r=\"85\" fill=\"#ffffff\" stroke=\"%s\" stroke-width=\"28\"/>\n",
                n(cx), n(cy), couleur))
            val code = codePoi(p.type)
            sb.append(String.format(Locale.ROOT,
                "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"100\" text-anchor=\"middle\" fill=\"%s\">%s</text>\n",
                n(cx), n(cy + 35), couleur, esc(code)))
            if (estValide) typesPresents[p.type] = (typesPresents[p.type] ?: 0) + 1
        }
        // Légende en bas à droite, au-dessus de la marge.
        var ly = h - 420.0
        val lx = w - 900.0
        if (typesPresents.isNotEmpty()) {
            sb.append(String.format(Locale.ROOT,
                "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"125\" font-weight=\"bold\" fill=\"#111827\">Légende des points</text>\n",
                n(lx), n(ly)))
            ly += 160
            for ((type, nb) in typesPresents) {
                sb.append(String.format(Locale.ROOT,
                    "  <circle cx=\"%s\" cy=\"%s\" r=\"55\" fill=\"#ffffff\" stroke=\"#b91c1c\" stroke-width=\"22\"/>\n",
                    n(lx + 55), n(ly - 35)))
                sb.append(String.format(Locale.ROOT,
                    "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"90\" text-anchor=\"middle\" fill=\"#b91c1c\">%s</text>\n",
                    n(lx + 55), n(ly), esc(codePoi(type))))
                sb.append(String.format(Locale.ROOT,
                    "  <text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"115\" fill=\"#111827\">%s : %d</text>\n",
                    n(lx + 140), n(ly), esc(type), nb))
                ly += 145
            }
        }
        sb.append("</g>\n")
        sb.append("</svg>\n")
        return sb.toString()
    }

    private fun ouvertureSvg(
        o: Opening, mur: Wall, piece: Piece, indent: String,
        sx: (Double) -> Double, sy: (Double) -> Double
    ): String {
        val l = mur.longueur()
        if (l < 1e-6) return ""
        val w = if (o.largeurM.isFinite() && o.largeurM > 0) min(o.largeurM, l) else 0.0
        if (w <= 0.0) return ""
        val pos = o.positionM.coerceIn(0.0, max(0.0, l - w))
        val a = mur.pointA(pos)
        val b = mur.pointA(pos + w)
        val ux = (b.x - a.x) / w
        val uy = (b.y - a.y) / w
        // Normale orientée vers l'intérieur (vers le centre de la pièce).
        var nx = -uy
        var ny = ux
        val centre = centrePiece(piece)
        val mx = (a.x + b.x) / 2.0
        val my = (a.y + b.y) / 2.0
        if ((centre.x - mx) * nx + (centre.y - my) * ny < 0.0) { nx = -nx; ny = -ny }
        val ep = (if (mur.epaisseurM.isFinite() && mur.epaisseurM > 0) mur.epaisseurM else 0.10) * MM
        val trait = max(60.0, min(300.0, ep))
        val sb = StringBuilder()
        val ax = sx(a.x); val ay = sy(a.y); val bx = sx(b.x); val by = sy(b.y)
        when (o.type) {
            "porte" -> {
                // Arc de débattement : charnière en a, ouvrant vers l'intérieur.
                val ox = sx(a.x + nx * w); val oy = sy(a.y + ny * w)
                val r = w * MM
                // Le sens du balayage SVG (y vers le bas) est l'opposé du signe dans le repère du plan.
                val cross = (b.x - a.x) * ny - (b.y - a.y) * nx
                val sweep = if (cross < 0) 1 else 0
                sb.append(String.format(Locale.ROOT,
                    "%s<path d=\"M %s %s A %s %s 0 0 %d %s %s L %s %s\" fill=\"none\" stroke=\"#374151\" stroke-width=\"35\"/>\n",
                    indent, n(bx), n(by), n(r), n(r), sweep, n(ox), n(oy), n(ax), n(ay)))
                sb.append(String.format(Locale.ROOT,
                    "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#374151\" stroke-width=\"30\"/>\n",
                    indent, n(ax), n(ay), n(ox), n(oy)))
            }
            "fenetre", "baie" -> {
                // Double trait dans l'épaisseur du mur : on masque le mur puis deux traits fins.
                val d = trait / 2.0 - 15.0
                sb.append(String.format(Locale.ROOT,
                    "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#ffffff\" stroke-width=\"%s\"/>\n",
                    indent, n(ax), n(ay), n(bx), n(by), n(trait + 20)))
                val ox = nx * d; val oy = ny * d
                sb.append(String.format(Locale.ROOT,
                    "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#1f2937\" stroke-width=\"22\"/>\n",
                    indent, n(sx(a.x + ox)), n(sy(a.y + oy)), n(sx(b.x + ox)), n(sy(b.y + oy))))
                sb.append(String.format(Locale.ROOT,
                    "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#1f2937\" stroke-width=\"22\"/>\n",
                    indent, n(sx(a.x - ox)), n(sy(a.y - oy)), n(sx(b.x - ox)), n(sy(b.y - oy))))
            }
            else -> {
                sb.append(String.format(Locale.ROOT,
                    "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#ffffff\" stroke-width=\"%s\"/>\n",
                    indent, n(ax), n(ay), n(bx), n(by), n(trait + 20)))
                sb.append(String.format(Locale.ROOT,
                    "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#6b7280\" stroke-width=\"25\" stroke-dasharray=\"80 60\"/>\n",
                    indent, n(ax), n(ay), n(bx), n(by)))
            }
        }
        // Cote de largeur de l'ouverture (en cm) au-dessus de l'ouverture.
        val lcm = Math.round(w * 100.0)
        val tx = (sx(mx + nx * 0.22))
        val ty = (sy(my + ny * 0.22))
        sb.append(String.format(Locale.ROOT,
            "%s<text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"105\" text-anchor=\"middle\" fill=\"#374151\">%d cm</text>\n",
            indent, n(tx), n(ty), lcm))
        return sb.toString()
    }

    private fun coteSvg(
        m: Wall, murs: List<Wall>, indent: String,
        sx: (Double) -> Double, sy: (Double) -> Double
    ): String {
        val l = m.longueur()
        if (l < 1e-6) return ""
        val ux = (m.fin.x - m.debut.x) / l
        val uy = (m.fin.y - m.debut.y) / l
        var nx = -uy
        var ny = ux
        // Normale vers l'extérieur du polygone.
        val centre = centreMurs(murs)
        val mx = (m.debut.x + m.fin.x) / 2.0
        val my = (m.debut.y + m.fin.y) / 2.0
        if ((centre.x - mx) * nx + (centre.y - my) * ny > 0.0) { nx = -nx; ny = -ny }
        val off = 0.40
        val ax = m.debut.x + nx * off; val ay = m.debut.y + ny * off
        val bx = m.fin.x + nx * off; val by = m.fin.y + ny * off
        val sb = StringBuilder()
        val x1 = sx(ax); val y1 = sy(ay); val x2 = sx(bx); val y2 = sy(by)
        sb.append(String.format(Locale.ROOT,
            "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#2563eb\" stroke-width=\"22\"/>\n",
            indent, n(x1), n(y1), n(x2), n(y2)))
        // Lignes d'attache vers le mur.
        sb.append(String.format(Locale.ROOT,
            "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#2563eb\" stroke-width=\"14\"/>\n",
            indent, n(x1), n(y1), n(sx(m.debut.x)), n(sy(m.debut.y))))
        sb.append(String.format(Locale.ROOT,
            "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#2563eb\" stroke-width=\"14\"/>\n",
            indent, n(x2), n(y2), n(sx(m.fin.x)), n(sy(m.fin.y))))
        // Coches aux extrémités.
        val px = -ny * 0.10; val py = nx * 0.10
        sb.append(String.format(Locale.ROOT,
            "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#2563eb\" stroke-width=\"26\"/>\n",
            indent, n(sx(ax + px)), n(sy(ay + py)), n(sx(ax - px)), n(sy(ay - py))))
        sb.append(String.format(Locale.ROOT,
            "%s<line x1=\"%s\" y1=\"%s\" x2=\"%s\" y2=\"%s\" stroke=\"#2563eb\" stroke-width=\"26\"/>\n",
            indent, n(sx(bx + px)), n(sy(by + py)), n(sx(bx - px)), n(sy(by - py))))
        // Libellé en cm arrondi au cm, orienté le long du mur.
        val lcm = Math.round(l * 100.0)
        val lx = sx((ax + bx) / 2.0 + nx * 0.14)
        val ly = sy((ay + by) / 2.0 + ny * 0.14)
        // Angle à l'écran : y inversé.
        var ang = Math.toDegrees(atan2(-(by - ay), bx - ax))
        if (ang > 90.0) ang -= 180.0
        if (ang < -90.0) ang += 180.0
        sb.append(String.format(Locale.ROOT,
            "%s<text x=\"%s\" y=\"%s\" font-family=\"sans-serif\" font-size=\"115\" text-anchor=\"middle\" fill=\"#1d4ed8\" transform=\"rotate(%s %s %s)\">%d cm</text>\n",
            indent, n(lx), n(ly), n(ang), n(lx), n(ly), lcm))
        return sb.toString()
    }

    private fun centreMurs(murs: List<Wall>): fr.fh.plan3d.model.Pt {
        if (murs.isEmpty()) return fr.fh.plan3d.model.Pt(0.0, 0.0)
        var x = 0.0; var y = 0.0
        for (m in murs) { x += m.debut.x; y += m.debut.y }
        return fr.fh.plan3d.model.Pt(x / murs.size, y / murs.size)
    }

    private fun centrePiece(piece: Piece): fr.fh.plan3d.model.Pt = centreMurs(piece.murs)

    private fun codePoi(type: String): String = when (type.lowercase(Locale.ROOT)) {
        "prise", "prise_electrique" -> "P"
        "interrupteur" -> "I"
        "prise_reseau", "prise_tv", "reseau" -> "R"
        "radiateur" -> "Rad"
        "tableau_electrique", "tableau" -> "T"
        "compteur" -> "C"
        "eau", "arrivee_eau", "evacuation_eau", "robinet" -> "E"
        "detecteur_fumee", "detecteur" -> "D"
        "point_lumineux", "lumiere" -> "L"
        "defaut" -> "X"
        else -> "?"
    }

    /** Échappement XML obligatoire (&, <, >, " et '). */
    internal fun esc(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (c in s) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun n(v: Double): String = String.format(Locale.ROOT, "%.1f", if (v.isFinite()) v else 0.0)

    private fun fr2(v: Double): String = String.format(Locale.ROOT, "%.2f", if (v.isFinite()) v else 0.0).replace('.', ',')
}
