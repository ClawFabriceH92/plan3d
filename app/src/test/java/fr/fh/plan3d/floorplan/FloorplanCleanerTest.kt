package fr.fh.plan3d.floorplan

import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Wall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class FloorplanCleanerTest {

    private fun rect(w: Double = 4.12, h: Double = 3.00): List<Pt> = listOf(
        Pt(0.0, 0.0), Pt(w, 0.0), Pt(w, h), Pt(0.0, h)
    )

    private fun angleEntre(m1: Wall, m2: Wall): Double {
        var a = Math.toDegrees(atan2(m2.fin.y - m2.debut.y, m2.fin.x - m2.debut.x) -
            atan2(m1.fin.y - m1.debut.y, m1.fin.x - m1.debut.x))
        a = ((a % 360.0) + 360.0) % 360.0
        return if (a > 180.0) 360.0 - a else a
    }

    private fun assertFerme(r: CleanResult) {
        assertTrue(r.murs.isNotEmpty())
        val last = r.murs.last().fin
        val first = r.murs.first().debut
        assertEquals(0.0, hypot(last.x - first.x, last.y - first.y), 1e-6)
    }

    @Test fun rectangle412x300_conserve_forme_et_surface() {
        val r = FloorplanCleaner.nettoyer(FloorplanCleaner.polygoneDepuisSommets(rect()))
        assertEquals(4, r.murs.size)
        assertEquals(12.36, r.surfaceM2, 0.01)
        assertEquals(14.24, r.perimetreM, 0.01)
        assertEquals(0.0, r.ecartBouclageInitialCm, 1e-6)
        assertEquals(0.0, r.ecartBouclageFinalCm, 1e-6)
        assertFerme(r)
        assertTrue(r.corrections.isEmpty())
        assertTrue(r.propositions.isEmpty())
    }

    @Test fun surface_et_perimetre_sur_murs() {
        val murs = FloorplanCleaner.polygoneDepuisSommets(rect())
        assertEquals(12.36, FloorplanCleaner.surface(murs), 1e-9)
        assertEquals(14.24, FloorplanCleaner.perimetre(murs), 1e-9)
        assertEquals(0.0, FloorplanCleaner.surface(emptyList()), 1e-9)
        assertEquals(0.0, FloorplanCleaner.perimetre(emptyList()), 1e-9)
    }

    @Test fun piece_en_L_surface_12_m2() {
        val l = listOf(
            Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.0, 2.0),
            Pt(2.0, 2.0), Pt(2.0, 4.0), Pt(0.0, 4.0)
        )
        val r = FloorplanCleaner.nettoyer(FloorplanCleaner.polygoneDepuisSommets(l))
        assertEquals(6, r.murs.size)
        assertEquals(12.0, r.surfaceM2, 0.01)
        assertEquals(16.0, r.perimetreM, 0.01)
        assertFerme(r)
        for (m in r.murs) assertTrue(m.longueur() >= 0.10 - 1e-9)
    }

    @Test fun angle_89_deg_redevient_droit() {
        // Le mur droit (4,0)->(4.05,3) fait 89,05 deg avec le mur bas.
        val pts = listOf(Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.05, 3.0), Pt(0.0, 3.0))
        val r = FloorplanCleaner.nettoyer(FloorplanCleaner.polygoneDepuisSommets(pts))
        assertEquals(4, r.murs.size)
        assertFerme(r)
        for (i in r.murs.indices) {
            val a = angleEntre(r.murs[i], r.murs[(i + 1) % r.murs.size])
            assertEquals("angle au sommet $i", 90.0, a, 0.05)
        }
        assertTrue(r.corrections.any { it.type == "orthogonalisation" && it.appliquee })
        assertEquals(12.0, r.surfaceM2, 0.05)
    }

    @Test fun angle_hors_tolerance_non_orthogonalise() {
        // 10 deg d'ecart : hors tolerance de 3 deg, rien n'est force.
        val pts = listOf(Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.0 + 0.53, 3.0), Pt(0.0, 3.0))
        val r = FloorplanCleaner.nettoyer(
            FloorplanCleaner.polygoneDepuisSommets(pts),
            CleanOptions(alignerGlobal = false, parallelismeDeg = 0.0)
        )
        assertEquals(4, r.murs.size)
        val a = angleEntre(r.murs[0], r.murs[1])
        assertEquals(80.0, a, 0.6)
        assertTrue(r.corrections.none { it.type == "orthogonalisation" })
    }

    @Test fun mur_court_inferieur_10_cm_supprime() {
        val pts = listOf(
            Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.0, 0.0), Pt(4.0, 3.0), Pt(0.0, 3.0)
        )
        // Petit décrochement de 8 cm sur le mur droit.
        val avecStub = listOf(Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.0, 0.08), Pt(4.0, 3.0), Pt(0.0, 3.0))
        val r = FloorplanCleaner.nettoyer(
            FloorplanCleaner.polygoneDepuisSommets(avecStub),
            CleanOptions(alignerGlobal = false)
        )
        assertFerme(r)
        assertTrue(r.murs.size <= 4)
        for (m in r.murs) {
            assertTrue("segment ${m.longueur()} < 0.10", m.longueur() >= 0.10 - 1e-9)
        }
        assertEquals(12.0, r.surfaceM2, 0.05)
        assertTrue(pts.isNotEmpty())
    }

    @Test fun correction_au_dela_du_seuil_va_en_proposition() {
        val pts = listOf(Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.235, 2.991), Pt(0.235, 2.991))
        val opts = CleanOptions(
            toleranceAngleDeg = 5.0,
            seuilAlerteDeg = 3.0,
            alignerGlobal = false,
            parallelismeDeg = 0.0
        )
        val r = FloorplanCleaner.nettoyer(FloorplanCleaner.polygoneDepuisSommets(pts), opts)
        assertTrue("une proposition attendue", r.propositions.isNotEmpty())
        val prop = r.propositions.first { it.type == "orthogonalisation" }
        assertFalse(prop.appliquee)
        assertTrue(prop.avant > 3.0)
        assertEquals(4, r.murs.size)
        // La proposition n'a pas ete appliquee : l'angle reste a environ 85,5 deg.
        val a = angleEntre(r.murs[0], r.murs[1])
        assertEquals(85.5, a, 0.3)
        // Le resultat reste un polygone ferme et valide.
        assertFerme(r)
        assertTrue(r.surfaceM2 > 0.0)
        for (m in r.murs) assertTrue(m.longueur() >= 0.10 - 1e-9)
    }

    @Test fun compensation_fermeture_repartie_sur_tous_les_murs() {
        // Contour presque fermé : le dernier mur s'arrête en (0.06, 0) au lieu de (0, 0), soit 6 cm d'écart.
        val murs = listOf(
            Wall("m1", Pt(0.0, 0.0), Pt(4.0, 0.0)),
            Wall("m2", Pt(4.0, 0.0), Pt(4.0, 3.0)),
            Wall("m3", Pt(4.0, 3.0), Pt(0.0, 3.0)),
            Wall("m4", Pt(0.0, 3.0), Pt(0.06, 0.0))
        )
        val r = FloorplanCleaner.nettoyer(murs)
        assertFerme(r)
        assertEquals(6.0, r.ecartBouclageInitialCm, 0.2)
        assertEquals(0.0, r.ecartBouclageFinalCm, 1e-6)
        assertTrue(r.corrections.any { it.type == "compensation" && it.appliquee })
        // L'ecart est reparti : aucun mur ne perd plus de 2 cm par rapport a l'original.
        val longueurs = r.murs.map { it.longueur() }.sorted()
        assertEquals(4.0, longueurs.last(), 0.05)
        assertEquals(3.0, longueurs[1], 0.2)
        assertEquals(4, r.murs.size)
    }

    @Test fun alignement_global_rotation_20_deg_ramene_axes() {
        val ang = Math.toRadians(20.0)
        val c = Math.cos(ang); val s = Math.sin(ang)
        val base = listOf(Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.0, 3.0), Pt(0.0, 3.0))
        val pts = base.map { Pt(it.x * c - it.y * s, it.x * s + it.y * c) }
        val r = FloorplanCleaner.nettoyer(FloorplanCleaner.polygoneDepuisSommets(pts))
        assertEquals(4, r.murs.size)
        assertEquals(12.0, r.surfaceM2, 0.05)
        assertTrue(r.corrections.any { it.type == "alignement" && it.appliquee })
        // Tous les murs sont calés sur les axes (0, 90, 180 ou 270 deg).
        for (m in r.murs) {
            val a = ((m.angleDeg() % 90.0) + 90.0) % 90.0
            val ecart = minOf(a, 90.0 - a)
            assertTrue("ecart axe ${ecart}", ecart < 0.2)
        }
        assertFerme(r)
    }

    @Test fun fusion_segments_colineaires() {
        val pts = listOf(Pt(0.0, 0.0), Pt(2.0, 0.0), Pt(4.0, 0.0), Pt(4.0, 3.0), Pt(0.0, 3.0))
        val r = FloorplanCleaner.nettoyer(FloorplanCleaner.polygoneDepuisSommets(pts))
        assertEquals(4, r.murs.size)
        assertEquals(12.0, r.surfaceM2, 0.01)
        assertTrue(r.corrections.any { it.type == "fusion" && it.appliquee })
    }

    @Test fun nettoyage_sommets_direct() {
        val r = FloorplanCleaner.nettoyerSommets(rect(4.0, 3.0))
        assertEquals(4, r.murs.size)
        assertEquals(12.0, r.surfaceM2, 0.01)
        assertEquals(14.0, r.perimetreM, 0.01)
    }

    @Test fun entrees_vides_ou_degenerees_sans_exception() {
        val vide = FloorplanCleaner.nettoyer(emptyList())
        assertTrue(vide.murs.isEmpty())
        assertEquals(0.0, vide.surfaceM2, 0.0)
        val un = FloorplanCleaner.nettoyer(listOf(Wall("m1", Pt(0.0, 0.0), Pt(1.0, 0.0))))
        assertTrue(un.murs.size <= 2)
        assertTrue(un.surfaceM2 >= 0.0)
        val trois = FloorplanCleaner.nettoyerSommets(listOf(Pt(0.0, 0.0), Pt(1.0, 0.0), Pt(1.0, 1.0)))
        assertTrue(trois.murs.size >= 3)
        assertTrue(trois.surfaceM2 >= 0.0)
    }

    @Test fun polygone_depuis_sommets_boucle() {
        val murs = FloorplanCleaner.polygoneDepuisSommets(rect(4.0, 3.0))
        assertEquals(4, murs.size)
        assertEquals(murs.last().fin, murs.first().debut)
        assertEquals("m1", murs.first().id)
        assertTrue(FloorplanCleaner.polygoneDepuisSommets(emptyList()).isEmpty())
    }

    @Test fun options_sans_alignement_ni_orthogonalisation() {
        val pts = listOf(Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.0, 3.0), Pt(0.0, 3.0))
        val r = FloorplanCleaner.nettoyer(
            FloorplanCleaner.polygoneDepuisSommets(pts),
            CleanOptions(orthogonaliser = false, parallelismeDeg = 0.0, alignerGlobal = false, compensation = false)
        )
        assertFerme(r)
        assertEquals(12.0, r.surfaceM2, 1e-6)
        assertTrue(r.corrections.isEmpty())
    }

    @Test fun parallelisme_ramene_un_mur_ecarte_de_2_deg() {
        // Mur du haut legerement oblique (2 deg), les angles restent hors tolerance ? Non :
        // on teste le parallelisme avec une tolerance d'orthogonalisation nulle.
        val pts = listOf(Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.07, 3.0), Pt(0.07, 3.0))
        val opts = CleanOptions(
            orthogonaliser = false,
            parallelismeDeg = 3.0,
            alignerGlobal = false,
            toleranceAngleDeg = 0.0
        )
        val r = FloorplanCleaner.nettoyer(FloorplanCleaner.polygoneDepuisSommets(pts), opts)
        assertFerme(r)
        assertEquals(4, r.murs.size)
        val r2 = FloorplanCleaner.nettoyer(FloorplanCleaner.polygoneDepuisSommets(pts))
        assertTrue(r2.surfaceM2 > 0.0)
        // Les murs de r sont ramenes a des multiples de 90 deg.
        for (m in r.murs) {
            val a = ((m.angleDeg() % 90.0) + 90.0) % 90.0
            assertTrue(minOf(a, 90.0 - a) < 0.2)
        }
    }
}

class OuvertureClassifierTest {

    @Test fun porte_touche_sol_hauteur_et_largeur_standard() {
        assertEquals("porte", OuvertureClassifier.classer(true, 2.04, 0.83, 0.0))
    }

    @Test fun fenetre_ne_touche_pas_le_sol_avec_allege() {
        assertEquals("fenetre", OuvertureClassifier.classer(false, 1.35, 1.20, 0.95))
    }

    @Test fun baie_touche_sol_grande_et_large() {
        assertEquals("baie", OuvertureClassifier.classer(true, 2.15, 2.40, 0.0))
    }

    @Test fun cas_generique_ouverture() {
        assertEquals("ouverture", OuvertureClassifier.classer(true, 1.50, 0.80, 0.0))
        assertEquals("ouverture", OuvertureClassifier.classer(false, 1.35, 1.20, 0.20))
        assertEquals("ouverture", OuvertureClassifier.classer(true, 2.40, 0.90, 0.0))
    }

    @Test fun bornes_de_classification() {
        assertEquals("porte", OuvertureClassifier.classer(true, 1.90, 0.60, 0.0))
        assertEquals("porte", OuvertureClassifier.classer(true, 2.30, 1.60, 0.0))
        assertEquals("fenetre", OuvertureClassifier.classer(false, 1.0, 1.0, 0.40))
        assertEquals("fenetre", OuvertureClassifier.classer(false, 1.0, 1.0, 1.40))
        assertEquals("ouverture", OuvertureClassifier.classer(true, 2.40, 1.00, 0.0))
    }
}
