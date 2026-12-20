package fr.fh.plan3d.ui

import fr.fh.plan3d.capture.ArSnapshot
import fr.fh.plan3d.guidance.CoverageMap
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.V3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsignesTest {

    private fun snap(
        x: Double = 0.0,
        z: Double = 0.0,
        inclinaison: Double = 0.0,
        tracking: Boolean = true
    ) = ArSnapshot(
        trackingOk = tracking,
        position = V3(x, 1.4, z),
        forward = V3(0.0, 0.0, -1.0),
        up = V3(0.0, 1.0, 0.0),
        right = V3(1.0, 0.0, 0.0),
        inclinaisonDeg = inclinaison,
        solY = -1.4
    )

    @Test
    fun cible_devant_avance() {
        val c = Consignes.vers(snap(), Pt(0.0, -3.0), "Zone à filmer")
        assertEquals(SensFleche.AVANT, c.sens)
        assertEquals("AVANCEZ", c.code)
        assertTrue(c.texte.startsWith("Avancez"))
        assertEquals(3.0, c.distanceM, 1e-6)
    }

    @Test
    fun cible_derriere_demi_tour() {
        val c = Consignes.vers(snap(), Pt(0.0, 2.0), "Zone à filmer")
        assertEquals(SensFleche.DEMI_TOUR, c.sens)
    }

    @Test
    fun cible_a_droite_tourne_a_droite() {
        val c = Consignes.vers(snap(), Pt(2.0, -2.0), "Zone à filmer")
        assertEquals(SensFleche.TOURNE_DROITE, c.sens)
        assertEquals("TOURNEZ_DROITE", c.code)
    }

    @Test
    fun cible_a_gauche_tourne_a_gauche() {
        val c = Consignes.vers(snap(), Pt(-2.0, -2.0), "Zone à filmer")
        assertEquals(SensFleche.TOURNE_GAUCHE, c.sens)
        assertEquals("TOURNEZ_GAUCHE", c.code)
    }

    @Test
    fun cible_proche_arrive() {
        val c = Consignes.vers(snap(), Pt(0.2, -0.3), "Zone à filmer")
        assertEquals(SensFleche.AUCUNE, c.sens)
        assertEquals("ARRIVE", c.code)
    }

    @Test
    fun retour_depart_proche() {
        val c = Consignes.vers(snap(), Pt(0.1, 0.2), "Revenez au point de départ")
        assertEquals(SensFleche.AUCUNE, c.sens)
        assertTrue(c.texte.contains("départ"))
    }

    @Test
    fun telephone_trop_incline_releve() {
        val c = Consignes.vers(snap(inclinaison = -50.0), Pt(0.0, -2.0), "Zone à filmer")
        assertEquals(2.0, c.distanceM, 1e-6)
        assertEquals(SensFleche.HAUT, c.sens)
        assertEquals("VISEZ_HAUT", c.code)
    }

    @Test
    fun calculer_null_si_moins_de_trois_angles() {
        val coins = listOf(Pt(0.0, 0.0), Pt(2.0, 0.0))
        assertNull(Consignes.calculer(snap(), coins, null, false))
    }

    @Test
    fun calculer_null_si_suivi_perdu() {
        val coins = listOf(Pt(0.0, 0.0), Pt(2.0, 0.0), Pt(2.0, 3.0))
        assertNull(Consignes.calculer(snap(tracking = false), coins, null, false))
    }

    @Test
    fun calculer_retour_au_depart_quand_bouclage_non_fait() {
        val coins = listOf(Pt(0.0, 0.0), Pt(2.0, 0.0), Pt(2.0, 3.0), Pt(0.0, 3.0))
        // position au milieu de la pièce, le départ (0,0) est derrière à gauche
        val c = Consignes.calculer(snap(x = 1.0, z = 1.5), coins, null, false)
        assertNotNull(c)
        assertTrue(c!!.texte.contains("départ"))
    }

    @Test
    fun calculer_vise_le_prochain_troncon_non_valide() {
        val coins = listOf(Pt(0.0, 0.0), Pt(2.0, 0.0), Pt(2.0, 2.0), Pt(0.0, 2.0))
        val couverture = CoverageMap(mursDepuisCoins(coins))
        val c = Consignes.calculer(snap(x = 1.0, z = 1.0), coins, couverture, false)
        assertNotNull(c)
        assertTrue(c!!.texte.startsWith("Tournez") || c.texte.startsWith("Avancez") || c.texte.startsWith("Approchez"))
        val cible = c.cible!!
        // la cible est sur un mur du carré [0,2]x[0,2]
        assertTrue(cible.x >= -1e-6 && cible.x <= 2.0 + 1e-6 && cible.y >= -1e-6 && cible.y <= 2.0 + 1e-6)
        assertTrue(
            cible.x < 1e-6 || cible.x > 2.0 - 1e-6 || cible.y < 1e-6 || cible.y > 2.0 - 1e-6
        )
    }

    @Test
    fun projeter_devant_au_centre() {
        val p = projeter(snap(), Pt(0.0, -5.0), 1000f, 2000f)
        assertNotNull(p)
        assertEquals(500f, p!!.x, 1f)
        // le sol est plus bas que la caméra : la balise est sous le centre de l'image
        assertTrue(p.y > 1000f)
    }

    @Test
    fun projeter_derriere_renvoie_null() {
        assertNull(projeter(snap(), Pt(0.0, 2.0), 1000f, 2000f))
    }

    @Test
    fun repli_initial_donne_une_fleche_avant() {
        val c = Consignes.repli(snap(), null)
        assertNotNull(c)
        assertEquals(SensFleche.AVANT, c!!.sens)
        assertEquals("INIT", c.code)
    }

    @Test
    fun repli_mappe_les_messages_du_moteur() {
        assertEquals(SensFleche.ARRIERE, Consignes.repli(snap(), msg("G-08"))!!.sens)
        assertEquals(SensFleche.BAS, Consignes.repli(snap(), msg("G-14"))!!.sens)
        assertEquals(SensFleche.HAUT, Consignes.repli(snap(), msg("G-15"))!!.sens)
        assertEquals(SensFleche.AVANT, Consignes.repli(snap(), msg("G-10"))!!.sens)
        assertEquals("INIT", Consignes.repli(snap(), msg("G-06"))!!.code)
        assertNull(Consignes.repli(snap(tracking = false), null))
    }

    @Test
    fun repli_trop_proche_reculer_et_trop_loin_avancer() {
        val proche = snap().copy(depth = fr.fh.plan3d.capture.DepthStats(0.3, 90.0, true))
        assertEquals(SensFleche.ARRIERE, Consignes.repli(proche, null)!!.sens)
        val loin = snap().copy(depth = fr.fh.plan3d.capture.DepthStats(6.0, 90.0, true))
        assertEquals(SensFleche.AVANT, Consignes.repli(loin, null)!!.sens)
    }

    @Test
    fun repli_telephone_incline() {
        val c = Consignes.repli(snap(inclinaison = -50.0), null)
        assertEquals(SensFleche.HAUT, c!!.sens)
    }

    private fun msg(code: String) = fr.fh.plan3d.guidance.GuidanceMessage(code, code, "", 3, "x")
}
