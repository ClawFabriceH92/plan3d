package fr.fh.plan3d.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceTest {

    // ------------------------------------------------------------------
    // Catalogue
    // ------------------------------------------------------------------

    @Test
    fun catalogue_contient_les_23_codes() {
        val codes = GuidanceCatalogue.tous.map { it.code }
        assertEquals(23, GuidanceCatalogue.tous.size)
        val attendus = (1..23).map { "G-" + it.toString().padStart(2, '0') }
        assertEquals(attendus, codes)
        for (c in attendus) assertNotNull(GuidanceCatalogue.parCode(c))
        assertNull(GuidanceCatalogue.parCode("G-99"))
    }

    @Test
    fun catalogue_textes_du_tableau_9() {
        assertEquals("Plus lentement", GuidanceCatalogue.parCode("G-01")!!.texte)
        assertEquals("Plus lentement, revenez doucement.", GuidanceCatalogue.parCode("G-01")!!.voix)
        assertEquals("Tortue", GuidanceCatalogue.parCode("G-01")!!.icone)
        assertEquals("Son grave", GuidanceCatalogue.parCode("G-01")!!.son)

        assertEquals("Pas assez de lumière", GuidanceCatalogue.parCode("G-02")!!.texte)
        assertEquals("Allumez la lumière.", GuidanceCatalogue.parCode("G-02")!!.voix)

        assertEquals("Visez une zone avec des détails", GuidanceCatalogue.parCode("G-03")!!.texte)
        assertEquals("Visez un angle ou un objet.", GuidanceCatalogue.parCode("G-03")!!.voix)
        assertEquals("Œil barré", GuidanceCatalogue.parCode("G-03")!!.icone)

        assertEquals("Reculez d'un pas", GuidanceCatalogue.parCode("G-08")!!.texte)
        assertEquals("Reculez.", GuidanceCatalogue.parCode("G-08")!!.voix)
        assertEquals("Flèche bas", GuidanceCatalogue.parCode("G-08")!!.icone)

        assertEquals("Mur trop uniforme : filmez-le en biais avec l'angle", GuidanceCatalogue.parCode("G-09")!!.texte)
        assertEquals("Filmez ce mur en biais.", GuidanceCatalogue.parCode("G-09")!!.voix)

        assertEquals("Scan complet !", GuidanceCatalogue.parCode("G-21")!!.texte)
        assertEquals("C'est terminé.", GuidanceCatalogue.parCode("G-21")!!.voix)
        assertEquals("Son aigu double", GuidanceCatalogue.parCode("G-21")!!.son)

        assertEquals("Revenez au point de départ", GuidanceCatalogue.parCode("G-19")!!.texte)
        assertEquals("Visez le plafond en faisant le tour", GuidanceCatalogue.parCode("G-20")!!.texte)
        assertEquals("Relevez le téléphone vers les murs", GuidanceCatalogue.parCode("G-23")!!.texte)
        assertEquals("Filmez la partie à gauche / à droite", GuidanceCatalogue.parCode("G-13")!!.texte)
        assertEquals("À gauche / À droite", GuidanceCatalogue.parCode("G-13")!!.voix)
    }

    @Test
    fun catalogue_textes_du_5_3_pour_G04_G05_G07() {
        assertEquals(
            "La caméra est utilisée par une autre application.",
            GuidanceCatalogue.parCode("G-04")!!.texte
        )
        assertEquals(
            "Problème technique. Le scan va redémarrer depuis la dernière étape sauvegardée.",
            GuidanceCatalogue.parCode("G-05")!!.texte
        )
        assertEquals(
            "Le téléphone chauffe : pause de 30 secondes recommandée.",
            GuidanceCatalogue.parCode("G-07")!!.texte
        )
        assertEquals(2, GuidanceCatalogue.parCode("G-07")!!.priorite)
    }

    @Test
    fun catalogue_G22_est_muet_et_prioritaire_5() {
        val g22 = GuidanceCatalogue.parCode("G-22")!!
        assertTrue(g22.voix.isEmpty())
        assertNull(g22.son)
        assertEquals(5, g22.priorite)
        assertEquals("Boussole barrée", g22.icone)
    }

    @Test
    fun catalogue_priorites_et_sons() {
        val p = { c: String -> GuidanceCatalogue.parCode(c)!!.priorite }
        assertEquals(1, p("G-01"))
        assertEquals(1, p("G-05"))
        assertEquals(2, p("G-06"))
        assertEquals(3, p("G-08"))
        assertEquals(3, p("G-12"))
        assertEquals(4, p("G-13"))
        assertEquals(4, p("G-23"))
        assertEquals(5, p("G-22"))
        assertEquals(5, p("G-19"))
        assertEquals(5, p("G-20"))
        assertEquals(6, p("G-21"))
        assertEquals("Son grave", GuidanceCatalogue.parCode("G-06")!!.son)
        assertNull(GuidanceCatalogue.parCode("G-14")!!.son)
        assertTrue(GuidanceCatalogue.tous.none { it.texte.contains("—") || it.voix.contains("—") })
    }

    // ------------------------------------------------------------------
    // Déclenchement de chaque règle
    // ------------------------------------------------------------------

    private fun signauxPour(code: String): GuidanceSignals = when (code) {
        "G-01" -> GuidanceSignals(suiviOk = false, raisonEchec = "EXCESSIVE_MOTION")
        "G-02" -> GuidanceSignals(suiviOk = false, raisonEchec = "INSUFFICIENT_LIGHT")
        "G-03" -> GuidanceSignals(suiviOk = false, raisonEchec = "INSUFFICIENT_FEATURES")
        "G-04" -> GuidanceSignals(suiviOk = false, raisonEchec = "CAMERA_UNAVAILABLE")
        "G-05" -> GuidanceSignals(suiviOk = false, raisonEchec = "BAD_STATE")
        "G-06" -> GuidanceSignals(vitesseAngulaireDegS = 50.0, dureeVitesseS = 0.5)
        "G-07" -> GuidanceSignals(thermique = 3)
        "G-08" -> GuidanceSignals(distanceMedianeM = 0.4)
        "G-09" -> GuidanceSignals(tauxFiablesPct = 20.0, cibleDistanteM = 4.0)
        "G-10" -> GuidanceSignals(distanceMedianeM = 6.0)
        "G-11" -> GuidanceSignals(incidenceDeg = 65.0)
        "G-12" -> GuidanceSignals(deplacement3S = 0.05, profondeurFiable = false)
        "G-13" -> GuidanceSignals(tronconsCiblesNonVus = 1)
        "G-14" -> GuidanceSignals(jonctionSolNonValidee = true)
        "G-15" -> GuidanceSignals(jonctionPlafondNonValidee = true)
        "G-16" -> GuidanceSignals(angleNonValide = true)
        "G-17" -> GuidanceSignals(zoneMasquee = true)
        "G-18" -> GuidanceSignals(ouvertureNonMesuree = true)
        "G-19" -> GuidanceSignals(tousMursValides = true, bouclageFait = false)
        "G-20" -> GuidanceSignals(tousMursValides = true, bouclageFait = true, plafondCouvert = false)
        "G-21" -> GuidanceSignals(toutValide = true)
        "G-22" -> GuidanceSignals(nordImpossible = true)
        "G-23" -> GuidanceSignals(inclinaisonSousHorizonDeg = -70.0, dureeInclinaisonS = 3.5)
        else -> GuidanceSignals()
    }

    @Test
    fun chaque_regle_G01_a_G12_se_declenche_dans_sa_situation() {
        for (code in listOf("G-01", "G-02", "G-03", "G-04", "G-05", "G-06", "G-07", "G-08", "G-09", "G-10", "G-11", "G-12")) {
            val eng = GuidanceEngine()
            val m = eng.evaluer(signauxPour(code), 0L)
            assertNotNull("règle $code", m)
            assertEquals("règle $code", code, m!!.code)
        }
    }

    @Test
    fun chaque_regle_G13_a_G23_se_declenche_dans_sa_situation() {
        for (code in listOf("G-13", "G-14", "G-15", "G-16", "G-17", "G-18", "G-19", "G-20", "G-21", "G-22", "G-23")) {
            val eng = GuidanceEngine()
            val m = eng.evaluer(signauxPour(code), 0L)
            assertNotNull("règle $code", m)
            assertEquals("règle $code", code, m!!.code)
        }
    }

    @Test
    fun signaux_neutres_ne_declenchent_rien() {
        val eng = GuidanceEngine()
        assertNull(eng.evaluer(GuidanceSignals(), 0L))
    }

    @Test
    fun ordre_de_priorite_suivi_avant_tout() {
        val eng = GuidanceEngine()
        val s = GuidanceSignals(
            suiviOk = false,
            raisonEchec = "EXCESSIVE_MOTION",
            distanceMedianeM = 0.2,
            tronconsCiblesNonVus = 3,
            nordImpossible = true
        )
        assertEquals("G-01", eng.evaluer(s, 0L)!!.code)
    }

    @Test
    fun ordre_de_priorite_qualite_avant_couverture() {
        val eng = GuidanceEngine()
        val s = GuidanceSignals(distanceMedianeM = 0.4, tronconsCiblesNonVus = 2)
        assertEquals("G-08", eng.evaluer(s, 0L)!!.code)
    }

    @Test
    fun G06_seuil_de_duree_strict() {
        val eng = GuidanceEngine()
        // 50 °/s pendant exactement 0,3 s : pas encore de message.
        assertNull(eng.evaluer(GuidanceSignals(vitesseAngulaireDegS = 50.0, dureeVitesseS = 0.3), 0L))
        // 0,31 s : déclenchement.
        val m = eng.evaluer(GuidanceSignals(vitesseAngulaireDegS = 50.0, dureeVitesseS = 0.31), 100L)
        assertEquals("G-06", m!!.code)
    }

    @Test
    fun G06_par_choc_et_par_vitesse_lineaire() {
        val eng = GuidanceEngine()
        assertEquals("G-06", eng.evaluer(GuidanceSignals(choc = true), 0L)!!.code)
        val eng2 = GuidanceEngine()
        assertEquals(
            "G-06",
            eng2.evaluer(GuidanceSignals(vitesseLineaireMS = 0.7, dureeVitesseS = 0.4), 0L)!!.code
        )
        // Sous les seuils : rien.
        val eng3 = GuidanceEngine()
        assertNull(eng3.evaluer(GuidanceSignals(vitesseLineaireMS = 0.6, dureeVitesseS = 0.4), 0L))
    }

    @Test
    fun G09_ne_declenche_que_si_cible_a_moins_de_5_m() {
        val eng = GuidanceEngine()
        assertNull(eng.evaluer(GuidanceSignals(tauxFiablesPct = 20.0, cibleDistanteM = 5.0), 0L))
        val eng2 = GuidanceEngine()
        assertEquals(
            "G-09",
            eng2.evaluer(GuidanceSignals(tauxFiablesPct = 20.0, cibleDistanteM = 4.99), 0L)!!.code
        )
    }

    @Test
    fun G23_ne_declenche_que_si_murs_restent_a_filmer() {
        val eng = GuidanceEngine()
        // Tous les murs validés et bouclage fait : G-23 ne doit pas se déclencher.
        val s = GuidanceSignals(
            inclinaisonSousHorizonDeg = -65.0,
            dureeInclinaisonS = 3.2,
            tousMursValides = true,
            bouclageFait = true
        )
        assertNull(eng.evaluer(s, 0L))
        val eng2 = GuidanceEngine()
        assertNotNull(
            eng2.evaluer(
                GuidanceSignals(inclinaisonSousHorizonDeg = -65.0, dureeInclinaisonS = 3.2, tousMursValides = false),
                0L
            )
        )
    }

    // ------------------------------------------------------------------
    // Anti-bavardage
    // ------------------------------------------------------------------

    @Test
    fun tenue_minimale_de_2s_avant_effacement() {
        val eng = GuidanceEngine()
        val affiche = eng.evaluer(signauxPour("G-14"), 0L)
        assertEquals("G-14", affiche!!.code)
        // Condition fausse dès 100 ms, mais le message reste affiché.
        assertEquals("G-14", eng.evaluer(GuidanceSignals(), 100L)!!.code)
        assertEquals("G-14", eng.evaluer(GuidanceSignals(), 1500L)!!.code)
        assertEquals("G-14", eng.evaluer(GuidanceSignals(), 1999L)!!.code)
        // À 2000 ms : tenue écoulée et condition fausse depuis 1900 ms > 1000 ms.
        assertNull(eng.evaluer(GuidanceSignals(), 2000L))
    }

    @Test
    fun hysteresis_de_1s_meme_apres_la_tenue() {
        val eng = GuidanceEngine()
        assertEquals("G-14", eng.evaluer(signauxPour("G-14"), 0L)!!.code)
        // Condition encore vraie jusqu'à 1500 ms, puis fausse à partir de 1500 ms.
        assertEquals("G-14", eng.evaluer(signauxPour("G-14"), 1400L)!!.code)
        assertEquals("G-14", eng.evaluer(GuidanceSignals(), 1500L)!!.code)
        // À 2000 ms : tenue écoulée mais hystérésis de 500 ms seulement.
        assertEquals("G-14", eng.evaluer(GuidanceSignals(), 2000L)!!.code)
        // À 2499 ms : hystérésis de 999 ms, toujours pas.
        assertEquals("G-14", eng.evaluer(GuidanceSignals(), 2499L)!!.code)
        // À 2500 ms : 1000 ms de condition fausse, le message disparaît.
        assertNull(eng.evaluer(GuidanceSignals(), 2500L))
    }

    @Test
    fun remplacement_immediat_par_priorite_superieure() {
        val eng = GuidanceEngine()
        assertEquals("G-14", eng.evaluer(signauxPour("G-14"), 0L)!!.code)
        // G-08 (priorité 3) arrive à 500 ms : remplacement immédiat malgré la tenue de 2 s.
        val s = GuidanceSignals(distanceMedianeM = 0.4)
        assertEquals("G-08", eng.evaluer(s, 500L)!!.code)
    }

    @Test
    fun priorite_inferieure_ne_remplace_qu_apres_tenue_et_hysteresis() {
        val eng = GuidanceEngine()
        assertEquals("G-08", eng.evaluer(signauxPour("G-08"), 0L)!!.code)
        // G-14 (priorité 4) apparaît à 500 ms alors que G-08 n'est plus déclenché.
        val g14 = GuidanceSignals(jonctionSolNonValidee = true)
        assertEquals("G-08", eng.evaluer(g14, 500L)!!.code)
        assertEquals("G-08", eng.evaluer(g14, 1500L)!!.code)
        // À 2000 ms : tenue 2 s et condition fausse depuis 1500 ms => passage à G-14.
        assertEquals("G-14", eng.evaluer(g14, 2000L)!!.code)
    }

    @Test
    fun meme_code_redeclenche_ne_change_pas_le_message() {
        val eng = GuidanceEngine()
        val a = eng.evaluer(signauxPour("G-14"), 0L)
        val b = eng.evaluer(signauxPour("G-14"), 5000L)
        assertEquals(a, b)
    }

    @Test
    fun reinitialiser_efface_message_et_voix() {
        val eng = GuidanceEngine()
        val m = eng.evaluer(signauxPour("G-14"), 0L)!!
        assertTrue(eng.doitParler(m, 0L))
        assertFalse(eng.doitParler(m, 4000L))
        eng.reinitialiser()
        assertNull(eng.evaluer(GuidanceSignals(), 500L))
        assertTrue(eng.doitParler(m, 1000L))
        // Le message peut être réaffiché immédiatement après réinitialisation.
        assertEquals("G-14", eng.evaluer(signauxPour("G-14"), 2000L)!!.code)
    }

    @Test
    fun voix_repetee_au_maximum_toutes_les_8s() {
        val g08 = GuidanceCatalogue.parCode("G-08")!!
        val eng = GuidanceEngine()
        assertTrue(eng.doitParler(g08, 10_000L))
        assertFalse(eng.doitParler(g08, 10_001L))
        assertFalse(eng.doitParler(g08, 17_999L))
        assertTrue(eng.doitParler(g08, 18_000L))
        // Un autre code n'est pas bloqué par G-08.
        assertTrue(eng.doitParler(GuidanceCatalogue.parCode("G-10")!!, 10_005L))
    }

    @Test
    fun G22_ne_parle_jamais() {
        val g22 = GuidanceCatalogue.parCode("G-22")!!
        val eng = GuidanceEngine()
        assertFalse(eng.doitParler(g22, 0L))
        assertFalse(eng.doitParler(g22, 100_000L))
    }

    @Test
    fun reinitialiser_remet_les_compteurs_de_voix() {
        val g08 = GuidanceCatalogue.parCode("G-08")!!
        val eng = GuidanceEngine()
        assertTrue(eng.doitParler(g08, 0L))
        assertFalse(eng.doitParler(g08, 2000L))
        eng.reinitialiser()
        assertTrue(eng.doitParler(g08, 3000L))
    }

    @Test
    fun moteur_deterministe_meme_sequence() {
        val engA = GuidanceEngine()
        val engB = GuidanceEngine()
        val signaux = listOf(
            signauxPour("G-14"), GuidanceSignals(), signauxPour("G-08"), GuidanceSignals(),
            signauxPour("G-21"), GuidanceSignals()
        )
        val temps = listOf(0L, 500L, 1200L, 2500L, 4000L, 7000L)
        for (i in signaux.indices) {
            assertEquals(engA.evaluer(signaux[i], temps[i])?.code, engB.evaluer(signaux[i], temps[i])?.code)
        }
    }
}
