package fr.fh.plan3d.export

import fr.fh.plan3d.model.Correction
import fr.fh.plan3d.model.Level
import fr.fh.plan3d.model.NordInfo
import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Poi
import fr.fh.plan3d.model.Project
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.ScaleCheck
import fr.fh.plan3d.model.Score
import fr.fh.plan3d.model.Wall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Tests du générateur PDF : structure binaire (xref, startxref, pages),
 * contenu textuel, options et déterminisme. Les tests écrivent aussi des
 * PDF d'essai dans /tmp/plan3d_essai pour un contrôle externe (pdfinfo,
 * pdftotext, pdftoppm).
 */
class PlanPdfTest {

    // ---------------------------------------------------------------------
    // Jeux de données
    // ---------------------------------------------------------------------

    private fun pieceRect(
        id: String = "p1",
        nom: String = "Séjour",
        largeur: Double = 4.0,
        profondeur: Double = 3.0,
        hauteur: Double = 2.5
    ): Piece {
        val p = Piece(
            id = id,
            nom = nom,
            type = "sejour",
            hauteurM = hauteur,
            date = "2026-12-19",
            telephone = "06 12 34 56 78"
        )
        p.murs.add(Wall("m1", Pt(0.0, 0.0), Pt(largeur, 0.0), epaisseurM = 0.10))
        p.murs.add(Wall("m2", Pt(largeur, 0.0), Pt(largeur, profondeur), epaisseurM = 0.10))
        p.murs.add(Wall("m3", Pt(largeur, profondeur), Pt(0.0, profondeur), epaisseurM = 0.10))
        p.murs.add(Wall("m4", Pt(0.0, profondeur), Pt(0.0, 0.0), epaisseurM = 0.10))
        return p
    }

    private fun pieceComplete(): Piece {
        val p = pieceRect()
        p.ouvertures.add(Opening("o1", "m1", "porte", 1.0, 0.9, 2.04, 0.0))
        p.ouvertures.add(Opening("o2", "m3", "fenetre", 1.0, 1.2, 1.35, 0.95))
        p.pointsInteret.add(Poi("poi1", "prise", 1.2, 0.5, 0.3, "m1"))
        p.score = Score(
            total = 88,
            tronconsValidesPct = 96,
            anglesValidesPct = 100,
            confianceMoyennePct = 92,
            ecartBouclageCm = 2.5,
            partExtrapolePct = 4
        )
        p.nord = NordInfo(
            reference = "magnetique",
            angleAxeXDeg = 37.5,
            dispersionDeg = 6.2,
            mesuresValides = 7,
            statut = "fiable"
        )
        p.echelle = ScaleCheck(
            ecartPct = 1.2,
            methode = "a4",
            statut = "correct",
            cotesM = listOf(0.297, 0.210),
            theoriqueM = listOf(0.297, 0.210)
        )
        p.corrections.add(Correction("orthogonalisation", 1.4, 0.0, true, "angle ramené à 90°"))
        p.corrections.add(Correction("fermeture", 3.2, 0.0, false, "répartition du bouclage"))
        return p
    }

    // ---------------------------------------------------------------------
    // Outils de lecture du PDF
    // ---------------------------------------------------------------------

    /** Les octets PDF sont lus en ISO-8859-1 : 1 caractère = 1 octet, donc les offsets restent exacts. */
    private fun latin1(bytes: ByteArray): String = String(bytes, Charsets.ISO_8859_1)

    private fun windows1252(bytes: ByteArray): String = String(bytes, java.nio.charset.Charset.forName("windows-1252"))

    /**
     * Vérifie la structure complète du PDF : en-tête, table xref avec offsets
     * exacts, trailer, startxref, nombre de pages et fin de fichier.
     */
    private fun verifierStructure(pdf: ByteArray, pagesAttendues: Int) {
        val s = latin1(pdf)
        assertTrue("En-tête PDF 1.4", s.startsWith("%PDF-1.4\n"))
        assertTrue("Fin %%EOF", s.trimEnd().endsWith("%%EOF"))

        val idxStart = s.lastIndexOf("startxref")
        assertTrue("startxref présent", idxStart > 0)
        val debutXref = s.substring(idxStart + "startxref".length).trim().split(Regex("\\s+"))[0].toInt()
        assertEquals("startxref pointe sur xref", "xref", s.substring(debutXref, debutXref + 4))

        val lignes = s.substring(debutXref).split("\n")
        assertEquals("xref", lignes[0].trim())
        val entete = lignes[1].trim().split(" ")
        assertEquals("0", entete[0])
        val nbObjets = entete[1].toInt()
        // L'objet 0 est libre
        val libre = lignes[2]
        assertEquals(20, libre.length + 1) // 19 caractères + \n => 20 octets par entrée
        assertTrue(libre.startsWith("0000000000 65535 f"))

        for (i in 1 until nbObjets) {
            val entree = lignes[2 + i] + "\n"
            assertEquals("Entrée xref de 20 octets", 20, entree.length)
            val offset = entree.substring(0, 10).toInt()
            val attendu = "$i 0 obj"
            assertEquals(
                "Offset de l'objet $i",
                attendu,
                s.substring(offset, offset + attendu.length)
            )
            assertTrue("Objet $i marqué utilisé", entree.substring(17, 18) == "n")
            // Vérifie que l'objet se termine bien avant l'objet suivant
            assertTrue("Objet $i non vide", offset < debutXref)
        }

        val trailer = s.substring(s.lastIndexOf("trailer"))
        assertTrue("Trailer /Size", trailer.contains("/Size $nbObjets"))
        assertTrue("Trailer /Root", trailer.contains("/Root 1 0 R"))
        assertTrue("Objet 1 = catalogue", s.contains("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>"))

        val mCount = Regex("/Type /Pages /Kids \\[.*?\\] /Count (\\d+)").find(s)
        assertNotNull("Arbre des pages", mCount)
        assertEquals("Nombre de pages annoncé", pagesAttendues, mCount!!.groupValues[1].toInt())
        val pagesReelles = Regex("/Type /Page /Parent").findAll(s).count()
        assertEquals("Nombre de pages réelles", pagesAttendues, pagesReelles)
    }

    /** Décode le PDF en Windows-1252 et retire les échappements des chaînes littérales. */
    private fun contientTexte(pdf: ByteArray, texte: String): Boolean {
        val brut = windows1252(pdf)
            .replace("\\\\", "\\")
            .replace("\\(", "(")
            .replace("\\)", ")")
        return brut.contains(texte)
    }

    // ---------------------------------------------------------------------
    // Tests
    // ---------------------------------------------------------------------

    @Test
    fun structurePdfValideA4UnePagePlanEtRapport() {
        val pdf = PlanPdf.exporter(pieceComplete())
        verifierStructure(pdf, 2)
        assertTrue(latin1(pdf).contains("/MediaBox [0 0 595 842]"))
        assertTrue(latin1(pdf).contains("/BaseFont /Helvetica /Encoding /WinAnsiEncoding"))
        assertTrue(latin1(pdf).contains("/BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding"))
    }

    @Test
    fun page1ContientCartoucheCotesEtAvertissement() {
        val pdf = PlanPdf.exporter(pieceComplete())
        assertTrue(contientTexte(pdf, "Plan coté - Séjour"))
        assertTrue(contientTexte(pdf, "Projet : -"))
        assertTrue(contientTexte(pdf, "Pièce : Séjour"))
        assertTrue(contientTexte(pdf, "Téléphone : 06 12 34 56 78"))
        assertTrue(contientTexte(pdf, "Date : 2026-12-19"))
        assertTrue(contientTexte(pdf, "Échelle : 1/50"))
        assertTrue(contientTexte(pdf, "Hauteur sous plafond : 2,50 m"))
        assertTrue(contientTexte(pdf, "Surface au sol : 12,00 m²"))
        assertTrue(contientTexte(pdf, "Périmètre : 14,00 m"))
        // Cotes des murs en cm
        assertTrue(contientTexte(pdf, "400 cm"))
        assertTrue(contientTexte(pdf, "300 cm"))
        // Cote de la porte (90 cm) et de la fenêtre (120 cm)
        assertTrue(contientTexte(pdf, "90 cm"))
        assertTrue(contientTexte(pdf, "120 cm"))
        // Avertissement réglementaire, au mot près
        assertTrue(
            contientTexte(
                pdf,
                "Cotes indicatives - ne constitue pas un mesurage au sens de la loi Carrez ni un relevé de géomètre"
            )
        )
        assertTrue(contientTexte(pdf, "Nord magnétique (approximatif)"))
    }

    @Test
    fun page2ContientRapportScoreNordEchelleEtMetre() {
        val pdf = PlanPdf.exporter(pieceComplete())
        assertTrue(contientTexte(pdf, "Rapport de relevé"))
        assertTrue(contientTexte(pdf, "Score global"))
        assertTrue(contientTexte(pdf, "88 / 100 (Excellent)"))
        assertTrue(contientTexte(pdf, "Tronçons valides"))
        assertTrue(contientTexte(pdf, "96 %"))
        assertTrue(contientTexte(pdf, "Angles valides"))
        assertTrue(contientTexte(pdf, "Écart de bouclage (score)"))
        assertTrue(contientTexte(pdf, "2,50 cm"))
        assertTrue(contientTexte(pdf, "1 appliquées / 1 non appliquées"))
        assertTrue(contientTexte(pdf, "Nord magnétique"))
        assertTrue(contientTexte(pdf, "37,5 °"))
        assertTrue(contientTexte(pdf, "6,2 °"))
        assertTrue(contientTexte(pdf, "CONTROLE D'ECHELLE"))
        assertTrue(contientTexte(pdf, "Méthode"))
        assertTrue(contientTexte(pdf, "1,20 %"))
        // Tableau du métré
        assertTrue(contientTexte(pdf, "METRE"))
        assertTrue(contientTexte(pdf, "Surface de sol"))
        assertTrue(contientTexte(pdf, "Surface de plafond"))
        assertTrue(contientTexte(pdf, "Surface de murs brute"))
        assertTrue(contientTexte(pdf, "Surface de murs nette"))
        assertTrue(contientTexte(pdf, "Linéaire de plinthes"))
        assertTrue(contientTexte(pdf, "Volume"))
        assertTrue(contientTexte(pdf, "Ouvertures"))
        // 4 murs x 2,5 m x (surface) : murs bruts = (4+3+4+3)*2,5 = 35,00 m²
        assertTrue(contientTexte(pdf, "35,00"))
        // Volume = 12 x 2,5 = 30,00 m³
        assertTrue(contientTexte(pdf, "30,00"))
    }

    @Test
    fun optionsSansRapportNiMetreDonneUneSeulePage() {
        val pdf = PlanPdf.exporter(pieceComplete(), PlanPdf.Options(avecRapport = false, avecMetre = false))
        verifierStructure(pdf, 1)
        assertTrue(contientTexte(pdf, "Plan coté - Séjour"))
    }

    @Test
    fun optionsMetreSeulDonneDeuxPages() {
        val pdf = PlanPdf.exporter(pieceComplete(), PlanPdf.Options(avecRapport = false, avecMetre = true))
        verifierStructure(pdf, 2)
        assertTrue(contientTexte(pdf, "Tableau des quantités (métré)"))
        assertTrue(contientTexte(pdf, "Surface de murs nette"))
    }

    @Test
    fun formatA3UtiliseLaBonneTailleDePage() {
        val pdf = PlanPdf.exporter(pieceComplete(), PlanPdf.Options(formatA3 = true))
        verifierStructure(pdf, 2)
        assertTrue(latin1(pdf).contains("/MediaBox [0 0 842 1191]"))
    }

    @Test
    fun echelle100EtEchelleAutomatique() {
        val pdf100 = PlanPdf.exporter(pieceComplete(), PlanPdf.Options(echelle = 100, avecRapport = false, avecMetre = false))
        verifierStructure(pdf100, 1)
        assertTrue(contientTexte(pdf100, "Échelle : 1/100"))

        val pdfAuto = PlanPdf.exporter(pieceComplete(), PlanPdf.Options(echelle = 0, avecRapport = false, avecMetre = false))
        verifierStructure(pdfAuto, 1)
        assertTrue(contientTexte(pdfAuto, "Échelle : ajustée"))
    }

    @Test
    fun grandPlanEchelle50EstAjustePourTenirSurLaPage() {
        val grand = pieceRect(nom = "Grand hall", largeur = 20.0, profondeur = 15.0)
        val pdf = PlanPdf.exporter(grand, PlanPdf.Options(echelle = 50, avecRapport = false, avecMetre = false))
        verifierStructure(pdf, 1)
        assertTrue(contientTexte(pdf, "1/50 (ajustée"))
    }

    @Test
    fun pieceVideProduitUnPdfValideSansException() {
        val vide = Piece(id = "vide", nom = "Pièce vide")
        val pdf = PlanPdf.exporter(vide)
        verifierStructure(pdf, 2)
        assertTrue(contientTexte(pdf, "Aucun mur relevé pour cette pièce"))
        assertTrue(contientTexte(pdf, "Surface au sol : 0,00 m²"))
        assertTrue(contientTexte(pdf, "Score"))
        assertTrue(contientTexte(pdf, "Non calculé"))
        assertTrue(contientTexte(pdf, "Orientation"))
        assertTrue(contientTexte(pdf, "Non renseignée"))
        assertTrue(contientTexte(pdf, "Contrôle A4"))
        assertTrue(contientTexte(pdf, "Non effectué"))
    }

    @Test
    fun projetDeuxPiecesProduitTroisPages() {
        val projet = Project(id = "pr1", nom = "Appartement", creeLe = "2026-12-19")
        val niveau = Level(id = "n1", nom = "RDC")
        niveau.pieces.add(pieceComplete())
        niveau.pieces.add(pieceRect(id = "p2", nom = "Chambre", largeur = 3.0, profondeur = 2.0))
        projet.niveaux.add(niveau)

        val pdf = PlanPdf.exporterProjet(projet)
        verifierStructure(pdf, 3)
        assertTrue(contientTexte(pdf, "Tableau des surfaces - Appartement"))
        assertTrue(contientTexte(pdf, "Séjour"))
        assertTrue(contientTexte(pdf, "Chambre"))
        assertTrue(contientTexte(pdf, "TOTAL (2 pièce(s))"))
        // Total des surfaces : 12 + 6 = 18 m²
        assertTrue(contientTexte(pdf, "18,00"))
    }

    @Test
    fun projetVideProduitUnPdfValide() {
        val projet = Project(id = "pr0", nom = "Projet vide")
        val pdf = PlanPdf.exporterProjet(projet)
        verifierStructure(pdf, 1)
        assertTrue(contientTexte(pdf, "Aucune pièce dans ce projet"))
    }

    @Test
    fun generationDeterministe() {
        val piece = pieceComplete()
        val a = PlanPdf.exporter(piece)
        val b = PlanPdf.exporter(piece)
        assertTrue("Deux exports identiques", a.contentEquals(b))

        val projet = Project(id = "pr1", nom = "Appartement")
        val niveau = Level(id = "n1", nom = "RDC")
        niveau.pieces.add(pieceRect(id = "p1", nom = "Séjour"))
        niveau.pieces.add(pieceRect(id = "p2", nom = "Chambre", largeur = 3.0, profondeur = 2.0))
        projet.niveaux.add(niveau)
        assertTrue("Deux exports de projet identiques", PlanPdf.exporterProjet(projet).contentEquals(PlanPdf.exporterProjet(projet)))
    }

    @Test
    fun accentsEtSymbolesSontEncodesEnWinAnsi() {
        val p = pieceRect(nom = "Séjour été ç à ù ê ô î û ï ë É À Ç ° ² €")
        val pdf = PlanPdf.exporter(p, PlanPdf.Options(avecRapport = false, avecMetre = false))
        verifierStructure(pdf, 1)
        val texte = windows1252(pdf)
        assertTrue(texte.contains("Séjour"))
        assertTrue(texte.contains("été"))
        assertTrue(texte.contains("ç à ù ê ô î û ï ë É À Ç"))
        assertTrue(texte.contains("°"))
        assertTrue(texte.contains("²"))
        assertTrue(texte.contains("€"))
        // Aucun octet UTF-8 multi-octets : le 'é' doit être l'octet unique 0xE9
        val brut = latin1(pdf)
        assertTrue(brut.contains("S\u00E9jour"))
        assertTrue(!brut.contains("S\u00C3\u00A9jour"))
    }

    @Test
    fun nordGeographiqueEtDeclinaison() {
        val p = pieceComplete()
        p.nord = NordInfo(
            reference = "geographique",
            angleAxeXDeg = -25.0,
            dispersionDeg = 4.0,
            mesuresValides = 5,
            statut = "approximatif",
            declinaisonDeg = 2.3
        )
        val pdf = PlanPdf.exporter(p)
        verifierStructure(pdf, 2)
        assertTrue(contientTexte(pdf, "Nord géographique (approximatif)"))
        assertTrue(contientTexte(pdf, "Déclinaison"))
        assertTrue(contientTexte(pdf, "2,3 °"))
    }

    @Test
    fun ecritDesPdfDEssaiPourValidationExterne() {
        val dossier = File("/tmp/plan3d_essai")
        dossier.mkdirs()
        val piece = pieceComplete()
        File(dossier, "essai_a4_1_50.pdf").writeBytes(PlanPdf.exporter(piece))
        File(dossier, "essai_a3_1_100.pdf").writeBytes(
            PlanPdf.exporter(piece, PlanPdf.Options(echelle = 100, formatA3 = true))
        )
        File(dossier, "essai_sans_rapport.pdf").writeBytes(
            PlanPdf.exporter(piece, PlanPdf.Options(avecRapport = false))
        )
        File(dossier, "essai_vide.pdf").writeBytes(PlanPdf.exporter(Piece(id = "vide", nom = "Pièce vide")))
        File(dossier, "essai_l_shape.pdf").writeBytes(PlanPdf.exporter(pieceEnL()))

        val projet = Project(id = "pr1", nom = "Appartement", creeLe = "2026-12-19")
        val niveau = Level(id = "n1", nom = "RDC")
        niveau.pieces.add(piece)
        niveau.pieces.add(pieceRect(id = "p2", nom = "Chambre", largeur = 3.0, profondeur = 2.0))
        projet.niveaux.add(niveau)
        File(dossier, "essai_projet.pdf").writeBytes(PlanPdf.exporterProjet(projet))

        for (nom in listOf(
            "essai_a4_1_50.pdf", "essai_a3_1_100.pdf", "essai_sans_rapport.pdf",
            "essai_vide.pdf", "essai_l_shape.pdf", "essai_projet.pdf"
        )) {
            val f = File(dossier, nom)
            assertTrue("Fichier $nom écrit", f.exists() && f.length() > 500)
        }
    }

    private fun pieceEnL(): Piece {
        val p = Piece(id = "l1", nom = "Pièce en L", hauteurM = 2.5, date = "2026-12-19")
        val pts = listOf(
            Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.0, 1.0),
            Pt(1.0, 1.0), Pt(1.0, 3.0), Pt(0.0, 3.0)
        )
        for (i in pts.indices) {
            p.murs.add(Wall("m${i + 1}", pts[i], pts[(i + 1) % pts.size], epaisseurM = 0.10))
        }
        p.ouvertures.add(Opening("o1", "m1", "porte", 2.0, 0.9, 2.04, 0.0))
        p.nord = NordInfo(reference = "magnetique", angleAxeXDeg = 12.0, statut = "approximatif")
        return p
    }
}
