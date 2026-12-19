package fr.fh.plan3d.export

import fr.fh.plan3d.model.Correction
import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Project
import fr.fh.plan3d.model.Wall
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Générateur de PDF 1.4 minimal, écrit à la main, sans aucune dépendance
 * (ni Android, ni bibliothèque PDF). Les polices sont les polices standard
 * Type1 Helvetica / Helvetica-Bold, avec l'encodage WinAnsi (Windows-1252)
 * pour que les accents français et les symboles (m², °) soient lisibles
 * par n'importe quel lecteur PDF.
 *
 * Le document produit est déterministe : aucun horodatage n'est inséré,
 * les dates affichées viennent uniquement des données de la pièce.
 */
object PlanPdf {

    /** Options de mise en page du plan. */
    data class Options(
        val echelle: Int = 50,            // 1/50, 1/100 ; 0 = ajuster à la page
        val formatA3: Boolean = false,
        val avecRapport: Boolean = true,   // page 2 : rapport de relevé
        val avecMetre: Boolean = true      // tableau des quantités
    )

    /** Exporte le plan d'une pièce, avec cartouche, éventuel rapport et métré. */
    fun exporter(piece: Piece, options: Options = Options()): ByteArray {
        val doc = Document()
        val (plan, w, h) = pagePlan(piece, options, "")
        doc.ajouterPage(plan, w, h)
        if (options.avecRapport) {
            val (r, rw, rh) = pageRapport(piece, options, "")
            doc.ajouterPage(r, rw, rh)
        } else if (options.avecMetre) {
            val (m, mw, mh) = pageMetre(piece, options, "")
            doc.ajouterPage(m, mw, mh)
        }
        return doc.construire()
    }

    /** Exporte un projet : une page de plan par pièce, puis un tableau des surfaces. */
    fun exporterProjet(projet: Project): ByteArray {
        val pieces = projet.niveaux.flatMap { it.pieces }
        val doc = Document()
        val options = Options(avecRapport = false, avecMetre = false)
        for (piece in pieces) {
            val (plan, w, h) = pagePlan(piece, options, projet.nom)
            doc.ajouterPage(plan, w, h)
        }
        for ((contenu, w, h) in pagesSynthese(projet, pieces)) {
            doc.ajouterPage(contenu, w, h)
        }
        return doc.construire()
    }

    // ---------------------------------------------------------------------
    // Encodage WinAnsi (Windows-1252)
    // ---------------------------------------------------------------------

    private val WIN_ANSI: Map<Char, Int> = mapOf(
        '€' to 0x80, '‚' to 0x82, 'ƒ' to 0x83, '„' to 0x84, '…' to 0x85,
        '†' to 0x86, '‡' to 0x87, 'ˆ' to 0x88, '‰' to 0x89, 'Š' to 0x8A,
        '‹' to 0x8B, 'Œ' to 0x8C, 'Ž' to 0x8E, '‘' to 0x91, '’' to 0x92,
        '“' to 0x93, '”' to 0x94, '•' to 0x95, '–' to 0x96, '—' to 0x97,
        '˜' to 0x98, '™' to 0x99, 'š' to 0x9A, '›' to 0x9B, 'œ' to 0x9C,
        'ž' to 0x9E, 'Ÿ' to 0x9F
    )

    /**
     * Convertit une chaîne Kotlin en octets WinAnsi échappés pour une chaîne
     * littérale PDF. Les caractères hors Windows-1252 sont remplacés par '?'.
     */
    private fun echapperWinAnsi(s: String): ByteArray {
        val out = ByteArrayOutputStream()
        for (ch in s) {
            when (ch) {
                '(', ')', '\\' -> {
                    out.write('\\'.code)
                    out.write(ch.code)
                }
                '\n', '\r', '\t' -> out.write(32)
                else -> {
                    val c = ch.code
                    when {
                        c in 32..126 -> out.write(c)
                        c in 160..255 -> out.write(c)
                        else -> {
                            val m = WIN_ANSI[ch]
                            if (m != null) out.write(m) else out.write('?'.code)
                        }
                    }
                }
            }
        }
        return out.toByteArray()
    }

    // ---------------------------------------------------------------------
    // Outils numériques et texte
    // ---------------------------------------------------------------------

    private fun n(v: Double): String {
        val s = String.format(Locale.ROOT, "%.2f", v)
        return if (s == "-0.00") "0.00" else s
    }

    /** Nombre à deux décimales, séparateur virgule (usage français). */
    private fun fr2(v: Double): String {
        val s = String.format(Locale.ROOT, "%.2f", if (abs(v) < 0.005) 0.0 else v)
        return s.replace('.', ',')
    }

    private fun fr1(v: Double): String {
        val s = String.format(Locale.ROOT, "%.1f", if (abs(v) < 0.05) 0.0 else v)
        return s.replace('.', ',')
    }

    private fun cm(m: Double): Int = (m * 100.0).roundToInt()

    /** Largeur approximative d'un texte Helvetica, en points. */
    private fun largeurTexte(s: String, taille: Double, gras: Boolean): Double {
        var total = 0.0
        for (ch in s) {
            val l = ch.lowercaseChar()
            total += when {
                ch == ' ' -> 0.28
                l == 'i' || l == 'l' || l == 'j' || l == '.' || l == ',' || l == ':' ||
                    l == ';' || l == '\'' || l == '|' || l == '!' || l == '(' || l == ')' -> 0.28
                l == 'f' || l == 't' || l == 'r' -> 0.34
                l == 'm' -> 0.84
                l == 'w' -> 0.72
                ch.isUpperCase() -> 0.64
                else -> 0.52
            }
        }
        return total * taille * (if (gras) 1.05 else 1.0)
    }

    private fun asciiBytes(s: String): ByteArray = s.toByteArray(Charsets.US_ASCII)

    // ---------------------------------------------------------------------
    // Document PDF : objets, table xref, trailer
    // ---------------------------------------------------------------------

    private class Document {
        private val objets = mutableListOf<ByteArray>()
        private val pages = mutableListOf<Int>()

        init {
            // 1 : catalogue, 2 : arbre des pages (remplis à la construction)
            objets.add(ByteArray(0))
            objets.add(ByteArray(0))
            // 3 et 4 : polices standard
            objets.add(asciiBytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"))
            objets.add(asciiBytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>"))
        }

        private fun ajouter(corps: ByteArray): Int {
            objets.add(corps)
            return objets.size
        }

        fun ajouterPage(contenu: ByteArray, largeur: Double, hauteur: Double) {
            val flux = asciiBytes("<< /Length ${contenu.size} >>\nstream\n") +
                contenu + asciiBytes("\nendstream")
            val idFlux = ajouter(flux)
            val corps = asciiBytes(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${largeur.roundToInt()} ${hauteur.roundToInt()}] " +
                    "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents $idFlux 0 R >>"
            )
            pages.add(ajouter(corps))
        }

        fun construire(): ByteArray {
            objets[0] = asciiBytes("<< /Type /Catalog /Pages 2 0 R >>")
            val kids = pages.joinToString(" ") { "$it 0 R" }
            objets[1] = asciiBytes("<< /Type /Pages /Kids [$kids] /Count ${pages.size} >>")

            val out = ByteArrayOutputStream()
            out.write(asciiBytes("%PDF-1.4\n"))
            // Ligne de commentaire binaire recommandée par la norme PDF.
            out.write(byteArrayOf(0x25, 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), 0x0A))

            val offsets = IntArray(objets.size + 1)
            for (i in objets.indices) {
                offsets[i + 1] = out.size()
                out.write(asciiBytes("${i + 1} 0 obj\n"))
                out.write(objets[i])
                out.write(asciiBytes("\nendobj\n"))
            }
            val debutXref = out.size()
            out.write(asciiBytes("xref\n0 ${objets.size + 1}\n"))
            out.write(asciiBytes("0000000000 65535 f \n"))
            for (i in 1..objets.size) {
                out.write(asciiBytes(String.format(Locale.ROOT, "%010d 00000 n \n", offsets[i])))
            }
            out.write(
                asciiBytes(
                    "trailer\n<< /Size ${objets.size + 1} /Root 1 0 R >>\n" +
                        "startxref\n$debutXref\n%%EOF\n"
                )
            )
            return out.toByteArray()
        }
    }

    // ---------------------------------------------------------------------
    // Toile de dessin (opérateurs PDF)
    // ---------------------------------------------------------------------

    private class Canvas {
        private val out = ByteArrayOutputStream()

        fun brut(s: String) { out.write(asciiBytes(s)) }
        fun brut(b: ByteArray) { out.write(b) }
        fun resultat(): ByteArray = out.toByteArray()

        fun remplissage(r: Double, g: Double, b: Double) { brut("${n(r)} ${n(g)} ${n(b)} rg\n") }
        fun trait(r: Double, g: Double, b: Double) { brut("${n(r)} ${n(g)} ${n(b)} RG\n") }
        fun epaisseur(w: Double) { brut("${n(w)} w\n") }
        fun extremites(arrondies: Boolean) { brut(if (arrondies) "1 J 1 j\n" else "0 J 0 j\n") }
        fun pointilles(actif: Boolean, motif: String = "[4 3] 0 d") {
            brut(if (actif) "$motif\n" else "[] 0 d\n")
        }

        fun segment(x1: Double, y1: Double, x2: Double, y2: Double) {
            brut("${n(x1)} ${n(y1)} m ${n(x2)} ${n(y2)} l S\n")
        }

        fun polyligne(points: List<Pair<Double, Double>>) {
            if (points.size < 2) return
            brut("${n(points[0].first)} ${n(points[0].second)} m\n")
            for (i in 1 until points.size) {
                brut("${n(points[i].first)} ${n(points[i].second)} l\n")
            }
            brut("S\n")
        }

        fun remplirPolygone(points: List<Pair<Double, Double>>) {
            if (points.size < 3) return
            brut("${n(points[0].first)} ${n(points[0].second)} m\n")
            for (i in 1 until points.size) {
                brut("${n(points[i].first)} ${n(points[i].second)} l\n")
            }
            brut("h f\n")
        }

        fun rectangle(x: Double, y: Double, w: Double, h: Double, remplir: Boolean, contour: Boolean) {
            brut("${n(x)} ${n(y)} ${n(w)} ${n(h)} re\n")
            when {
                remplir && contour -> brut("B\n")
                remplir -> brut("f\n")
                else -> brut("S\n")
            }
        }

        fun cercle(cx: Double, cy: Double, r: Double, remplir: Boolean) {
            val k = 0.5522847498 * r
            brut("${n(cx + r)} ${n(cy)} m\n")
            brut("${n(cx + r)} ${n(cy + k)} ${n(cx + k)} ${n(cy + r)} ${n(cx)} ${n(cy + r)} c\n")
            brut("${n(cx - k)} ${n(cy + r)} ${n(cx - r)} ${n(cy + k)} ${n(cx - r)} ${n(cy)} c\n")
            brut("${n(cx - r)} ${n(cy - k)} ${n(cx - k)} ${n(cy - r)} ${n(cx)} ${n(cy - r)} c\n")
            brut("${n(cx + k)} ${n(cy - r)} ${n(cx + r)} ${n(cy - k)} ${n(cx + r)} ${n(cy)} c\n")
            brut(if (remplir) "f\n" else "S\n")
        }

        /** Texte simple. align : 0 = gauche, 1 = centré, 2 = droite. */
        fun texte(x: Double, y: Double, taille: Double, s: String, gras: Boolean = false, align: Int = 0) {
            if (s.isEmpty()) return
            val police = if (gras) "F2" else "F1"
            val largeur = largeurTexte(s, taille, gras)
            val dx = when (align) {
                1 -> -largeur / 2.0
                2 -> -largeur
                else -> 0.0
            }
            brut("BT /$police ${n(taille)} Tf ${n(x + dx)} ${n(y)} Td (")
            brut(echapperWinAnsi(s))
            brut(") Tj ET\n")
        }
    }

    private data class Cadre(val x: Double, val y: Double, val w: Double, val h: Double)
    private data class Page(var bytes: ByteArray, val largeur: Double, val hauteur: Double)
    private data class GeomPlan(val ptParMetre: Double, val echelle: String)

    // ---------------------------------------------------------------------
    // Métré
    // ---------------------------------------------------------------------

    private data class DetailOuverture(
        val type: String,
        val largeur: Double,
        val hauteur: Double,
        val allege: Double,
        val murId: String
    )

    private data class Metre(
        val surfaceSol: Double,
        val surfacePlafond: Double,
        val mursBrut: Double,
        val mursNet: Double,
        val plinthes: Double,
        val perimetre: Double,
        val volume: Double,
        val ouvertures: List<DetailOuverture>
    )

    private fun calculerMetre(piece: Piece): Metre {
        val sol = piece.surfaceM2()
        val per = piece.perimetreM()
        val h = piece.hauteurM.coerceAtLeast(0.0)
        val brut = piece.murs.sumOf { it.longueur() * h }
        var net = brut
        var plinthes = per
        val details = mutableListOf<DetailOuverture>()

        for (o in piece.ouvertures) {
            val largeur = o.largeurM.coerceAtLeast(0.0)
            val hauteur = o.hauteurM.coerceAtLeast(0.0)
            val allege = o.allegeM.coerceIn(0.0, h)
            val haut = (allege + hauteur).coerceAtMost(h)
            details.add(DetailOuverture(o.type, largeur, hauteur, allege, o.murId))
            val mur = piece.mur(o.murId) ?: continue
            val l = mur.longueur()
            if (l <= 1e-9) continue
            val lEff = largeur.coerceAtMost(l)
            net -= lEff * (haut - allege)
            if (allege <= 0.02) plinthes -= lEff
        }
        return Metre(
            surfaceSol = sol,
            surfacePlafond = sol,
            mursBrut = brut,
            mursNet = net.coerceAtLeast(0.0),
            plinthes = plinthes.coerceAtLeast(0.0),
            perimetre = per,
            volume = sol * h,
            ouvertures = details
        )
    }

    // ---------------------------------------------------------------------
    // Page 1 : plan coté
    // ---------------------------------------------------------------------

    private fun pagePlan(piece: Piece, options: Options, nomProjet: String): Page {
        val pageW = if (options.formatA3) 842.0 else 595.0
        val pageH = if (options.formatA3) 1191.0 else 842.0
        val c = Canvas()
        c.extremites(true)
        c.remplissage(1.0, 1.0, 1.0)
        c.rectangle(0.0, 0.0, pageW, pageH, remplir = true, contour = false)

        val marge = 24.0
        val y0Cart = 24.0
        val hCart = 110.0
        val yHautCart = y0Cart + hCart
        val zone = Cadre(
            marge + 10.0,
            yHautCart + 20.0,
            pageW - 2.0 * marge - 20.0,
            pageH - 58.0 - (yHautCart + 20.0)
        )

        // En-tête de page
        c.remplissage(0.10, 0.10, 0.12)
        c.texte(marge, pageH - 34.0, 13.0, "Plan coté - ${piece.nom.ifBlank { "Pièce sans nom" }}", gras = true)
        c.remplissage(0.38, 0.38, 0.42)
        c.texte(pageW - marge, pageH - 33.0, 8.5, "Cotes en cm - Échelle graphique dans le cartouche", align = 2)

        val geom = dessinerPlan(c, piece, zone, options)
        dessinerCartouche(c, piece, options, nomProjet, marge, y0Cart, pageW - 2.0 * marge, hCart, geom)
        return Page(c.resultat(), pageW, pageH)
    }

    /** Normale sortante d'un mur : perpendiculaire orientée à l'opposé du centre de la pièce. */
    private fun normaleSortante(m: Wall, centre: Pt): Pt {
        val l = m.longueur()
        if (l < 1e-9) return Pt(0.0, 0.0)
        val ux = (m.fin.x - m.debut.x) / l
        val uy = (m.fin.y - m.debut.y) / l
        var nx = -uy
        var ny = ux
        val mx = (m.debut.x + m.fin.x) / 2.0
        val my = (m.debut.y + m.fin.y) / 2.0
        if ((mx - centre.x) * nx + (my - centre.y) * ny < 0.0) {
            nx = -nx
            ny = -ny
        }
        return Pt(nx, ny)
    }

    private fun pointSurMur(m: Wall, d: Double): Pt {
        val l = m.longueur()
        if (l < 1e-9) return m.debut
        val t = d / l
        return Pt(m.debut.x + (m.fin.x - m.debut.x) * t, m.debut.y + (m.fin.y - m.debut.y) * t)
    }

    private fun dessinerPlan(c: Canvas, piece: Piece, zone: Cadre, options: Options): GeomPlan {
        val murs = piece.murs
        var minX = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        for (m in murs) {
            minX = min(minX, min(m.debut.x, m.fin.x))
            maxX = max(maxX, max(m.debut.x, m.fin.x))
            minY = min(minY, min(m.debut.y, m.fin.y))
            maxY = max(maxY, max(m.debut.y, m.fin.y))
        }
        val sansMur = murs.isEmpty()
        if (sansMur) {
            minX = 0.0; maxX = 1.0; minY = 0.0; maxY = 1.0
        }
        val bw = max(maxX - minX, 0.01)
        val bh = max(maxY - minY, 0.01)

        val margeCotes = if (options.echelle <= 0) 30.0 else 56.0
        val dispoW = max(zone.w - 2.0 * margeCotes - 40.0, 40.0)
        val dispoH = max(zone.h - 2.0 * margeCotes - 60.0, 40.0)
        val ajuste = min(dispoW / bw, dispoH / bh)
        var ptParM = if (options.echelle > 0) 100.0 / options.echelle * 72.0 / 2.54 else ajuste
        var echelleAjustee = false
        if (options.echelle > 0 && ptParM > ajuste) {
            ptParM = ajuste
            echelleAjustee = true
        }
        ptParM = max(ptParM, 0.001)

        val cxPlan = (minX + maxX) / 2.0
        val cyPlan = (minY + maxY) / 2.0
        val ox = zone.x + zone.w / 2.0 - cxPlan * ptParM
        val oy = zone.y + zone.h / 2.0 - cyPlan * ptParM
        fun px(x: Double): Double = ox + x * ptParM
        fun py(y: Double): Double = oy + y * ptParM

        val echelleApprox = (72.0 / 2.54 * 100.0 / ptParM).roundToInt().coerceAtLeast(1)
        val libelleEchelle = when {
            options.echelle <= 0 -> "ajustée (environ 1/$echelleApprox)"
            echelleAjustee -> "1/${options.echelle} (ajustée, environ 1/$echelleApprox)"
            else -> "1/${options.echelle}"
        }
        val geom = GeomPlan(ptParM, libelleEchelle)

        // Bandeau d'informations en haut à gauche de la zone de dessin
        c.remplissage(0.10, 0.10, 0.12)
        c.texte(zone.x + 4.0, zone.y + zone.h - 14.0, 9.5, "Surface au sol : ${fr2(piece.surfaceM2())} m²", gras = true)
        c.texte(zone.x + 4.0, zone.y + zone.h - 27.0, 9.0, "Périmètre : ${fr2(piece.perimetreM())} m")
        c.texte(zone.x + 4.0, zone.y + zone.h - 39.0, 9.0, "Hauteur sous plafond : ${fr2(piece.hauteurM)} m")

        if (sansMur) {
            c.remplissage(0.45, 0.45, 0.50)
            c.texte(zone.x + zone.w / 2.0, zone.y + zone.h / 2.0, 11.0, "Aucun mur relevé pour cette pièce", align = 1)
            return geom
        }

        val centre = Pt(
            murs.sumOf { (it.debut.x + it.fin.x) / 2.0 } / murs.size,
            murs.sumOf { (it.debut.y + it.fin.y) / 2.0 } / murs.size
        )

        // 1. Murs : trait épais centré sur le segment
        for (m in murs) {
            val l = m.longueur()
            if (l < 1e-9) continue
            val epPt = max(m.epaisseurM * ptParM, 2.0)
            c.remplissage(0.14, 0.14, 0.16)
            c.trait(0.14, 0.14, 0.16)
            c.epaisseur(epPt)
            c.extremites(true)
            c.pointilles(m.statut == "extrapole")
            c.segment(px(m.debut.x), py(m.debut.y), px(m.fin.x), py(m.fin.y))
            c.pointilles(false)
        }

        // 2. Ouvertures : on efface le mur puis on dessine le symbole
        for (m in murs) {
            val l = m.longueur()
            if (l < 1e-9) continue
            val out = normaleSortante(m, centre)
            val ux = (m.fin.x - m.debut.x) / l
            val uy = (m.fin.y - m.debut.y) / l
            val epPt = max(m.epaisseurM * ptParM, 2.0)
            val wMur = max(epPt * 0.25, 1.1)
            for (o in piece.ouvertures) {
                if (o.murId != m.id) continue
                val s0 = o.positionM.coerceIn(0.0, l)
                val s1 = (o.positionM + o.largeurM).coerceIn(s0, l)
                if (s1 - s0 < 0.01) continue
                val p0 = pointSurMur(m, s0)
                val p1 = pointSurMur(m, s1)
                val x0 = px(p0.x)
                val y0 = py(p0.y)
                val x1 = px(p1.x)
                val y1 = py(p1.y)

                // Effacement de l'épaisseur du mur sur la largeur de l'ouverture
                c.trait(1.0, 1.0, 1.0)
                c.epaisseur(epPt + 3.0)
                c.extremites(false)
                c.segment(x0, y0, x1, y1)
                c.extremites(true)

                c.trait(0.12, 0.28, 0.58)
                c.epaisseur(0.9)
                val type = o.type.lowercase()
                when (type) {
                    "porte" -> dessinerPorte(c, m, o, s0, s1, ux, uy, out, { v -> px(v) }, { v -> py(v) }, ptParM)
                    "fenetre", "baie" -> {
                        val oxn = out.x * wMur
                        val oyn = out.y * wMur
                        c.segment(x0 + oxn, y0 + oyn, x1 + oxn, y1 + oyn)
                        c.segment(x0 - oxn, y0 - oyn, x1 - oxn, y1 - oyn)
                        c.segment(x0 + oxn, y0 + oyn, x0 - oxn, y0 - oyn)
                        c.segment(x1 + oxn, y1 + oyn, x1 - oxn, y1 - oyn)
                    }
                    else -> {
                        // Ouverture libre : simple vide, aucun symbole
                    }
                }

                // Cote de largeur de l'ouverture (en cm)
                if (type == "porte" || type == "fenetre" || type == "baie") {
                    val mx = (x0 + x1) / 2.0 + out.x * (epPt / 2.0 + 9.0)
                    val my = (y0 + y1) / 2.0 + out.y * (epPt / 2.0 + 9.0)
                    c.remplissage(0.15, 0.30, 0.55)
                    c.texte(mx, my + 2.0, 6.8, "${cm(s1 - s0)} cm", align = 1)
                }
            }
        }

        // 3. Points d'intérêt : petit disque
        for (poi in piece.pointsInteret) {
            val x = px(poi.x)
            val y = py(poi.y)
            c.remplissage(0.75, 0.20, 0.15)
            c.trait(0.45, 0.10, 0.08)
            c.epaisseur(0.6)
            c.cercle(x, y, 2.6, remplir = true)
        }

        // 4. Cotes extérieures, en cm, sur chaque mur
        for (m in murs) {
            val l = m.longueur()
            if (l < 1e-9) continue
            val out = normaleSortante(m, centre)
            val epPt = max(m.epaisseurM * ptParM, 2.0)
            val off = epPt / 2.0 + 16.0
            val ax = px(m.debut.x) + out.x * off
            val ay = py(m.debut.y) + out.y * off
            val bx = px(m.fin.x) + out.x * off
            val by = py(m.fin.y) + out.y * off

            // Lignes d'attache
            c.trait(0.55, 0.55, 0.60)
            c.epaisseur(0.5)
            val e = epPt / 2.0 + 2.0
            c.segment(
                px(m.debut.x) + out.x * e, py(m.debut.y) + out.y * e,
                px(m.debut.x) + out.x * (off + 3.0), py(m.debut.y) + out.y * (off + 3.0)
            )
            c.segment(
                px(m.fin.x) + out.x * e, py(m.fin.y) + out.y * e,
                px(m.fin.x) + out.x * (off + 3.0), py(m.fin.y) + out.y * (off + 3.0)
            )

            // Ligne de cote et embouts
            c.trait(0.20, 0.20, 0.24)
            c.epaisseur(0.8)
            c.segment(ax, ay, bx, by)
            c.epaisseur(1.1)
            c.segment(ax - out.x * 3.0, ay - out.y * 3.0, ax + out.x * 3.0, ay + out.y * 3.0)
            c.segment(bx - out.x * 3.0, by - out.y * 3.0, bx + out.x * 3.0, by + out.y * 3.0)

            // Texte de la cote
            val mx = (ax + bx) / 2.0 + out.x * 5.0
            val my = (ay + by) / 2.0 + out.y * 5.0
            c.remplissage(0.10, 0.10, 0.12)
            c.texte(mx, my, 8.5, "${cm(l)} cm", align = 1)
        }

        return geom
    }

    /** Porte : vantail perpendiculaire au mur et arc de débattement sur 90 degrés. */
    private fun dessinerPorte(
        c: Canvas,
        m: Wall,
        o: Opening,
        s0: Double,
        s1: Double,
        ux: Double,
        uy: Double,
        out: Pt,
        px: (Double) -> Double,
        py: (Double) -> Double,
        ptParM: Double
    ) {
        val largeur = s1 - s0
        val hingeEnFin = o.sensOuverture.contains("droite")
        val hinge = pointSurMur(m, if (hingeEnFin) s1 else s0)
        val dx = if (hingeEnFin) -ux else ux
        val dy = if (hingeEnFin) -uy else uy
        val exterieur = o.sensOuverture.contains("exterieur")
        val perpX = if (exterieur) out.x else -out.x
        val perpY = if (exterieur) out.y else -out.y
        val hx = px(hinge.x)
        val hy = py(hinge.y)
        val rayon = largeur * ptParM

        // Vantail (trait plein du gond à l'extrémité ouverte)
        c.segment(hx, hy, hx + perpX * rayon, hy + perpY * rayon)

        // Arc de débattement : 16 segments, de la direction du mur vers la perpendiculaire
        val arc = mutableListOf<Pair<Double, Double>>()
        val n = 16
        for (i in 0..n) {
            val t = Math.PI / 2.0 * i / n
            val cx = cos(t) * dx + sin(t) * perpX
            val cy = cos(t) * dy + sin(t) * perpY
            arc.add(Pair(hx + rayon * cx, hy + rayon * cy))
        }
        c.polyligne(arc)
    }

    private fun dessinerCartouche(
        c: Canvas,
        piece: Piece,
        options: Options,
        nomProjet: String,
        x0: Double,
        y0: Double,
        w: Double,
        h: Double,
        geom: GeomPlan
    ) {
        val xd = x0 + w * 0.66

        c.remplissage(1.0, 1.0, 1.0)
        c.rectangle(x0, y0, w, h, remplir = true, contour = false)
        c.trait(0.15, 0.15, 0.18)
        c.epaisseur(0.9)
        c.extremites(false)
        c.pointilles(false)
        c.rectangle(x0, y0, w, h, remplir = false, contour = true)
        c.segment(xd, y0, xd, y0 + h)

        // Bandeau d'avertissement réglementaire
        c.trait(0.60, 0.60, 0.65)
        c.epaisseur(0.4)
        c.segment(x0, y0 + 14.0, x0 + w, y0 + 14.0)
        c.remplissage(0.28, 0.28, 0.32)
        c.texte(
            x0 + 8.0, y0 + 5.0, 6.5,
            "Cotes indicatives - ne constitue pas un mesurage au sens de la loi Carrez ni un relevé de géomètre"
        )

        val xl = x0 + 8.0
        val xm = xd - 8.0
        var y = y0 + h - 15.0
        c.remplissage(0.10, 0.10, 0.12)
        c.texte(xl, y, 10.5, "Projet : ${nomProjet.ifBlank { "-" }}", gras = true)
        c.texte(xm, y, 9.5, "Pièce : ${piece.nom.ifBlank { "-" }}", gras = true, align = 2)
        y -= 15.0
        c.remplissage(0.20, 0.20, 0.24)
        c.texte(xl, y, 8.5, "Téléphone : ${piece.telephone.ifBlank { "-" }}")
        c.texte(xm, y, 8.5, "Date : ${piece.date.ifBlank { "-" }}", align = 2)
        y -= 13.0
        c.texte(xl, y, 8.5, "Échelle : ${geom.echelle}")
        c.texte(xl + 150.0, y, 8.5, "Hauteur sous plafond : ${fr2(piece.hauteurM)} m")
        y -= 13.0
        c.texte(xl, y, 8.5, "Surface au sol : ${fr2(piece.surfaceM2())} m²     Périmètre : ${fr2(piece.perimetreM())} m")
        y -= 13.0
        c.remplissage(0.38, 0.38, 0.42)
        c.texte(xl, y, 7.5, "Cotes en cm - Plan 2D généré par Plan3D")

        // Partie droite : échelle graphique et flèche du nord
        val xr = xd + 8.0
        val wr = x0 + w - 8.0 - xr
        c.remplissage(0.20, 0.20, 0.24)
        c.texte(xr, y0 + h - 14.0, 7.0, "Échelle graphique")
        val barMax = max(wr - 34.0, 20.0)
        val candidats = listOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0)
        var longueurM = candidats.first()
        for (v in candidats) {
            if (v * geom.ptParMetre <= barMax) longueurM = v
        }
        val barW = longueurM * geom.ptParMetre
        val barY = y0 + h - 32.0
        val segments = if (barW >= 50.0) 4 else 2
        for (i in 0 until segments) {
            val sx = xr + barW * i / segments
            val sw = barW / segments
            if (i % 2 == 0) c.remplissage(0.12, 0.12, 0.14) else c.remplissage(1.0, 1.0, 1.0)
            c.trait(0.12, 0.12, 0.14)
            c.epaisseur(0.5)
            c.rectangle(sx, barY, sw, 4.0, remplir = true, contour = true)
        }
        c.remplissage(0.20, 0.20, 0.24)
        c.texte(xr, barY - 9.0, 6.5, "0")
        c.texte(xr + barW, barY - 9.0, 6.5, "${fr1(longueurM)} m", align = 2)

        val nord = piece.nord
        if (nord != null) {
            val cx = x0 + w - 52.0
            val cy = y0 + 48.0
            val r = 14.0
            c.trait(0.20, 0.20, 0.24)
            c.epaisseur(0.7)
            c.remplissage(1.0, 1.0, 1.0)
            c.cercle(cx, cy, r, remplir = false)
            val a = Math.toRadians(nord.angleAxeXDeg)
            val ax = cos(a)
            val ay = sin(a)
            val baseX = cx - ax * r * 0.70
            val baseY = cy - ay * r * 0.70
            val tipX = cx + ax * r * 0.88
            val tipY = cy + ay * r * 0.88
            c.remplissage(0.14, 0.14, 0.16)
            c.epaisseur(1.1)
            c.segment(baseX, baseY, tipX, tipY)
            val upX = tipX - ax * 5.5
            val upY = tipY - ay * 5.5
            val ppx = -ay * 2.6
            val ppy = ax * 2.6
            c.remplissage(0.14, 0.14, 0.16)
            c.remplirPolygone(
                listOf(
                    Pair(tipX, tipY),
                    Pair(upX + ppx, upY + ppy),
                    Pair(upX - ppx, upY - ppy)
                )
            )
            c.remplissage(0.10, 0.10, 0.12)
            c.texte(tipX + ax * 6.5, tipY + ay * 6.5 - 2.0, 7.0, "N", gras = true, align = 1)
            val reference = when (nord.reference.lowercase()) {
                "geographique" -> "Nord géographique"
                "magnetique" -> "Nord magnétique"
                else -> "Nord ${nord.reference}"
            }
            c.remplissage(0.30, 0.30, 0.34)
            c.texte(cx, y0 + 18.0, 6.0, "$reference (approximatif)", align = 1)
        } else {
            c.remplissage(0.45, 0.45, 0.50)
            c.texte(x0 + w - 8.0, y0 + 30.0, 6.5, "Nord non renseigné", align = 2)
        }
    }

    // ---------------------------------------------------------------------
    // Page 2 : rapport de relevé et métré
    // ---------------------------------------------------------------------

    private fun pageRapport(piece: Piece, options: Options, nomProjet: String): Page {
        val pageW = if (options.formatA3) 842.0 else 595.0
        val pageH = if (options.formatA3) 1191.0 else 842.0
        val c = Canvas()
        c.remplissage(1.0, 1.0, 1.0)
        c.rectangle(0.0, 0.0, pageW, pageH, remplir = true, contour = false)
        c.extremites(true)

        val xg = 36.0
        val xd = pageW - 36.0
        var y = pageH - 44.0
        c.remplissage(0.10, 0.10, 0.12)
        c.texte(xg, y, 15.0, "Rapport de relevé", gras = true)
        y -= 15.0
        c.remplissage(0.38, 0.38, 0.42)
        val sousTitre = buildString {
            append("Pièce : ${piece.nom.ifBlank { "-" }}")
            if (nomProjet.isNotBlank()) append(" - Projet : $nomProjet")
            append(" - Type : ${piece.type.ifBlank { "-" }}")
        }
        c.texte(xg, y, 8.8, sousTitre)
        y -= 24.0

        fun section(titre: String) {
            c.remplissage(0.14, 0.22, 0.40)
            c.texte(xg, y, 9.3, titre, gras = true)
            c.trait(0.14, 0.22, 0.40)
            c.epaisseur(0.7)
            c.segment(xg, y - 3.0, xd, y - 3.0)
            y -= 15.0
        }
        fun ligne(label: String, valeur: String) {
            c.remplissage(0.30, 0.30, 0.34)
            c.texte(xg + 4.0, y, 8.5, label)
            c.remplissage(0.08, 0.08, 0.10)
            c.texte(xg + 200.0, y, 8.5, valeur, gras = true)
            y -= 12.5
        }

        // Identification
        section("IDENTIFICATION")
        ligne("Téléphone", piece.telephone.ifBlank { "-" })
        ligne("Date du relevé", piece.date.ifBlank { "-" })
        ligne("Hauteur sous plafond", "${fr2(piece.hauteurM)} m")
        ligne("Surface au sol / Périmètre", "${fr2(piece.surfaceM2())} m² / ${fr2(piece.perimetreM())} m")
        y -= 4.0

        // Qualité
        section("QUALITE DU RELEVE")
        val score = piece.score
        if (score == null) {
            ligne("Score", "Non calculé")
        } else {
            ligne("Score global", "${score.total} / 100 (${score.libelle()})")
            ligne("Tronçons valides", "${score.tronconsValidesPct} %")
            ligne("Angles valides", "${score.anglesValidesPct} %")
            ligne("Confiance moyenne", "${score.confianceMoyennePct} %")
            ligne("Part extrapolée", "${score.partExtrapolePct} %")
            ligne("Écart de bouclage (score)", "${fr2(score.ecartBouclageCm)} cm")
        }
        val ecartGeo = if (piece.murs.isEmpty()) 0.0 else {
            val a = piece.murs.last().fin
            val b = piece.murs.first().debut
            kotlin.math.hypot(a.x - b.x, a.y - b.y) * 100.0
        }
        ligne("Écart de fermeture du contour", "${fr2(ecartGeo)} cm")
        val corrections = piece.corrections
        val appliquees = corrections.count { it.appliquee }
        val proposees = corrections.size - appliquees
        ligne("Corrections automatiques / manuelles", "$appliquees appliquées / $proposees non appliquées")
        y -= 4.0

        // Détail des corrections (limité pour tenir sur la page)
        if (corrections.isNotEmpty()) {
            section("CORRECTIONS")
            var restantes = 0
            for ((i, cor) in corrections.withIndex()) {
                if (i >= 5) { restantes = corrections.size - 5; break }
                val etat = if (cor.appliquee) "appliquée" else "proposée"
                val desc = if (cor.description.isNotBlank()) " - ${cor.description}" else ""
                ligne(
                    "${cor.type} ($etat)",
                    "${fr2(cor.avant)} -> ${fr2(cor.apres)}$desc"
                )
            }
            if (restantes > 0) ligne("Autres corrections", "... et $restantes autre(s)")
            y -= 4.0
        }

        // Nord
        section("ORIENTATION (NORD)")
        val nord = piece.nord
        if (nord == null) {
            ligne("Orientation", "Non renseignée")
        } else {
            val ref = when (nord.reference.lowercase()) {
                "geographique" -> "Géographique"
                "magnetique" -> "Magnétique"
                else -> nord.reference
            }
            ligne("Référence", "$ref (approximatif)")
            ligne("Angle de l'axe X", "${fr1(nord.angleAxeXDeg)} °")
            ligne("Dispersion", "${fr1(nord.dispersionDeg)} °")
            ligne("Mesures valides", "${nord.mesuresValides}")
            ligne("Statut", nord.statut)
            if (nord.declinaisonDeg != null) {
                ligne("Déclinaison", "${fr1(nord.declinaisonDeg)} °")
            }
        }
        y -= 4.0

        // Contrôle d'échelle
        section("CONTROLE D'ECHELLE")
        val echelle = piece.echelle
        if (echelle == null) {
            ligne("Contrôle A4", "Non effectué")
        } else {
            ligne("Méthode", echelle.methode)
            ligne("Écart constaté", "${fr2(echelle.ecartPct)} %")
            ligne("Statut", echelle.statut.ifBlank { "-" })
            if (echelle.cotesM.isNotEmpty()) {
                ligne(
                    "Cotes mesurées",
                    echelle.cotesM.joinToString(" / ") { "${fr2(it)} m" }
                )
            }
            if (echelle.theoriqueM.isNotEmpty()) {
                ligne(
                    "Cotes théoriques",
                    echelle.theoriqueM.joinToString(" / ") { "${fr2(it)} m" }
                )
            }
        }
        y -= 8.0

        // Métré
        if (options.avecMetre) {
            val metre = calculerMetre(piece)
            dessinerTableauMetre(c, metre, xg, xd, y)
        }

        // Pied de page
        c.trait(0.70, 0.70, 0.74)
        c.epaisseur(0.4)
        c.segment(xg, 32.0, xd, 32.0)
        c.remplissage(0.35, 0.35, 0.40)
        c.texte(xg, 20.0, 6.5, "Cotes indicatives - ne constitue pas un mesurage au sens de la loi Carrez ni un relevé de géomètre")
        c.texte(xd, 20.0, 6.5, "Plan3D", align = 2)

        return Page(c.resultat(), pageW, pageH)
    }

    /** Dessine le tableau du métré à partir de l'ordonnée [yDebut] et renvoie l'ordonnée finale. */
    private fun dessinerTableauMetre(c: Canvas, metre: Metre, xg: Double, xd: Double, yDebut: Double): Double {
        var y = yDebut
        c.remplissage(0.14, 0.22, 0.40)
        c.texte(xg, y, 9.3, "METRE", gras = true)
        c.trait(0.14, 0.22, 0.40)
        c.epaisseur(0.7)
        c.segment(xg, y - 3.0, xd, y - 3.0)
        y -= 16.0

        val xVal = xg + 330.0
        val xUnite = xVal + 8.0

        c.remplissage(0.15, 0.15, 0.18)
        c.texte(xg + 4.0, y, 8.0, "Quantité", gras = true)
        c.texte(xVal, y, 8.0, "Valeur", gras = true, align = 2)
        c.texte(xUnite, y, 8.0, "Unité", gras = true)
        y -= 4.0
        c.trait(0.55, 0.55, 0.60)
        c.epaisseur(0.4)
        c.segment(xg, y, xd, y)
        y -= 12.0

        fun ligne(label: String, valeur: String, unite: String) {
            c.remplissage(0.20, 0.20, 0.24)
            c.texte(xg + 4.0, y, 8.3, label)
            c.remplissage(0.06, 0.06, 0.08)
            c.texte(xVal, y, 8.3, valeur, gras = true, align = 2)
            c.remplissage(0.30, 0.30, 0.34)
            c.texte(xUnite, y, 8.3, unite)
            y -= 12.5
        }

        ligne("Surface de sol", fr2(metre.surfaceSol), "m²")
        ligne("Surface de plafond", fr2(metre.surfacePlafond), "m²")
        ligne("Surface de murs brute", fr2(metre.mursBrut), "m²")
        ligne("Surface de murs nette", fr2(metre.mursNet), "m²")
        ligne("Linéaire de plinthes", fr2(metre.plinthes), "m")
        ligne("Périmètre", fr2(metre.perimetre), "m")
        ligne("Volume", fr2(metre.volume), "m³")
        ligne("Ouvertures", "${metre.ouvertures.size}", "u")

        val plafondLignes = 8
        for ((i, o) in metre.ouvertures.withIndex()) {
            if (i >= plafondLignes) {
                c.remplissage(0.35, 0.35, 0.40)
                c.texte(
                    xg + 12.0, y, 7.8,
                    "... et ${metre.ouvertures.size - plafondLignes} autre(s) ouverture(s)"
                )
                y -= 12.0
                break
            }
            val texte = "${o.type} : ${fr2(o.largeur)} x ${fr2(o.hauteur)} m" +
                if (o.allege > 0.02) " (allège ${fr2(o.allege)} m)" else ""
            c.remplissage(0.30, 0.30, 0.34)
            c.texte(xg + 12.0, y, 7.8, texte)
            y -= 12.0
        }
        return y
    }

    /** Page dédiée au tableau des quantités (quand le rapport est désactivé). */
    private fun pageMetre(piece: Piece, options: Options, nomProjet: String): Page {
        val pageW = if (options.formatA3) 842.0 else 595.0
        val pageH = if (options.formatA3) 1191.0 else 842.0
        val c = Canvas()
        c.remplissage(1.0, 1.0, 1.0)
        c.rectangle(0.0, 0.0, pageW, pageH, remplir = true, contour = false)
        c.extremites(true)

        val xg = 36.0
        val xd = pageW - 36.0
        var y = pageH - 48.0
        c.remplissage(0.10, 0.10, 0.12)
        c.texte(xg, y, 14.0, "Tableau des quantités (métré)", gras = true)
        y -= 16.0
        c.remplissage(0.38, 0.38, 0.42)
        val st = buildString {
            append("Pièce : ${piece.nom.ifBlank { "-" }}")
            if (nomProjet.isNotBlank()) append(" - Projet : $nomProjet")
        }
        c.texte(xg, y, 8.8, st)
        y -= 26.0
        dessinerTableauMetre(c, calculerMetre(piece), xg, xd, y)

        c.trait(0.70, 0.70, 0.74)
        c.epaisseur(0.4)
        c.segment(xg, 32.0, xd, 32.0)
        c.remplissage(0.35, 0.35, 0.40)
        c.texte(xg, 20.0, 6.5, "Cotes indicatives - ne constitue pas un mesurage au sens de la loi Carrez ni un relevé de géomètre")
        c.texte(xd, 20.0, 6.5, "Plan3D", align = 2)
        return Page(c.resultat(), pageW, pageH)
    }

    // ---------------------------------------------------------------------
    // Projet : tableau récapitulatif des surfaces (paysage A4)
    // ---------------------------------------------------------------------

    private fun pagesSynthese(projet: Project, pieces: List<Piece>): List<Page> {
        val pageW = 842.0
        val pageH = 595.0
        val resultats = mutableListOf<Page>()
        val parPage = 22

        if (pieces.isEmpty()) {
            val c = Canvas()
            c.remplissage(1.0, 1.0, 1.0)
            c.rectangle(0.0, 0.0, pageW, pageH, remplir = true, contour = false)
            c.remplissage(0.10, 0.10, 0.12)
            c.texte(36.0, pageH - 48.0, 15.0, "Tableau des surfaces - ${projet.nom.ifBlank { "Projet" }}", gras = true)
            c.remplissage(0.35, 0.35, 0.40)
            c.texte(36.0, pageH - 78.0, 10.0, "Aucune pièce dans ce projet.")
            resultats.add(Page(c.resultat(), pageW, pageH))
            return resultats
        }

        // Regroupement par niveau pour préfixer le nom de la pièce si besoin
        val niveauDe = mutableMapOf<Piece, String>()
        for (niveau in projet.niveaux) {
            for (p in niveau.pieces) niveauDe[p] = niveau.nom
        }
        val plusieursNiveaux = projet.niveaux.size > 1

        val metres = pieces.map { calculerMetre(it) }
        val total = Metre(
            surfaceSol = metres.sumOf { it.surfaceSol },
            surfacePlafond = metres.sumOf { it.surfacePlafond },
            mursBrut = metres.sumOf { it.mursBrut },
            mursNet = metres.sumOf { it.mursNet },
            plinthes = metres.sumOf { it.plinthes },
            perimetre = metres.sumOf { it.perimetre },
            volume = metres.sumOf { it.volume },
            ouvertures = metres.flatMap { it.ouvertures }
        )

        val nbPages = (pieces.size + parPage - 1) / parPage
        for (pageIdx in 0 until nbPages) {
            val c = Canvas()
            c.remplissage(1.0, 1.0, 1.0)
            c.rectangle(0.0, 0.0, pageW, pageH, remplir = true, contour = false)
            c.extremites(true)

            val xg = 36.0
            val xd = pageW - 36.0
            var y = pageH - 44.0
            c.remplissage(0.10, 0.10, 0.12)
            val titre = if (nbPages > 1) {
                "Tableau des surfaces - ${projet.nom.ifBlank { "Projet" }} (${pageIdx + 1}/$nbPages)"
            } else {
                "Tableau des surfaces - ${projet.nom.ifBlank { "Projet" }}"
            }
            c.texte(xg, y, 14.0, titre, gras = true)
            y -= 15.0
            c.remplissage(0.38, 0.38, 0.42)
            c.texte(xg, y, 8.5, "Projet créé le : ${projet.creeLe.ifBlank { "-" }} - ${pieces.size} pièce(s)")
            y -= 22.0

            // Colonnes : nom à gauche, valeurs alignées à droite
            val cSol = 360.0
            val cPlaf = 432.0
            val cBrut = 510.0
            val cNet = 585.0
            val cPlinthes = 660.0
            val cPerim = 725.0
            val cVol = 800.0

            c.remplissage(0.14, 0.22, 0.40)
            c.texte(xg, y, 8.3, "Pièce", gras = true)
            c.texte(cSol, y, 8.3, "Sol m²", gras = true, align = 2)
            c.texte(cPlaf, y, 8.3, "Plafond m²", gras = true, align = 2)
            c.texte(cBrut, y, 8.3, "Murs brut m²", gras = true, align = 2)
            c.texte(cNet, y, 8.3, "Murs net m²", gras = true, align = 2)
            c.texte(cPlinthes, y, 8.3, "Plinthes m", gras = true, align = 2)
            c.texte(cPerim, y, 8.3, "Périmètre m", gras = true, align = 2)
            c.texte(cVol, y, 8.3, "Volume m³", gras = true, align = 2)
            y -= 5.0
            c.trait(0.14, 0.22, 0.40)
            c.epaisseur(0.7)
            c.segment(xg, y, xd, y)
            y -= 16.0

            val debut = pageIdx * parPage
            val fin = min(debut + parPage, pieces.size)
            for (i in debut until fin) {
                val p = pieces[i]
                val m = metres[i]
                val nom = if (plusieursNiveaux) {
                    val niv = niveauDe[p] ?: ""
                    if (niv.isNotBlank()) "$niv - ${p.nom}" else p.nom
                } else {
                    p.nom
                }
                c.remplissage(0.15, 0.15, 0.18)
                c.texte(xg, y, 8.3, nom.ifBlank { "-" })
                c.remplissage(0.08, 0.08, 0.10)
                c.texte(cSol, y, 8.3, fr2(m.surfaceSol), align = 2)
                c.texte(cPlaf, y, 8.3, fr2(m.surfacePlafond), align = 2)
                c.texte(cBrut, y, 8.3, fr2(m.mursBrut), align = 2)
                c.texte(cNet, y, 8.3, fr2(m.mursNet), align = 2)
                c.texte(cPlinthes, y, 8.3, fr2(m.plinthes), align = 2)
                c.texte(cPerim, y, 8.3, fr2(m.perimetre), align = 2)
                c.texte(cVol, y, 8.3, fr2(m.volume), align = 2)
                y -= 15.0
                c.trait(0.80, 0.80, 0.84)
                c.epaisseur(0.3)
                c.segment(xg, y + 4.0, xd, y + 4.0)
            }
            if (pageIdx == nbPages - 1) {
                y -= 4.0
                c.trait(0.14, 0.22, 0.40)
                c.epaisseur(0.9)
                c.segment(xg, y + 10.0, xd, y + 10.0)
                c.remplissage(0.10, 0.10, 0.12)
                c.texte(xg, y, 8.8, "TOTAL (${pieces.size} pièce(s))", gras = true)
                c.texte(cSol, y, 8.8, fr2(total.surfaceSol), gras = true, align = 2)
                c.texte(cPlaf, y, 8.8, fr2(total.surfacePlafond), gras = true, align = 2)
                c.texte(cBrut, y, 8.8, fr2(total.mursBrut), gras = true, align = 2)
                c.texte(cNet, y, 8.8, fr2(total.mursNet), gras = true, align = 2)
                c.texte(cPlinthes, y, 8.8, fr2(total.plinthes), gras = true, align = 2)
                c.texte(cPerim, y, 8.8, fr2(total.perimetre), gras = true, align = 2)
                c.texte(cVol, y, 8.8, fr2(total.volume), gras = true, align = 2)
            }

            c.trait(0.70, 0.70, 0.74)
            c.epaisseur(0.4)
            c.segment(xg, 32.0, xd, 32.0)
            c.remplissage(0.35, 0.35, 0.40)
            c.texte(xg, 20.0, 6.5, "Cotes indicatives - ne constitue pas un mesurage au sens de la loi Carrez ni un relevé de géomètre")
            c.texte(xd, 20.0, 6.5, "Plan3D", align = 2)

            resultats.add(Page(c.resultat(), pageW, pageH))
        }
        return resultats
    }
}
