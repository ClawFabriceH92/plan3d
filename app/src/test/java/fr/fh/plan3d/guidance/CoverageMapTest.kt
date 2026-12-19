package fr.fh.plan3d.guidance

import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.V3
import fr.fh.plan3d.model.Wall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverageMapTest {

    private fun mur(id: String, x1: Double, y1: Double, x2: Double, y2: Double) =
        Wall(id, Pt(x1, y1), Pt(x2, y2))

    private fun valider(cm: CoverageMap, murId: String, index: Int) {
        // Trois observations fiables depuis deux positions éloignées de 40 cm.
        cm.ajouterObservation(murId, index, V3(0.0, 0.0, 0.0), 10.0, 0.8)
        cm.ajouterObservation(murId, index, V3(0.4, 0.0, 0.0), 10.0, 0.8)
        cm.ajouterObservation(murId, index, V3(0.2, 0.0, 0.0), 10.0, 0.8)
    }

    @Test
    fun decoupage_en_troncons_de_25cm_avec_dernier_plus_court() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0), mur("m2", 0.0, 0.0, 0.0, 1.1)))
        val tr = cm.troncons()
        assertEquals(4 + 5, tr.size)
        val m1 = tr.filter { it.murId == "m1" }
        assertEquals(listOf(0.0, 0.25, 0.5, 0.75), m1.map { it.debutM })
        assertEquals(listOf(0.25, 0.5, 0.75, 1.0), m1.map { it.finM })
        assertEquals(listOf(0, 1, 2, 3), m1.map { it.index })
        val m2 = tr.filter { it.murId == "m2" }
        assertEquals(5, m2.size)
        assertEquals(1.0, m2.last().debutM, 1e-9)
        assertEquals(1.1, m2.last().finM, 1e-9)
        assertEquals(0.1, m2.last().finM - m2.last().debutM, 1e-9)
        assertTrue(tr.all { it.etat == EtatTroncon.NON_VU })
    }

    @Test
    fun plan_vide_sans_exception() {
        val cm = CoverageMap(emptyList())
        assertTrue(cm.troncons().isEmpty())
        assertEquals(0.0, cm.progression(), 0.0)
        assertEquals(0, cm.tronconsNonVus())
        assertEquals(0, cm.tronconsPartiels())
        assertEquals(EtatTroncon.NON_VU, cm.etat("inconnu", 0))
        assertNull(cm.prochainTroncon(V3(0.0, 0.0, 0.0)))
        assertEquals(0.0, cm.anglesValidesPct(), 0.0)
        assertFalse(cm.angleValide(0))
    }

    @Test
    fun troncon_valide_avec_3_observations_et_2_positions_distantes() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        val etat = valider(cm, "m1", 0).let { cm.etat("m1", 0) }
        assertEquals(EtatTroncon.VALIDE, etat)
        val t = cm.troncons()[0]
        assertEquals(3, t.observations)
        assertEquals(0.8, t.confianceMoyenne, 1e-9)
        assertTrue(t.jonctionBas)
        assertTrue(t.jonctionHaut)
    }

    @Test
    fun deux_observations_seulement_donnent_partiel() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        cm.ajouterObservation("m1", 0, V3(0.0, 0.0, 0.0), 10.0, 0.8)
        assertEquals(EtatTroncon.PARTIEL, cm.etat("m1", 0))
        cm.ajouterObservation("m1", 0, V3(0.4, 0.0, 0.0), 10.0, 0.8)
        assertEquals(EtatTroncon.PARTIEL, cm.etat("m1", 0))
        val t = cm.troncons()[0]
        assertEquals(2, t.observations)
    }

    @Test
    fun trois_observations_au_meme_endroit_ne_suffisent_pas() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        repeat(3) {
            cm.ajouterObservation("m1", 0, V3(0.1, 0.0, 0.0), 10.0, 0.9)
        }
        // Écart maximal entre positions = 0 < 30 cm => partiel.
        assertEquals(EtatTroncon.PARTIEL, cm.etat("m1", 0))
    }

    @Test
    fun positions_a_299cm_ne_suffisent_pas_30cm_oui() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        val positions = listOf(0.0, 0.299, 0.15)
        for (x in positions) cm.ajouterObservation("m1", 0, V3(x, 0.0, 0.0), 10.0, 0.8)
        assertEquals(EtatTroncon.PARTIEL, cm.etat("m1", 0))

        val cm2 = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        for (x in listOf(0.0, 0.30, 0.15)) cm2.ajouterObservation("m1", 0, V3(x, 0.0, 0.0), 10.0, 0.8)
        assertEquals(EtatTroncon.VALIDE, cm2.etat("m1", 0))
    }

    @Test
    fun incidence_60_deg_invalide_l_observation() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        repeat(3) { i ->
            cm.ajouterObservation("m1", 0, V3(i * 0.4, 0.0, 0.0), 60.0, 0.9)
        }
        // Confiance moyenne 0,9 mais incidence non strictement inférieure à 60° => partiel.
        assertEquals(EtatTroncon.PARTIEL, cm.etat("m1", 0))
        val cm2 = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        repeat(3) { i ->
            cm2.ajouterObservation("m1", 0, V3(i * 0.4, 0.0, 0.0), 59.9, 0.9)
        }
        assertEquals(EtatTroncon.VALIDE, cm2.etat("m1", 0))
    }

    @Test
    fun confiance_faible_donne_non_vu_si_moyenne_sous_seuil() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        repeat(3) { i ->
            cm.ajouterObservation("m1", 0, V3(i * 0.4, 0.0, 0.0), 10.0, 0.4)
        }
        assertEquals(EtatTroncon.NON_VU, cm.etat("m1", 0))
        // Une observation à 0,7 sans incidence valide : moyenne >= 0,5 => partiel.
        val cm2 = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        cm2.ajouterObservation("m1", 0, V3(0.0, 0.0, 0.0), 70.0, 0.7)
        assertEquals(EtatTroncon.PARTIEL, cm2.etat("m1", 0))
    }

    @Test
    fun jonctions_obligatoires_pour_valider() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        for (x in listOf(0.0, 0.4, 0.2)) {
            cm.ajouterObservation("m1", 0, V3(x, 0.0, 0.0), 10.0, 0.8, jonctionBas = false, jonctionHaut = true)
        }
        assertEquals(EtatTroncon.PARTIEL, cm.etat("m1", 0))
        cm.marquerJonctions("m1", 0, true, true)
        assertEquals(EtatTroncon.VALIDE, cm.etat("m1", 0))
    }

    @Test
    fun comptage_et_progression_coherents() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        assertEquals(4, cm.troncons().size)
        valider(cm, "m1", 0)
        assertEquals(1, cm.troncons().count { it.etat == EtatTroncon.VALIDE })
        assertEquals(3, cm.tronconsNonVus())
        assertEquals(0, cm.tronconsPartiels())
        assertEquals(0.25, cm.progression(), 1e-9)
        cm.ajouterObservation("m1", 1, V3(0.0, 0.0, 0.0), 10.0, 0.8)
        assertEquals(1, cm.tronconsPartiels())
        assertEquals(2, cm.tronconsNonVus())
        val total = cm.troncons().size
        val valides = cm.troncons().count { it.etat == EtatTroncon.VALIDE }
        assertEquals(total, valides + cm.tronconsNonVus() + cm.tronconsPartiels())
        assertEquals(4, cm.surlignes().size)
        assertEquals(EtatTroncon.VALIDE, cm.surlignes()[0])
    }

    @Test
    fun index_ou_mur_inconnu_sans_exception() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        assertEquals(
            EtatTroncon.NON_VU,
            cm.ajouterObservation("m1", 99, V3(0.0, 0.0, 0.0), 10.0, 0.9)
        )
        assertEquals(EtatTroncon.NON_VU, cm.etat("m1", -1))
        cm.marquerJonctions("absent", 0, true, true)
    }

    @Test
    fun angle_valide_si_50cm_de_part_et_d_autre() {
        val cm = CoverageMap(
            listOf(
                mur("m1", 0.0, 0.0, 1.0, 0.0),
                mur("m2", 1.0, 0.0, 1.0, 1.0),
                mur("m3", 1.0, 1.0, 0.0, 1.0),
                mur("m4", 0.0, 1.0, 0.0, 0.0)
            )
        )
        // Angle entre m1 (fin) et m2 (début) : m1 tronçons 2 et 3 + m2 tronçons 0 et 1.
        valider(cm, "m1", 2)
        valider(cm, "m1", 3)
        valider(cm, "m2", 0)
        valider(cm, "m2", 1)
        assertTrue(cm.angleValide(0))
        assertFalse(cm.angleValide(1))
        assertFalse(cm.angleValide(2))
        assertFalse(cm.angleValide(3))
        assertEquals(25.0, cm.anglesValidesPct(), 1e-9)
        // Il ne manque qu'un tronçon de 25 cm côté m2 : angle non validé.
        val cm2 = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0), mur("m2", 1.0, 0.0, 1.0, 1.0)))
        valider(cm2, "m1", 2)
        valider(cm2, "m1", 3)
        valider(cm2, "m2", 0)
        assertFalse(cm2.angleValide(0))
        // Index hors limites.
        val cm3 = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        assertFalse(cm3.angleValide(0))
        assertFalse(cm3.angleValide(-1))
    }

    @Test
    fun prochain_troncon_le_plus_proche_non_valide() {
        val cm = CoverageMap(listOf(mur("m1", 0.0, 0.0, 1.0, 0.0)))
        // Milieux des tronçons : 0,125 / 0,375 / 0,625 / 0,875 (plan x, y -> monde x, z).
        val t = cm.prochainTroncon(V3(0.9, 0.0, 0.05))
        assertNotNull(t)
        assertEquals(3, t!!.index)
        // On valide le tronçon 3 puis le 2 : le prochain doit être le 1.
        valider(cm, "m1", 3)
        valider(cm, "m1", 2)
        val t2 = cm.prochainTroncon(V3(0.9, 0.0, 0.05))
        assertEquals(1, t2!!.index)
        // Tous validés => null.
        valider(cm, "m1", 0)
        valider(cm, "m1", 1)
        assertNull(cm.prochainTroncon(V3(0.0, 0.0, 0.0)))
        assertEquals(1.0, cm.progression(), 1e-9)
        assertEquals(0, cm.tronconsNonVus())
    }

    @Test
    fun parametres_personnalises_longs_et_seuil() {
        val cm = CoverageMap(
            murs = listOf(mur("m1", 0.0, 0.0, 0.50, 0.0)),
            longueurTronconM = 0.10,
            observationsRequises = 2,
            positionsMinDistinctesM = 0.20,
            incidenceMaxDeg = 45.0
        )
        assertEquals(5, cm.troncons().size)
        cm.ajouterObservation("m1", 0, V3(0.0, 0.0, 0.0), 30.0, 0.6)
        cm.ajouterObservation("m1", 0, V3(0.25, 0.0, 0.0), 30.0, 0.6)
        assertEquals(EtatTroncon.VALIDE, cm.etat("m1", 0))
        // Incidence 50° > 45° configurée : non fiable.
        val cm2 = CoverageMap(
            murs = listOf(mur("m1", 0.0, 0.0, 0.50, 0.0)),
            longueurTronconM = 0.10,
            observationsRequises = 2,
            positionsMinDistinctesM = 0.20,
            incidenceMaxDeg = 45.0
        )
        cm2.ajouterObservation("m1", 0, V3(0.0, 0.0, 0.0), 50.0, 0.9)
        cm2.ajouterObservation("m1", 0, V3(0.25, 0.0, 0.0), 50.0, 0.9)
        assertEquals(EtatTroncon.PARTIEL, cm2.etat("m1", 0))
    }
}
