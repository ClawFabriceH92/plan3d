package fr.fh.plan3d.view3d

import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.V3
import fr.fh.plan3d.model.Wall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Tests du moteur 3D : extrusion des murs, percement des ouvertures,
 * triangulation du sol, caméra orbitale, projection et tri du peintre.
 */
class View3DTest {

    // ---------------------------------------------------------------------
    // Outils
    // ---------------------------------------------------------------------

    private fun sous(a: V3, b: V3) = V3(a.x - b.x, a.y - b.y, a.z - b.z)

    private fun cross(a: V3, b: V3) = V3(
        a.y * b.z - a.z * b.y,
        a.z * b.x - a.x * b.z,
        a.x * b.y - a.y * b.x
    )

    private fun dot(a: V3, b: V3) = a.x * b.x + a.y * b.y + a.z * b.z

    private fun norme(a: V3) = sqrt(dot(a, a))

    private fun aire(t: Triangle): Double = norme(cross(sous(t.b, t.a), sous(t.c, t.a))) / 2.0

    private fun centre(t: Triangle): V3 = V3(
        (t.a.x + t.b.x + t.c.x) / 3.0,
        (t.a.y + t.b.y + t.c.y) / 3.0,
        (t.a.z + t.b.z + t.c.z) / 3.0
    )

    private fun piece4x3(avecOuvertures: Boolean = true, hauteur: Double = 2.5): Piece {
        val p = Piece(id = "p1", nom = "Séjour", hauteurM = hauteur)
        p.murs.add(Wall("m1", Pt(0.0, 0.0), Pt(4.0, 0.0), epaisseurM = 0.10))
        p.murs.add(Wall("m2", Pt(4.0, 0.0), Pt(4.0, 3.0), epaisseurM = 0.10))
        p.murs.add(Wall("m3", Pt(4.0, 3.0), Pt(0.0, 3.0), epaisseurM = 0.10))
        p.murs.add(Wall("m4", Pt(0.0, 3.0), Pt(0.0, 0.0), epaisseurM = 0.10))
        if (avecOuvertures) {
            p.ouvertures.add(Opening("o1", "m1", "porte", 1.0, 0.9, 2.0, 0.0))
        }
        return p
    }

    private fun pieceEnL(): Piece {
        val p = Piece(id = "l1", nom = "Pièce en L", hauteurM = 2.5)
        val pts = listOf(
            Pt(0.0, 0.0), Pt(4.0, 0.0), Pt(4.0, 1.0),
            Pt(1.0, 1.0), Pt(1.0, 3.0), Pt(0.0, 3.0)
        )
        for (i in pts.indices) {
            p.murs.add(Wall("m${i + 1}", pts[i], pts[(i + 1) % pts.size], epaisseurM = 0.10))
        }
        return p
    }

    // ---------------------------------------------------------------------
    // Modèle 3D et extrusion
    // ---------------------------------------------------------------------

    @Test
    fun pieceVideDonneUnModeleSansTriangleEtBoiteNulle() {
        val vide = Piece(id = "vide", nom = "Vide")
        val m = Generateur3D.architectural(vide)
        assertEquals(0, m.nbTriangles())
        val (min, max) = m.boiteEnglobante()
        assertEquals(V3(0.0, 0.0, 0.0), min)
        assertEquals(V3(0.0, 0.0, 0.0), max)
        assertEquals(0, Generateur3D.maillageBrut(vide).nbTriangles())
        assertEquals(0.0, Modele3D(emptyList()).boiteEnglobante().first.x, 0.0)
    }

    @Test
    fun boiteEnglobanteDeLaPiece4x3EstExacte() {
        val m = Generateur3D.architectural(piece4x3())
        val (min, max) = m.boiteEnglobante()
        assertEquals(0.0, min.x, 1e-9)
        assertEquals(0.0, min.y, 1e-9)
        assertEquals(0.0, min.z, 1e-9)
        assertEquals(4.0, max.x, 1e-9)
        assertEquals(2.5, max.y, 1e-9)
        assertEquals(3.0, max.z, 1e-9)
    }

    @Test
    fun nombreDeTrianglesCoherentAvecEtSansOuverture() {
        val sansOuverture = Generateur3D.architectural(piece4x3(avecOuvertures = false))
        // 4 murs x 10 triangles (2 faces, dessus, 2 abouts) + sol 2 + plafond 2
        assertEquals(44, sansOuverture.nbTriangles())
        val avecPorte = Generateur3D.architectural(piece4x3())
        assertTrue("La porte ajoute des triangles", avecPorte.nbTriangles() > sansOuverture.nbTriangles())
        assertTrue(avecPorte.nbTriangles() in 50..90)
    }

    @Test
    fun laPorteNeEstPasRecouverteParLeMurExterieur() {
        val m = Generateur3D.architectural(piece4x3())
        val mursZ0 = m.triangles.filter { t ->
            t.groupe == "murs" &&
                abs(t.a.z) < 1e-6 && abs(t.b.z) < 1e-6 && abs(t.c.z) < 1e-6
        }
        assertTrue(mursZ0.isNotEmpty())
        for (t in mursZ0) {
            val c = centre(t)
            assertFalse(
                "Un triangle de mur couvre la zone de la porte (x=${c.x}, y=${c.y})",
                c.x > 1.02 && c.x < 1.88 && c.y > 0.02 && c.y < 1.98
            )
        }
        // Le linteau au-dessus de la porte reste présent
        assertTrue(
            mursZ0.any { t ->
                val c = centre(t)
                c.x > 1.0 && c.x < 1.9 && c.y > 2.0
            }
        )
    }

    @Test
    fun tableauxDePortePresentsEtOrientesDansLOuverture() {
        val m = Generateur3D.architectural(piece4x3())
        val tableaux = m.triangles.filter { it.groupe == "tableaux" }
        assertTrue("Au moins 3 quads de tableaux", tableaux.size >= 6)
        // Joue au droit du bord de la porte (x = 1,0), de y = 0 à y = 2,0
        val joue = tableaux.filter { t ->
            abs(t.a.x - 1.0) < 1e-6 && abs(t.b.x - 1.0) < 1e-6 && abs(t.c.x - 1.0) < 1e-6
        }
        assertTrue("Joue verticale présente", joue.isNotEmpty())
        assertTrue(joue.all { t -> t.a.y >= -1e-6 && t.b.y <= 2.0 + 1e-6 && t.c.y <= 2.0 + 1e-6 })
        // Normale de la joue orientée vers l'ouverture (+X)
        assertTrue(joue.all { it.normale.x > 0.9 })
    }

    @Test
    fun fenetrePercéeEntreAllegeEtAllegePlusHauteur() {
        val p = piece4x3(avecOuvertures = false)
        p.ouvertures.add(Opening("f1", "m1", "fenetre", 1.5, 1.2, 1.2, 0.9))
        val m = Generateur3D.architectural(p)
        val mursZ0 = m.triangles.filter { t ->
            t.groupe == "murs" &&
                abs(t.a.z) < 1e-6 && abs(t.b.z) < 1e-6 && abs(t.c.z) < 1e-6
        }
        assertTrue(mursZ0.isNotEmpty())
        for (t in mursZ0) {
            val c = centre(t)
            assertFalse(
                "Un triangle de mur couvre la fenêtre (x=${c.x}, y=${c.y})",
                c.x > 1.52 && c.x < 2.68 && c.y > 0.92 && c.y < 2.08
            )
        }
        // Appui (y = 0,9) et linteau (y = 2,1) présents dans les tableaux
        val tableaux = m.triangles.filter { it.groupe == "tableaux" }
        assertTrue(
            "Appui de fenêtre",
            tableaux.any { t -> abs(centre(t).y - 0.9) < 1e-6 && t.normale.y > 0.9 }
        )
        assertTrue(
            "Linteau de fenêtre",
            tableaux.any { t -> abs(centre(t).y - 2.1) < 1e-6 && t.normale.y < -0.9 }
        )
    }

    @Test
    fun maillageBrutNePercePasEtMarqueTousLesGroupes() {
        val m = Generateur3D.maillageBrut(piece4x3())
        assertTrue(m.nbTriangles() > 0)
        assertTrue(m.triangles.all { it.groupe == "maillage" })
        val (min, max) = m.boiteEnglobante()
        assertEquals(4.0, max.x, 1e-9)
        assertEquals(2.5, max.y, 1e-9)
        assertEquals(3.0, max.z, 1e-9)
        // Sans percée, le mur extérieur couvre bien la zone de la porte
        val couvrePorte = m.triangles.any { t ->
            val c = centre(t)
            abs(t.a.z) < 1e-6 && abs(t.b.z) < 1e-6 && abs(t.c.z) < 1e-6 &&
                c.x > 1.02 && c.x < 1.88 && c.y > 0.02 && c.y < 1.98
        }
        assertTrue("Le maillage brut garde le mur plein", couvrePorte)
    }

    @Test
    fun solEtPlafondOntLesBonnesAiresEtNormales() {
        val m = Generateur3D.architectural(piece4x3())
        val sol = m.triangles.filter { it.groupe == "sol" }
        val plafond = m.triangles.filter { it.groupe == "plafond" }
        assertEquals(2, sol.size)
        assertEquals(2, plafond.size)
        assertEquals(12.0, sol.sumOf { aire(it) }, 1e-9)
        assertEquals(12.0, plafond.sumOf { aire(it) }, 1e-9)
        assertTrue(sol.all { abs(it.a.y) < 1e-9 && it.normale.y > 0.999 })
        assertTrue(plafond.all { abs(it.a.y - 2.5) < 1e-9 && it.normale.y < -0.999 })
    }

    @Test
    fun pieceEnLConcaveEstTrianguléeCorrectement() {
        val m = Generateur3D.architectural(pieceEnL())
        val sol = m.triangles.filter { it.groupe == "sol" }
        assertEquals(4, sol.size)
        assertEquals(6.0, sol.sumOf { aire(it) }, 1e-9)
        assertEquals(6.0, m.triangles.filter { it.groupe == "plafond" }.sumOf { aire(it) }, 1e-9)
        val (min, max) = m.boiteEnglobante()
        assertEquals(0.0, min.x, 1e-9)
        assertEquals(4.0, max.x, 1e-9)
        assertEquals(3.0, max.z, 1e-9)
        assertEquals(2.5, max.y, 1e-9)
    }

    @Test
    fun normalesUnitairesEtAucunTriangleDegénéré() {
        val m = Generateur3D.architectural(piece4x3())
        for (t in m.triangles) {
            assertEquals("Normale unitaire", 1.0, norme(t.normale), 1e-6)
            assertTrue("Aire strictement positive", aire(t) > 1e-9)
        }
    }

    @Test
    fun couleursDistinctesParGroupe() {
        val m = Generateur3D.architectural(piece4x3())
        val couleurs = m.triangles.groupBy { it.groupe }.mapValues { it.value.first().couleur }
        assertEquals(4, couleurs.size)
        assertEquals(4, couleurs.values.toSet().size)
        // Les couleurs sont opaques (canal alpha à 255)
        assertTrue(couleurs.values.all { (it ushr 24) and 0xFF == 0xFF })
    }

    // ---------------------------------------------------------------------
    // Caméra et projection
    // ---------------------------------------------------------------------

    @Test
    fun projectionDuPointViseDonneLeCentreDeLEcran() {
        val cam = CameraOrbite()
        val p = cam.projeter(cam.cible, 800f, 600f)
        assertNotNull(p)
        assertEquals(400f, p!!.x, 1e-3f)
        assertEquals(300f, p!!.y, 1e-3f)
        assertEquals(cam.distance, p.profondeur, 1e-6)
    }

    @Test
    fun pointDerriereLaCameraRetourneNull() {
        val cam = CameraOrbite()
        val pos = cam.position()
        val avant = V3(cam.cible.x - pos.x, cam.cible.y - pos.y, cam.cible.z - pos.z)
        val n = norme(avant)
        val derriere = V3(
            pos.x - avant.x / n * 2.0,
            pos.y - avant.y / n * 2.0,
            pos.z - avant.z / n * 2.0
        )
        assertNull(cam.projeter(derriere, 800f, 600f))
        assertNull(cam.projeter(pos, 800f, 600f))
    }

    @Test
    fun orbiteZoomPanoramiqueEtVuesSontBornes() {
        val cam = CameraOrbite(yawDeg = 0.0, pitchDeg = 30.0, distance = 10.0)
        cam.orbiter(45.0, 10.0)
        assertEquals(45.0, cam.yawDeg, 1e-9)
        assertEquals(40.0, cam.pitchDeg, 1e-9)
        cam.orbiter(0.0, 1000.0)
        assertEquals(89.5, cam.pitchDeg, 1e-9)
        cam.orbiter(0.0, -1000.0)
        assertEquals(1.0, cam.pitchDeg, 1e-9)
        cam.orbiter(400.0, 0.0)
        assertTrue(cam.yawDeg >= -180.0 && cam.yawDeg <= 180.0)

        val d0 = cam.distance
        cam.zoomer(0.5)
        assertEquals(d0 * 0.5, cam.distance, 1e-9)
        cam.zoomer(1e9)
        assertEquals(500.0, cam.distance, 1e-9)
        cam.zoomer(1e-9)
        assertEquals(0.3, cam.distance, 1e-9)
        cam.zoomer(-1.0)
        assertEquals(0.3, cam.distance, 1e-9)

        val cible0 = cam.cible
        cam.zoomer(20.0)
        cam.panoramiquer(100.0, 50.0)
        assertTrue("La cible bouge", cam.cible != cible0)
        assertEquals(6.0, cam.distance, 1e-9)

        cam.vueDessus()
        assertEquals(0.0, cam.yawDeg, 1e-9)
        assertEquals(89.0, cam.pitchDeg, 1e-9)
        cam.vueMaisonDePoupee()
        assertEquals(30.0, cam.yawDeg, 1e-9)
        assertEquals(45.0, cam.pitchDeg, 1e-9)
    }

    @Test
    fun positionDeLaCameraRespecteLaDistanceALaCible() {
        val cam = CameraOrbite()
        val pos = cam.position()
        val d = norme(sous(pos, cam.cible))
        assertEquals(cam.distance, d, 1e-9)
        assertTrue(pos.y > cam.cible.y)
    }

    // ---------------------------------------------------------------------
    // Tri du peintre et éclairage
    // ---------------------------------------------------------------------

    @Test
    fun triDeterministeDecroissantEtSansFaceCachee() {
        val m = Generateur3D.architectural(piece4x3())
        val cam = CameraOrbite()
        val a = Rendu3D.trier(m, cam, 800f, 600f)
        val b = Rendu3D.trier(m, cam, 800f, 600f)
        assertTrue(a.isNotEmpty())
        assertEquals(a, b)
        for (i in 1 until a.size) {
            assertTrue("Tri par profondeur décroissante", a[i - 1].profondeur >= a[i].profondeur)
        }
        assertTrue(a.all { it.normaleVisible })
        // Toutes les faces renvoyées sont orientées vers la caméra
        val pos = cam.position()
        val modelToTrie = m.triangles.filter { t ->
            val c = centre(t)
            dot(t.normale, sous(pos, c)) > 1e-9
        }
        assertTrue(modelToTrie.isNotEmpty())
        assertTrue(a.size <= modelToTrie.size)
    }

    @Test
    fun vueDeDessusMasqueLePlafondParFaceCulling() {
        val m = Generateur3D.architectural(piece4x3())
        val cam = CameraOrbite()
        cam.vueDessus()
        val tries = Rendu3D.trier(m, cam, 800f, 600f)
        assertTrue(tries.isNotEmpty())
        assertTrue("Plafond invisible vu de dessus", tries.none { it.couleur == Generateur3D.COULEUR_PLAFOND })
        assertTrue("Sol visible vu de dessus", tries.any { it.couleur == Generateur3D.COULEUR_SOL })
    }

    @Test
    fun eclairageEclaircitEtAssombritDe25PourCent() {
        val base = 0xFF808080.toInt()
        val face = Rendu3D.eclairage(base, V3(0.0, 1.0, 0.0), V3(0.0, 1.0, 0.0))
        assertEquals(0xFF, (face ushr 24) and 0xFF)
        assertEquals(160, (face ushr 16) and 0xFF)  // 128 x 1,25
        assertEquals(160, face and 0xFF)

        val dos = Rendu3D.eclairage(base, V3(0.0, 1.0, 0.0), V3(0.0, -1.0, 0.0))
        assertEquals(96, (dos ushr 16) and 0xFF)    // 128 x 0,75

        val perpendiculaire = Rendu3D.eclairage(base, V3(0.0, 1.0, 0.0), V3(1.0, 0.0, 0.0))
        assertEquals(base, perpendiculaire)

        // La luminosité par défaut éclaircit une face orientée vers le haut
        val defaut = Rendu3D.eclairage(base, V3(0.0, 1.0, 0.0))
        val rDefaut = (defaut ushr 16) and 0xFF
        assertTrue(rDefaut in 140..160)

        // Le canal alpha est conservé
        val translucide = Rendu3D.eclairage(0x7F808080, V3(0.0, 1.0, 0.0), V3(0.0, 1.0, 0.0))
        assertEquals(0x7F, (translucide ushr 24) and 0xFF)

        // Direction de lumière nulle : aucune modification
        val nul = Rendu3D.eclairage(base, V3(0.0, 1.0, 0.0), V3(0.0, 0.0, 0.0))
        assertEquals(base, nul)
    }
}
