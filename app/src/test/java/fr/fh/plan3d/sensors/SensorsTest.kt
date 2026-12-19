package fr.fh.plan3d.sensors

import fr.fh.plan3d.model.V3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorsTest {

    // ------------------------------------------------------------------
    // Nord
    // ------------------------------------------------------------------

    @Test
    fun mediane_cas_impair_pair_et_vide() {
        assertEquals(2.0, NordCalculator.mediane(listOf(3.0, 1.0, 2.0)), 0.0)
        assertEquals(2.5, NordCalculator.mediane(listOf(4.0, 1.0, 3.0, 2.0)), 0.0)
        assertEquals(0.0, NordCalculator.mediane(emptyList()), 0.0)
    }

    @Test
    fun moyenne_circulaire_cas_limites() {
        assertEquals(45.0, NordCalculator.moyenneCirculaire(listOf(0.0, 90.0)), 1e-9)
        assertEquals(90.0, NordCalculator.moyenneCirculaire(listOf(90.0)), 1e-9)
        // 350° et 10° encadrent 0° : moyenne 0°, pas 180°.
        assertEquals(0.0, NordCalculator.moyenneCirculaire(listOf(350.0, 10.0)), 1e-9)
        assertEquals(0.0, NordCalculator.moyenneCirculaire(listOf(350.0, 0.0, 10.0)), 1e-9)
        // Valeurs négatives ramenées dans [0, 360).
        assertEquals(270.0, NordCalculator.moyenneCirculaire(listOf(-90.0)), 1e-9)
        assertEquals(0.0, NordCalculator.moyenneCirculaire(emptyList()), 0.0)
    }

    @Test
    fun ecart_type_circulaire_valeurs_calculees() {
        // sqrt(-2 ln R) : [0, 10] => 5,00318°.
        assertEquals(5.0031785466, NordCalculator.ecartTypeCirculaire(listOf(0.0, 10.0)), 1e-6)
        // [350, 10] : dispersion autour de 0 => 10,02556°.
        assertEquals(10.0255602485, NordCalculator.ecartTypeCirculaire(listOf(350.0, 10.0)), 1e-6)
        // [0, 90] => 47,70187°.
        assertEquals(47.7018654335, NordCalculator.ecartTypeCirculaire(listOf(0.0, 90.0)), 1e-6)
        // Angles uniformément répartis : R = 0 => borne 180°.
        assertEquals(180.0, NordCalculator.ecartTypeCirculaire(listOf(0.0, 90.0, 180.0, 270.0)), 1e-6)
        assertEquals(0.0, NordCalculator.ecartTypeCirculaire(emptyList()), 0.0)
        assertEquals(0.0, NordCalculator.ecartTypeCirculaire(listOf(42.0, 42.0)), 1e-9)
    }

    @Test
    fun nord_calculer_5_mesures_coherentes_est_fiable() {
        val mesures = listOf(10.0, 12.0, 8.0, 11.0, 9.0).map {
            NordCalculator.Mesure(capMagnDeg = it, normeChampUt = 48.0)
        }
        val info = NordCalculator.calculer(mesures)
        assertEquals("fiable", info.statut)
        assertEquals(5, info.mesuresValides)
        assertEquals(10.0, info.angleAxeXDeg, 1e-9)
        // Dispersion attendue de [8,9,10,11,12] : calculée par la formule circulaire.
        val attendu = NordCalculator.ecartTypeCirculaire(listOf(10.0, 12.0, 8.0, 11.0, 9.0))
        assertEquals(attendu, info.dispersionDeg, 1e-9)
        assertEquals("magnetique", info.reference)
        assertNull(info.declinaisonDeg)
    }

    @Test
    fun nord_rejette_les_normes_a_plus_de_15_pourcent_de_la_mediane() {
        // Médiane des normes = 48 uT, tolérance 7,2 uT : 70 est rejeté.
        val mesures = listOf(
            NordCalculator.Mesure(10.0, 48.0),
            NordCalculator.Mesure(11.0, 49.0),
            NordCalculator.Mesure(9.0, 47.0),
            NordCalculator.Mesure(10.5, 48.0),
            NordCalculator.Mesure(200.0, 70.0)
        )
        val info = NordCalculator.calculer(mesures)
        assertEquals(4, info.mesuresValides)
        assertEquals("fiable", info.statut)
        assertEquals(10.125, info.angleAxeXDeg, 1e-3)
        assertEquals(
            NordCalculator.moyenneCirculaire(listOf(10.0, 11.0, 9.0, 10.5)),
            info.angleAxeXDeg,
            1e-9
        )
        assertTrue(info.dispersionDeg < 1.0)
    }

    @Test
    fun nord_borne_exactement_15_pourcent_acceptee_au_dela_rejetee() {
        // Médiane 48, tolérance 7,2 : 55,2 accepté, 55,3 rejeté.
        val accepte = listOf(
            NordCalculator.Mesure(0.0, 48.0),
            NordCalculator.Mesure(2.0, 48.0),
            NordCalculator.Mesure(4.0, 48.0),
            NordCalculator.Mesure(1.0, 55.2)
        )
        assertEquals(4, NordCalculator.calculer(accepte).mesuresValides)

        val rejete = listOf(
            NordCalculator.Mesure(0.0, 48.0),
            NordCalculator.Mesure(2.0, 48.0),
            NordCalculator.Mesure(4.0, 48.0),
            NordCalculator.Mesure(1.0, 55.3)
        )
        assertEquals(3, NordCalculator.calculer(rejete).mesuresValides)
    }

    @Test
    fun nord_rejette_precision_faible_et_moins_de_3_mesures_indisponible() {
        val mesures = listOf(
            NordCalculator.Mesure(10.0, 48.0, precisionFaible = true),
            NordCalculator.Mesure(11.0, 48.0, precisionFaible = true),
            NordCalculator.Mesure(12.0, 48.0, precisionFaible = true),
            NordCalculator.Mesure(13.0, 48.0),
            NordCalculator.Mesure(14.0, 48.0)
        )
        val info = NordCalculator.calculer(mesures)
        assertEquals(2, info.mesuresValides)
        assertEquals("indisponible", info.statut)
        // Seules les deux mesures non marquées comptent (caps 13 et 14).
        assertEquals(13.5, info.angleAxeXDeg, 1e-9)
        assertEquals(
            NordCalculator.ecartTypeCirculaire(listOf(13.0, 14.0)),
            info.dispersionDeg,
            1e-9
        )
    }

    @Test
    fun nord_dispersion_superieure_au_maximum_est_approximatif() {
        val mesures = listOf(0.0, 30.0, 60.0).map { NordCalculator.Mesure(it, 48.0) }
        val info = NordCalculator.calculer(mesures)
        assertEquals(3, info.mesuresValides)
        assertEquals("approximatif", info.statut)
        assertEquals(30.0, info.angleAxeXDeg, 1e-9)
        val dispersionAttendue = NordCalculator.ecartTypeCirculaire(listOf(0.0, 30.0, 60.0))
        assertEquals(dispersionAttendue, info.dispersionDeg, 1e-9)
        assertTrue(dispersionAttendue > 10.0)
    }

    @Test
    fun nord_calculer_liste_vide_ou_trop_courte() {
        val vide = NordCalculator.calculer(emptyList())
        assertEquals("indisponible", vide.statut)
        assertEquals(0, vide.mesuresValides)
        assertEquals(0.0, vide.angleAxeXDeg, 0.0)
        assertEquals(0.0, vide.dispersionDeg, 0.0)

        val deux = NordCalculator.calculer(
            listOf(NordCalculator.Mesure(10.0, 48.0), NordCalculator.Mesure(10.0, 48.0))
        )
        assertEquals("indisponible", deux.statut)
        assertEquals(2, deux.mesuresValides)
    }

    // ------------------------------------------------------------------
    // Inclinaison
    // ------------------------------------------------------------------

    @Test
    fun inclinaison_convention_vertical_sol_plafond() {
        assertEquals(0.0, Inclinaison.angleSousHorizonDeg(0.0, 9.81, 0.0), 1e-9)
        assertEquals(-90.0, Inclinaison.angleSousHorizonDeg(0.0, 0.0, 9.81), 1e-9)
        assertEquals(90.0, Inclinaison.angleSousHorizonDeg(0.0, 0.0, -9.81), 1e-9)
        // 45° vers le sol : gy = g cos45, gz = g sin45.
        val g45 = 9.81 / kotlin.math.sqrt(2.0)
        assertEquals(-45.0, Inclinaison.angleSousHorizonDeg(0.0, g45, g45), 1e-9)
        assertEquals(45.0, Inclinaison.angleSousHorizonDeg(0.0, g45, -g45), 1e-9)
    }

    @Test
    fun inclinaison_roulis_et_cas_nuls() {
        assertEquals(0.0, Inclinaison.angleSousHorizonDeg(5.0, 9.81, 0.0), 1e-9)
        assertEquals(0.0, Inclinaison.angleSousHorizonDeg(0.0, 0.0, 0.0), 0.0)
        assertEquals(0.0, Inclinaison.angleSousHorizonDeg(Double.NaN, 1.0, 1.0), 0.0)
    }

    // ------------------------------------------------------------------
    // Choc
    // ------------------------------------------------------------------

    @Test
    fun choc_seuil_strict_de_4m_s2() {
        assertFalse(ChocDetector.estChoc(V3(3.0, 0.0, 0.0)))
        assertFalse(ChocDetector.estChoc(V3(4.0, 0.0, 0.0)))
        assertTrue(ChocDetector.estChoc(V3(4.1, 0.0, 0.0)))
        // Norme de (3,3,3) = 5,196 m/s² > 4.
        assertTrue(ChocDetector.estChoc(V3(3.0, 3.0, 3.0)))
        assertFalse(ChocDetector.estChoc(V3(0.0, 0.0, 0.0)))
    }

    @Test
    fun choc_seuil_personnalise_et_valeurs_invalides() {
        assertTrue(ChocDetector.estChoc(V3(2.0, 0.0, 0.0), seuilMS2 = 1.5))
        assertFalse(ChocDetector.estChoc(V3(2.0, 0.0, 0.0), seuilMS2 = 2.0))
        assertFalse(ChocDetector.estChoc(V3(Double.NaN, 0.0, 0.0)))
    }

    // ------------------------------------------------------------------
    // Baromètre
    // ------------------------------------------------------------------

    @Test
    fun hauteur_relative_formule_barometrique_verifiee() {
        // À 1013,25 hPa, une baisse de 1 hPa correspond à +8,3288 m.
        val dh = BarometreNiveaux.hauteurRelativeM(1013.25, 1012.25)
        assertEquals(8.3287915566, dh, 1e-6)
        assertEquals(-8.3287915566, BarometreNiveaux.hauteurRelativeM(1012.25, 1013.25), 1e-6)
        // Environ 8,3 m par hPa au voisinage de 1013 hPa.
        assertEquals(8.3, dh, 0.05)
        // Pression identique : différence nulle.
        assertEquals(0.0, BarometreNiveaux.hauteurRelativeM(1010.0, 1010.0), 1e-9)
        // Pressions invalides : 0 sans exception.
        assertEquals(0.0, BarometreNiveaux.hauteurRelativeM(0.0, 1010.0), 0.0)
        assertEquals(0.0, BarometreNiveaux.hauteurRelativeM(1010.0, -5.0), 0.0)
    }

    @Test
    fun barometre_proposer_meme_niveau_au_dessus_en_dessous() {
        val t0 = 1_000_000L
        val p0 = BarometreNiveaux.Mesure(1013.0, t0)
        // +5 hPa environ => -0,416 m : même niveau (|dh| < 1 m).
        val p5 = BarometreNiveaux.Mesure(1013.05, t0 + 60_000L)
        assertEquals("meme_niveau", BarometreNiveaux.proposer(p0, p5))
        // -1 hPa => +8,33 m : au-dessus.
        val moins1 = BarometreNiveaux.Mesure(1012.0, t0 + 60_000L)
        assertEquals("au_dessus", BarometreNiveaux.proposer(p0, moins1))
        // +1 hPa => -8,33 m : en dessous.
        val plus1 = BarometreNiveaux.Mesure(1014.0, t0 + 60_000L)
        assertEquals("en_dessous", BarometreNiveaux.proposer(p0, plus1))
    }

    @Test
    fun barometre_delai_maximum_10_minutes() {
        val p0 = BarometreNiveaux.Mesure(1013.0, 0L)
        val dansLesTemps = BarometreNiveaux.Mesure(1012.0, BarometreNiveaux.DELAI_MAX_MS)
        assertEquals("au_dessus", BarometreNiveaux.proposer(p0, dansLesTemps))
        val tropTard = BarometreNiveaux.Mesure(1012.0, BarometreNiveaux.DELAI_MAX_MS + 1)
        assertNull(BarometreNiveaux.proposer(p0, tropTard))
        assertEquals(600_000L, BarometreNiveaux.DELAI_MAX_MS)
        // Mesure courante antérieure à la précédente : écart absolu géré.
        val anterieure = BarometreNiveaux.Mesure(1012.0, -1000L)
        assertNotNull(BarometreNiveaux.proposer(p0, anterieure))
        val tropLoinAvant = BarometreNiveaux.Mesure(1012.0, -700_000L)
        assertNull(BarometreNiveaux.proposer(p0, tropLoinAvant))
    }

    @Test
    fun barometre_seuil_de_1m_exact() {
        // DH = 1,0 m correspond à une baisse de pression de 1,0 / 8.33 ~ 0,12 hPa.
        val p0 = BarometreNiveaux.Mesure(1013.0, 0L)
        // 0,10 hPa plus bas => +0,833 m < 1 m : même niveau.
        val proche = BarometreNiveaux.Mesure(1012.90, 10_000L)
        assertEquals("meme_niveau", BarometreNiveaux.proposer(p0, proche))
        // 0,15 hPa plus bas => +1,25 m >= 1 m : au-dessus.
        val loin = BarometreNiveaux.Mesure(1012.85, 10_000L)
        assertEquals("au_dessus", BarometreNiveaux.proposer(p0, loin))
        // 0,15 hPa plus haut => -1,25 m : en dessous.
        val bas = BarometreNiveaux.Mesure(1013.15, 10_000L)
        assertEquals("en_dessous", BarometreNiveaux.proposer(p0, bas))
    }
}
