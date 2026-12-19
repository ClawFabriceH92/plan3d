package fr.fh.plan3d.scalecheck

import fr.fh.plan3d.model.V3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class ScaleCheckTest {

    @Test
    fun diagonale_a4_calculee_par_le_code() {
        assertEquals(hypot(ScaleCheck.A4_COURT_M, ScaleCheck.A4_LONG_M), ScaleCheck.A4_DIAG_M, 0.0)
        assertEquals(0.210, ScaleCheck.A4_COURT_M, 0.0)
        assertEquals(0.297, ScaleCheck.A4_LONG_M, 0.0)
        assertEquals(0.3637430411705494, ScaleCheck.A4_DIAG_M, 1e-12)
    }

    @Test
    fun statuts_aux_seuils() {
        assertEquals("correct", ScaleCheck.statut(0.0))
        assertEquals("correct", ScaleCheck.statut(1.0))
        assertEquals("approximatif", ScaleCheck.statut(1.0001))
        assertEquals("approximatif", ScaleCheck.statut(3.0))
        assertEquals("mauvais", ScaleCheck.statut(3.0001))
        assertEquals("mauvais", ScaleCheck.statut(12.0))
        // Écart négatif traité en valeur absolue.
        assertEquals("correct", ScaleCheck.statut(-0.5))
        assertEquals("mauvais", ScaleCheck.statut(Double.NaN))
    }

    private fun feuilleA4(echelle: Double = 1.0): List<V3> = listOf(
        V3(0.0, 0.0, 0.0),
        V3(ScaleCheck.A4_COURT_M * echelle, 0.0, 0.0),
        V3(ScaleCheck.A4_COURT_M * echelle, 0.0, ScaleCheck.A4_LONG_M * echelle),
        V3(0.0, 0.0, ScaleCheck.A4_LONG_M * echelle)
    )

    @Test
    fun quad_a4_exact_est_correct() {
        val r = ScaleCheck.depuisQuad(feuilleA4())
        assertEquals(0.0, r.ecartPct, 1e-9)
        assertEquals("correct", r.statut)
        assertEquals("Échelle correcte", r.message)
        assertEquals(6, r.cotesM.size)
        assertEquals(6, r.theoriqueM.size)
        assertEquals(ScaleCheck.A4_COURT_M, r.cotesM[0], 1e-12)
        assertEquals(ScaleCheck.A4_LONG_M, r.cotesM[1], 1e-12)
        assertEquals(ScaleCheck.A4_COURT_M, r.cotesM[2], 1e-12)
        assertEquals(ScaleCheck.A4_LONG_M, r.cotesM[3], 1e-12)
        assertEquals(ScaleCheck.A4_DIAG_M, r.cotesM[4], 1e-12)
        assertEquals(ScaleCheck.A4_DIAG_M, r.cotesM[5], 1e-12)
        assertEquals(listOf(0.210, 0.297, 0.210, 0.297, ScaleCheck.A4_DIAG_M, ScaleCheck.A4_DIAG_M), r.theoriqueM)
    }

    @Test
    fun quad_a4_agrandi_de_2_pourcent_est_approximatif() {
        val r = ScaleCheck.depuisQuad(feuilleA4(1.02))
        assertEquals(2.0, r.ecartPct, 1e-6)
        assertEquals("approximatif", r.statut)
        assertEquals("Échelle approximative", r.message)
    }

    @Test
    fun quad_a4_agrandi_de_10_pourcent_est_mauvais() {
        val r = ScaleCheck.depuisQuad(feuilleA4(1.10))
        assertEquals(10.0, r.ecartPct, 1e-6)
        assertEquals("mauvais", r.statut)
        assertEquals("Le téléphone mesure mal ici", r.message)
    }

    @Test
    fun quad_avec_un_seul_cote_faux_retient_l_ecart_maximal() {
        // Seul le côté 0-1 est 5 % trop court ; écart maximal attendu = 5 %.
        val coins = listOf(
            V3(0.0, 0.0, 0.0),
            V3(ScaleCheck.A4_COURT_M * 0.95, 0.0, 0.0),
            V3(ScaleCheck.A4_COURT_M, 0.0, ScaleCheck.A4_LONG_M),
            V3(0.0, 0.0, ScaleCheck.A4_LONG_M)
        )
        val r = ScaleCheck.depuisQuad(coins)
        assertEquals(5.0, r.ecartPct, 1e-6)
        assertTrue(r.ecartPct > 3.0)
        assertEquals("mauvais", r.statut)
    }

    @Test
    fun quad_nombre_de_coins_invalide_sans_exception() {
        val r = ScaleCheck.depuisQuad(listOf(V3(0.0, 0.0, 0.0), V3(1.0, 0.0, 0.0)))
        assertEquals("mauvais", r.statut)
        assertTrue(r.cotesM.isEmpty())
        assertEquals(100.0, r.ecartPct, 0.0)
        assertNotNull(r.message)
        // Liste vide acceptée aussi.
        assertEquals("mauvais", ScaleCheck.depuisQuad(emptyList()).statut)
    }

    @Test
    fun cote_mesuree_ecart_relatif() {
        // 0,216 pour 0,210 : écart de 2,857143 %.
        val r = ScaleCheck.depuisCoteMesuree(0.216, 0.210)
        assertEquals(2.857142857142857, r.ecartPct, 1e-9)
        assertEquals("approximatif", r.statut)
        assertEquals(listOf(0.216), r.cotesM)
        assertEquals(listOf(0.210), r.theoriqueM)

        // 0,88 m pour une porte de 0,83 m : 6,024096 %.
        val porte = ScaleCheck.depuisCoteMesuree(0.88, 0.83)
        assertEquals(6.024096385542169, porte.ecartPct, 1e-9)
        assertEquals("mauvais", porte.statut)

        // Cote exacte.
        val exact = ScaleCheck.depuisCoteMesuree(2.50, 2.50)
        assertEquals(0.0, exact.ecartPct, 0.0)
        assertEquals("correct", exact.statut)
    }

    @Test
    fun cote_mesuree_reference_invalide() {
        val r = ScaleCheck.depuisCoteMesuree(1.0, 0.0)
        assertEquals("mauvais", r.statut)
        assertTrue(r.message.isNotEmpty())
        assertEquals("mauvais", ScaleCheck.depuisCoteMesuree(1.0, -2.0).statut)
    }
}
