package fr.fh.plan3d.metre

import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Poi
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Wall
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetreTest {

    private fun pieceSejour(): Piece {
        val p = Piece(id = "p1", nom = "Séjour", type = "sejour", hauteurM = 2.50)
        p.murs.addAll(listOf(
            Wall("m1", Pt(0.0, 0.0), Pt(4.0, 0.0)),
            Wall("m2", Pt(4.0, 0.0), Pt(4.0, 3.0)),
            Wall("m3", Pt(4.0, 3.0), Pt(0.0, 3.0)),
            Wall("m4", Pt(0.0, 3.0), Pt(0.0, 0.0))
        ))
        p.ouvertures.add(Opening("o1", "m1", "porte", 0.85, 0.83, 2.04, 0.0))
        p.ouvertures.add(Opening("o2", "m2", "fenetre", 1.00, 1.20, 1.35, 0.95))
        p.pointsInteret.add(Poi("pt1", "prise", 1.0, 0.0, 1.1))
        p.pointsInteret.add(Poi("pt2", "prise", 3.0, 0.0, 1.1))
        p.pointsInteret.add(Poi("pt3", "prise", 2.0, 0.0, 1.1, statut = "propose"))
        p.pointsInteret.add(Poi("pt4", "interrupteur", 0.3, 0.0, 1.2))
        return p
    }

    @Test fun metre_piece_4x3_avec_porte_et_fenetre_valeurs_calculees_a_la_main() {
        val m = Metre.calculer(pieceSejour(), RegleDeduction.TOUTES, 0.0, "RDC", 2.5)
        assertEquals("Séjour", m.nom)
        assertEquals("RDC", m.niveau)
        // sol = 4 x 3 = 12 ; plafond = 12 ; perimetre = 14 ; mur brut = 14 x 2,5 = 35.
        assertEquals(12.0, m.solM2, 1e-9)
        assertEquals(12.0, m.plafondM2, 1e-9)
        assertEquals(14.0, m.perimetreM, 1e-9)
        assertEquals(35.0, m.mursBrutM2, 1e-9)
        // Deduction = 0,83 x 2,04 + 1,20 x 1,35 = 1,6932 + 1,62 = 3,3132.
        assertEquals(35.0 - 3.3132, m.mursNetM2, 0.005)
        assertEquals(31.69, m.mursNetM2, 1e-9)
        // Plinthes = 14 - 0,83 (la fenetre ne touche pas le sol) = 13,17.
        assertEquals(13.17, m.plinthesM, 1e-9)
        assertEquals(30.0, m.volumeM3, 1e-9)
        assertEquals(2, m.ouvertures.size)
        assertEquals("porte", m.ouvertures[0].type)
        assertEquals(2.04, m.ouvertures[0].hauteurM, 1e-9)
        assertEquals("fenetre", m.ouvertures[1].type)
        assertEquals(0.95, m.ouvertures[1].allegeM, 1e-9)
        // Points d'interet : seuls les "valide" sont comptes.
        assertEquals(2, m.pointsInteret["prise"])
        assertEquals(1, m.pointsInteret["interrupteur"])
        assertEquals(2, m.pointsInteret.size)
        assertEquals(2.5, m.incertitudeRelativePct, 1e-9)
    }

    @Test fun regle_au_dessus_du_seuil() {
        // Seuil 1,65 : porte 1,6932 deduite, fenetre 1,62 non deduite.
        val m = Metre.calculer(pieceSejour(), RegleDeduction.AU_DESSUS_SEUIL, 1.65)
        assertEquals(35.0 - 1.6932, m.mursNetM2, 0.005)
        assertEquals(33.31, m.mursNetM2, 1e-9)
        // Plinthes inchangees : la porte touche le sol.
        assertEquals(13.17, m.plinthesM, 1e-9)
        // Avec un seuil plus bas, tout est deduit.
        val m2 = Metre.calculer(pieceSejour(), RegleDeduction.AU_DESSUS_SEUIL, 1.0)
        assertEquals(31.69, m2.mursNetM2, 1e-9)
    }

    @Test fun piece_vide_ou_degeneree_donne_des_zeros() {
        val vide = Piece(id = "v", nom = "Vide")
        val m = Metre.calculer(vide)
        assertEquals(0.0, m.solM2, 0.0)
        assertEquals(0.0, m.mursBrutM2, 0.0)
        assertEquals(0.0, m.mursNetM2, 0.0)
        assertEquals(0.0, m.volumeM3, 0.0)
        assertTrue(m.ouvertures.isEmpty())
        assertTrue(m.pointsInteret.isEmpty())
        // Ouvertures seules sans murs : murs nets ne deviennent pas negatifs.
        val seule = Piece(id = "s", nom = "Seule", hauteurM = 2.5)
        seule.ouvertures.add(Opening("o", "m1", "porte", 0.0, 0.9, 2.0, 0.0))
        val ms = Metre.calculer(seule)
        assertEquals(0.0, ms.mursNetM2, 0.0)
        assertEquals(0.0, ms.plinthesM, 0.0)
    }

    @Test fun ouverture_d_un_autre_mur_ignoree() {
        val p = pieceSejour()
        p.ouvertures.add(Opening("o3", "autre", "porte", 0.0, 0.9, 2.0, 0.0))
        val m = Metre.calculer(p)
        assertEquals(2, m.ouvertures.size)
        assertEquals(31.69, m.mursNetM2, 1e-9)
    }

    @Test fun json_metre_structure_et_valeurs() {
        val m = Metre.calculer(pieceSejour(), RegleDeduction.TOUTES, 0.0, "RDC", 2.5)
        val json = Metre.jsonProjet("Appartement", listOf(m), RegleDeduction.TOUTES)
        val root = JSONObject(json)
        assertEquals("plan3d-metre", root.getString("format"))
        assertEquals(1, root.getInt("version"))
        val u = root.getJSONObject("unites")
        assertEquals("m", u.getString("longueur"))
        assertEquals("m2", u.getString("surface"))
        assertEquals("m3", u.getString("volume"))
        assertEquals("Appartement", root.getString("projet"))
        assertEquals("toutes", root.getJSONObject("regle_deduction_ouvertures").getString("mode"))
        val piece = root.getJSONArray("pieces").getJSONObject(0)
        assertEquals("Séjour", piece.getString("nom"))
        assertEquals("RDC", piece.getString("niveau"))
        assertEquals(12.0, piece.getDouble("sol_m2"), 1e-9)
        assertEquals(12.0, piece.getDouble("plafond_m2"), 1e-9)
        assertEquals(35.0, piece.getDouble("murs_brut_m2"), 1e-9)
        assertEquals(31.69, piece.getDouble("murs_net_m2"), 1e-9)
        assertEquals(13.17, piece.getDouble("plinthes_m"), 1e-9)
        assertEquals(14.0, piece.getDouble("perimetre_m"), 1e-9)
        assertEquals(30.0, piece.getDouble("volume_m3"), 1e-9)
        assertEquals(2.5, piece.getDouble("incertitude_relative_pct"), 1e-9)
        val ouvs = piece.getJSONArray("ouvertures")
        assertEquals(2, ouvs.length())
        val porte = ouvs.getJSONObject(0)
        assertEquals("porte", porte.getString("type"))
        assertEquals(0.83, porte.getDouble("largeur_m"), 1e-9)
        assertEquals(2.04, porte.getDouble("hauteur_m"), 1e-9)
        assertEquals(0.0, porte.getDouble("allege_m"), 1e-9)
        val fen = ouvs.getJSONObject(1)
        assertEquals(0.95, fen.getDouble("allege_m"), 1e-9)
        val pts = piece.getJSONObject("points_interet")
        assertEquals(2, pts.getInt("prise"))
        assertEquals(1, pts.getInt("interrupteur"))
        // Toutes les cles attendues du § 7.15.
        for (cle in listOf("nom", "niveau", "sol_m2", "plafond_m2", "murs_brut_m2", "murs_net_m2",
            "plinthes_m", "perimetre_m", "volume_m3", "ouvertures", "points_interet", "incertitude_relative_pct")) {
            assertTrue("cle $cle", piece.has(cle))
        }
    }

    @Test fun json_regle_seuil_et_aller_retour() {
        val m = Metre.calculer(pieceSejour(), RegleDeduction.AU_DESSUS_SEUIL, 1.65)
        val json = Metre.jsonProjet("Appart", listOf(m), RegleDeduction.AU_DESSUS_SEUIL, 1.65)
        val root = JSONObject(json)
        val regle = root.getJSONObject("regle_deduction_ouvertures")
        assertEquals("au_dessus_seuil", regle.getString("mode"))
        assertEquals(1.65, regle.getDouble("seuil_m2"), 1e-9)
        // Aller-retour : versJson -> JSONObject reproduit les memes valeurs.
        val mp = Metre.calculer(pieceSejour(), RegleDeduction.AU_DESSUS_SEUIL, 1.65)
        val obj = JSONObject(Metre.versJson(mp))
        assertEquals(mp.nom, obj.getString("nom"))
        assertEquals(mp.mursNetM2, obj.getDouble("murs_net_m2"), 1e-9)
        assertEquals(mp.solM2, obj.getDouble("sol_m2"), 1e-9)
        assertEquals(mp.plinthesM, obj.getDouble("plinthes_m"), 1e-9)
        assertTrue(obj.getJSONArray("ouvertures").length() == 2)
        assertFalse(obj.isNull("points_interet"))
    }

    @Test fun csv_bom_crlf_et_valeurs() {
        val m = Metre.calculer(pieceSejour(), RegleDeduction.TOUTES, 0.0, "RDC", 2.5)
        val csv = Metre.versCsv(listOf(m))
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\r\n"))
        val lignes = csv.trimEnd('\r', '\n').split("\r\n")
        assertEquals(2, lignes.size)
        assertTrue(lignes[0].contains("nom;niveau;sol_m2"))
        val cols = lignes[1].split(';')
        assertEquals("Séjour", cols[0])
        assertEquals("RDC", cols[1])
        assertEquals("12.00", cols[2])
        assertEquals("31.69", cols[5])
        assertEquals("13.17", cols[6])
        assertEquals("2", cols[9])
        assertEquals("prise=2 interrupteur=1", cols[10])
    }

    @Test fun totaux_somme_les_pieces() {
        val m1 = Metre.calculer(pieceSejour(), niveau = "RDC")
        val p2 = PartieDeux().piece()
        val m2 = Metre.calculer(p2, niveau = "RDC")
        val t = Metre.totaux(listOf(m1, m2))
        assertEquals("Total", t.nom)
        assertEquals(m1.solM2 + m2.solM2, t.solM2, 1e-9)
        assertEquals(m1.mursBrutM2 + m2.mursBrutM2, t.mursBrutM2, 1e-9)
        assertEquals(m1.mursNetM2 + m2.mursNetM2, t.mursNetM2, 1e-9)
        assertEquals(m1.plinthesM + m2.plinthesM, t.plinthesM, 1e-9)
        assertEquals(m1.volumeM3 + m2.volumeM3, t.volumeM3, 1e-9)
        assertEquals(m1.ouvertures.size + m2.ouvertures.size, t.ouvertures.size)
        assertEquals((m1.pointsInteret["prise"] ?: 0) + (m2.pointsInteret["prise"] ?: 0), t.pointsInteret["prise"])
        val vide = Metre.totaux(emptyList())
        assertEquals(0.0, vide.solM2, 0.0)
        assertEquals(0.0, vide.incertitudeRelativePct, 0.0)
    }

    // Deuxieme piece : 2 m x 2 m, hauteur 2,5 m, sans ouverture -> sol 4, brut 4 x 2,5 = 10.
    private class PartieDeux {
        fun piece(): Piece {
            val p = Piece(id = "p2", nom = "WC", hauteurM = 2.50)
            p.murs.addAll(listOf(
                Wall("m1", Pt(0.0, 0.0), Pt(2.0, 0.0)),
                Wall("m2", Pt(2.0, 0.0), Pt(2.0, 2.0)),
                Wall("m3", Pt(2.0, 2.0), Pt(0.0, 2.0)),
                Wall("m4", Pt(0.0, 2.0), Pt(0.0, 0.0))
            ))
            p.pointsInteret.add(Poi("pt", "prise", 1.0, 0.0, 1.1))
            return p
        }
    }
}
