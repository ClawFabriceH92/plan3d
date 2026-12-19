package fr.fh.plan3d

import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Wall
import fr.fh.plan3d.ui.Evaluation
import fr.fh.plan3d.ui.changerLongueur
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class EvaluationTest {

    private fun carre(cote: Double = 4.0) = listOf(
        Wall("m1", Pt(0.0, 0.0), Pt(cote, 0.0)),
        Wall("m2", Pt(cote, 0.0), Pt(cote, cote)),
        Wall("m3", Pt(cote, cote), Pt(0.0, cote)),
        Wall("m4", Pt(0.0, cote), Pt(0.0, 0.0))
    )

    @Test
    fun carre_parfait_score_72() {
        val p = fr.fh.plan3d.model.Piece(id = "p", nom = "Test", murs = carre().toMutableList())
        val s = Evaluation.calculer(p)
        // 0,40 x 100 + 0,20 x 100 + 0,15 x 80 + 0,15 x 100 - 0 = 87
        assertEquals(87, s.total)
        assertEquals(100, s.anglesValidesPct)
        assertEquals("Excellent", s.libelle())
    }

    @Test
    fun piece_biaisee_angles_partiels() {
        val murs = listOf(
            Wall("m1", Pt(0.0, 0.0), Pt(4.0, 0.0)),
            Wall("m2", Pt(4.0, 0.0), Pt(4.0, 3.0)),
            Wall("m3", Pt(4.0, 3.0), Pt(0.0, 3.5)),
            Wall("m4", Pt(0.0, 3.5), Pt(0.0, 0.0))
        )
        val p = fr.fh.plan3d.model.Piece(id = "p", nom = "Test", murs = murs.toMutableList())
        val s = Evaluation.calculer(p)
        // 2 angles droits sur 4 valides
        assertEquals(50, s.anglesValidesPct)
    }

    @Test
    fun changer_longueur_conserve_les_angles_et_ferme_le_polygone() {
        val murs = carre(4.0)
        val modifies = changerLongueur(murs, 0, 5.0)
        assertEquals(5.0, modifies[0].longueur(), 1e-6)
        // m2 et m3 gardent leur direction
        assertEquals(90.0, modifies[1].angleDeg(), 1e-6)
        assertEquals(180.0, modifies[2].angleDeg(), 1e-6)
        // le mur opposé (parallèle) est translaté : le rectangle reste rectangle
        assertEquals(5.0, modifies[2].longueur(), 1e-6)
        assertEquals(270.0, modifies[3].angleDeg() + 360.0, 1e-6)
        // polygone fermé
        val dernier = modifies.last().fin
        val premier = modifies.first().debut
        assertEquals(0.0, hypot(dernier.x - premier.x, dernier.y - premier.y), 1e-6)
        // carré 4x4 étiré en 5x4 : 20 m²
        assertEquals(20.0, fr.fh.plan3d.model.Piece.surface(modifies), 1e-6)
    }

    @Test
    fun surface_et_perimetre() {
        val murs = carre(4.0)
        assertEquals(16.0, fr.fh.plan3d.model.Piece.surface(murs), 1e-6)
        assertEquals(16.0, fr.fh.plan3d.model.Piece.perimetre(murs), 1e-6)
        assertTrue(fr.fh.plan3d.model.Piece.ferme(murs))
    }
}
