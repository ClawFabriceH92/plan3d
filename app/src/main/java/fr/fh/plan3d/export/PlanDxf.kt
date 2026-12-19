package fr.fh.plan3d.export

import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Wall
import java.text.Normalizer
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Export DXF ASCII R12 minimal et valide (calques MURS, PORTES, FENETRES, COTES, TEXTES, POINTS).
 * Coordonnées en mètres, Y vers le haut comme dans le plan.
 */
object PlanDxf {

    fun exporter(piece: Piece): String {
        val sb = StringBuilder()
        // ---- HEADER ----
        sb.append("0\nSECTION\n2\nHEADER\n")
        sb.append("9\n\$ACADVER\n1\nAC1009\n")
        sb.append("9\n\$INSUNITS\n70\n6\n") // 6 = mètres
        sb.append("9\n\$EXTMIN\n")
        sb.append("10\n").append(num(0.0)).append("\n20\n").append(num(0.0)).append("\n30\n0.0\n")
        sb.append("9\n\$EXTMAX\n")
        val maxX = piece.murs.maxOfOrNull { maxOf(it.debut.x, it.fin.x) } ?: 1.0
        val maxY = piece.murs.maxOfOrNull { maxOf(it.debut.y, it.fin.y) } ?: 1.0
        sb.append("10\n").append(num(maxX)).append("\n20\n").append(num(maxY)).append("\n30\n0.0\n")
        sb.append("0\nENDSEC\n")

        // ---- TABLES ----
        val calques = listOf(
            "MURS" to 7, "PORTES" to 3, "FENETRES" to 4,
            "COTES" to 5, "TEXTES" to 2, "POINTS" to 1
        )
        sb.append("0\nSECTION\n2\nTABLES\n")
        sb.append("0\nTABLE\n2\nLAYER\n70\n").append(calques.size).append("\n")
        for ((nom, couleur) in calques) {
            sb.append("0\nLAYER\n2\n").append(nom).append("\n70\n0\n62\n").append(couleur).append("\n6\nCONTINUOUS\n")
        }
        sb.append("0\nENDTAB\n")
        // Table LTYPE minimale (continu) attendue par la plupart des lecteurs DXF.
        sb.append("0\nTABLE\n2\nLTYPE\n70\n1\n")
        sb.append("0\nLTYPE\n2\nCONTINUOUS\n70\n0\n3\nSolid line\n72\n65\n73\n0\n40\n0.0\n")
        sb.append("0\nENDTAB\n")
        sb.append("0\nENDSEC\n")

        // ---- ENTITIES ----
        sb.append("0\nSECTION\n2\nENTITIES\n")

        // Murs.
        for (m in piece.murs) {
            ligne(sb, "MURS", m.debut.x, m.debut.y, m.fin.x, m.fin.y)
        }

        // Ouvertures : portes en ARC, fenêtres en double trait, autres en ligne.
        val centre = centre(piece)
        for (o in piece.ouvertures) {
            val mur = piece.mur(o.murId) ?: piece.murs.firstOrNull() ?: continue
            arcOuLignes(sb, o, mur, centre)
        }

        // Cotes (en cm) : ligne + texte par mur.
        for (m in piece.murs) {
            cote(sb, m, piece)
        }

        // Textes : surface, périmètre, hauteur, avertissement.
        val yTexte = maxY + 0.6
        texte(sb, "TEXTES", 0.0, yTexte, 0.20, "Surface: ${fmt2(piece.surfaceM2())} m2")
        texte(sb, "TEXTES", 0.0, yTexte + 0.30, 0.16, "Perimetre: ${fmt2(piece.perimetreM())} m")
        texte(sb, "TEXTES", 0.0, yTexte + 0.55, 0.16, "Hauteur: ${fmt2(piece.hauteurM)} m")
        texte(sb, "TEXTES", 0.0, yTexte + 0.80, 0.12, "Cotes indicatives, ne constitue pas un mesurage legal")

        // Points d'intérêt : POINT + étiquette.
        for (p in piece.pointsInteret) {
            sb.append("0\nPOINT\n8\nPOINTS\n")
            sb.append("10\n").append(num(p.x)).append("\n20\n").append(num(p.y)).append("\n30\n").append(num(p.hauteurM)).append("\n")
            texte(sb, "POINTS", p.x + 0.05, p.y + 0.05, 0.10, "${p.type} ${p.id}")
        }

        sb.append("0\nENDSEC\n")
        sb.append("0\nEOF\n")
        return sb.toString()
    }

    private fun ligne(sb: StringBuilder, calque: String, x1: Double, y1: Double, x2: Double, y2: Double) {
        sb.append("0\nLINE\n8\n").append(calque).append("\n")
        sb.append("10\n").append(num(x1)).append("\n20\n").append(num(y1)).append("\n30\n0.0\n")
        sb.append("11\n").append(num(x2)).append("\n21\n").append(num(y2)).append("\n31\n0.0\n")
    }

    private fun arcOuLignes(sb: StringBuilder, o: Opening, mur: Wall, centre: fr.fh.plan3d.model.Pt) {
        val l = mur.longueur()
        if (l < 1e-6) return
        val w = minOf(o.largeurM, l).coerceAtLeast(0.0)
        if (w <= 0.0) return
        val pos = o.positionM.coerceIn(0.0, (l - w).coerceAtLeast(0.0))
        val a = mur.pointA(pos)
        val b = mur.pointA(pos + w)
        val ux = (b.x - a.x) / w
        val uy = (b.y - a.y) / w
        var nx = -uy
        var ny = ux
        val mx = (a.x + b.x) / 2.0
        val my = (a.y + b.y) / 2.0
        if ((centre.x - mx) * nx + (centre.y - my) * ny < 0.0) { nx = -nx; ny = -ny }
        when (o.type) {
            "porte" -> {
                // Arc de débattement : centre à la charnière a, de la direction du mur vers la normale.
                val a1 = deg(atan2(uy, ux))
                val a2 = deg(atan2(ny, nx))
                var debut = a1
                var fin = a2
                if (fin < debut) fin += 360.0
                sb.append("0\nARC\n8\nPORTES\n")
                sb.append("10\n").append(num(a.x)).append("\n20\n").append(num(a.y)).append("\n30\n0.0\n")
                sb.append("40\n").append(num(w)).append("\n")
                sb.append("50\n").append(num(debut)).append("\n51\n").append(num(fin)).append("\n")
                // Battant à l'ouverture (de la charnière à l'extrémité ouverte).
                ligne(sb, "PORTES", a.x, a.y, a.x + nx * w, a.y + ny * w)
            }
            "fenetre", "baie" -> {
                val d = (if (mur.epaisseurM > 0) mur.epaisseurM else 0.10) / 2.0
                ligne(sb, "FENETRES", a.x + nx * d, a.y + ny * d, b.x + nx * d, b.y + ny * d)
                ligne(sb, "FENETRES", a.x - nx * d, a.y - ny * d, b.x - nx * d, b.y - ny * d)
            }
            else -> ligne(sb, "PORTES", a.x, a.y, b.x, b.y)
        }
    }

    private fun cote(sb: StringBuilder, m: Wall, piece: Piece) {
        val l = m.longueur()
        if (l < 1e-6) return
        val ux = (m.fin.x - m.debut.x) / l
        val uy = (m.fin.y - m.debut.y) / l
        var nx = -uy
        var ny = ux
        val c = centre(piece)
        val mx = (m.debut.x + m.fin.x) / 2.0
        val my = (m.debut.y + m.fin.y) / 2.0
        if ((c.x - mx) * nx + (c.y - my) * ny > 0.0) { nx = -nx; ny = -ny }
        val off = 0.40
        val ax = m.debut.x + nx * off; val ay = m.debut.y + ny * off
        val bx = m.fin.x + nx * off; val by = m.fin.y + ny * off
        ligne(sb, "COTES", ax, ay, bx, by)
        ligne(sb, "COTES", m.debut.x, m.debut.y, ax, ay)
        ligne(sb, "COTES", m.fin.x, m.fin.y, bx, by)
        val cm = Math.round(l * 100.0)
        texte(sb, "COTES", (ax + bx) / 2.0, (ay + by) / 2.0 + 0.08, 0.11, "$cm cm")
    }

    private fun texte(sb: StringBuilder, calque: String, x: Double, y: Double, h: Double, contenu: String) {
        sb.append("0\nTEXT\n8\n").append(calque).append("\n")
        sb.append("10\n").append(num(x)).append("\n20\n").append(num(y)).append("\n30\n0.0\n")
        sb.append("40\n").append(num(h)).append("\n1\n").append(ascii(contenu)).append("\n")
    }

    private fun centre(piece: Piece): fr.fh.plan3d.model.Pt {
        val murs = piece.murs
        if (murs.isEmpty()) return fr.fh.plan3d.model.Pt(0.0, 0.0)
        var x = 0.0; var y = 0.0
        for (m in murs) { x += m.debut.x; y += m.debut.y }
        return fr.fh.plan3d.model.Pt(x / murs.size, y / murs.size)
    }

    /** Translittération ASCII (DXF R12 est un format ASCII). */
    private fun ascii(s: String): String {
        val n = Normalizer.normalize(s, Normalizer.Form.NFD)
        val sb = StringBuilder()
        for (c in n) {
            if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) sb.append(c)
        }
        return sb.toString().replace("\r", " ").replace("\n", " ")
    }

    private fun deg(rad: Double): Double {
        var d = Math.toDegrees(rad) % 360.0
        if (d < 0) d += 360.0
        return d
    }

    private fun num(v: Double): String = String.format(Locale.ROOT, "%.4f", if (v.isFinite()) v else 0.0)

    private fun fmt2(v: Double): String = String.format(Locale.ROOT, "%.2f", if (v.isFinite()) v else 0.0)
}
