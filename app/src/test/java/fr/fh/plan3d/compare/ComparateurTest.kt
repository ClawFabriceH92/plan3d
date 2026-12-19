package fr.fh.plan3d.compare

import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Wall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ComparateurTest {

    private fun pieceRect(id: String = "p1"): Piece {
        val p = Piece(id, "Séjour")
        p.murs.add(Wall("m1", Pt(0.0, 0.0), Pt(4.0, 0.0)))
        p.murs.add(Wall("m2", Pt(4.0, 0.0), Pt(4.0, 3.0)))
        p.murs.add(Wall("m3", Pt(4.0, 3.0), Pt(0.0, 3.0)))
        p.murs.add(Wall("m4", Pt(0.0, 3.0), Pt(0.0, 0.0)))
        return p
    }

    private fun tournerEtTranslater(murs: List<Wall>, angleDeg: Double, tx: Double, ty: Double): List<Wall> {
        val r = Math.toRadians(angleDeg)
        val c = cos(r)
        val s = sin(r)
        fun t(p: Pt) = Pt(p.x * c - p.y * s + tx, p.x * s + p.y * c + ty)
        return murs.map { it.copy(debut = t(it.debut), fin = t(it.fin)) }
    }

    @Test
    fun recalage_meme_piece_rotation_et_translation_nulles() {
        val p = pieceRect()
        val calage = Comparateur.recaler(p.murs.toList(), p.murs.toList())
        assertEquals(0.0, calage.rotationDeg, 0.01)
        assertEquals(0.0, calage.txM, 1e-6)
        assertEquals(0.0, calage.tyM, 1e-6)
        val vr = Comparateur.verifierRecalage(p.murs.toList(), p.murs.toList())
        assertTrue(vr.valide)
        assertEquals(0.0, vr.ecartResiduelM, 1e-6)
    }

    @Test
    fun recalage_retrouve_une_rotation_de_30_degres_et_une_translation() {
        val p = pieceRect()
        val nouveaux = tournerEtTranslater(p.murs.toList(), 30.0, 1.0, 2.0)
        // On ramène le nouveau plan sur l'ancien : rotation -30°.
        val calage = Comparateur.recaler(p.murs.toList(), nouveaux)
        assertEquals(-30.0, calage.rotationDeg, 0.05)
        // Translation attendue : -R(-30) * (1, 2), car le calage ramène le nouveau plan.
        val txAttendu = -(1.0 * cos(Math.toRadians(-30.0)) - 2.0 * sin(Math.toRadians(-30.0)))
        val tyAttendu = -(1.0 * sin(Math.toRadians(-30.0)) + 2.0 * cos(Math.toRadians(-30.0)))
        assertEquals(txAttendu, calage.txM, 1e-3)
        assertEquals(tyAttendu, calage.tyM, 1e-3)

        // Et dans l'autre sens, recaler(nouveau, ancien) retrouve +30°.
        val inverse = Comparateur.recaler(nouveaux, p.murs.toList())
        assertEquals(30.0, inverse.rotationDeg, 0.05)

        // Après application, les murs recouvrent exactement les murs d'origine.
        val appliques = Comparateur.appliquer(nouveaux, calage)
        for (i in appliques.indices) {
            assertEquals(p.murs[i].debut.x, appliques[i].debut.x, 1e-3)
            assertEquals(p.murs[i].debut.y, appliques[i].debut.y, 1e-3)
            assertEquals(p.murs[i].fin.x, appliques[i].fin.x, 1e-3)
            assertEquals(p.murs[i].fin.y, appliques[i].fin.y, 1e-3)
        }
        val vr = Comparateur.verifierRecalage(p.murs.toList(), nouveaux)
        assertTrue(vr.valide)
        assertTrue(vr.ecartResiduelM < 0.01)
    }

    @Test
    fun recalage_non_fiable_marque_invalide() {
        val p = pieceRect()
        // Nouveau plan sans aucune direction ni longueur commune avec l'ancien.
        val autre = listOf(
            Wall("x1", Pt(0.0, 0.0), Pt(2.0, 1.0)),
            Wall("x2", Pt(2.0, 1.0), Pt(1.5, 2.5)),
            Wall("x3", Pt(1.5, 2.5), Pt(0.0, 0.0))
        )
        val vr = Comparateur.verifierRecalage(p.murs.toList(), autre)
        assertFalse(vr.valide)
        assertTrue(vr.ecartResiduelM > 0.30)
    }

    @Test
    fun comparer_meme_piece_aucune_difference() {
        val a = pieceRect()
        val b = pieceRect()
        val diff = Comparateur.comparer(a, b, 0.01, 0.01)
        assertTrue(diff.toString(), diff.isEmpty())
    }

    @Test
    fun comparer_mur_decale_de_10cm_difference_significative() {
        val ancien = pieceRect()
        val nouveau = pieceRect()
        // Le mur m1 est décalé de 10 cm vers l'extérieur (-Y).
        nouveau.murs[0] = Wall("m1", Pt(0.0, -0.10), Pt(4.0, -0.10))
        val diff = Comparateur.comparer(ancien, nouveau, 0.02, 0.02)
        val deplaces = diff.filter { it.type == "mur_deplace" }
        assertEquals(1, deplaces.size)
        assertEquals("m1", deplaces[0].description.substringAfter("Mur ").substringBefore(" "))
        assertEquals(10.0, deplaces[0].ecartCm, 0.5)
        assertTrue(deplaces[0].significative)
        assertTrue(deplaces[0].description.contains("déplacé"))
    }

    @Test
    fun comparer_ecart_sous_l_incertitude_combinee_non_significatif() {
        val ancien = pieceRect()
        val nouveau = pieceRect()
        nouveau.murs[0] = Wall("m1", Pt(0.0, -0.10), Pt(4.0, -0.10))
        // Incertitude combinée = hypot(0.10, 0.10) = 0.1414 m = 14,14 cm > 10 cm.
        val diff = Comparateur.comparer(ancien, nouveau, 0.10, 0.10)
        assertEquals(1, diff.size)
        assertFalse(diff[0].significative)
        // À l'inverse, une incertitude combinée de 1,41 cm rend 10 cm significatif.
        val diff2 = Comparateur.comparer(ancien, nouveau, 0.01, 0.01)
        assertEquals(1, diff2.size)
        assertTrue(diff2[0].significative)
    }

    @Test
    fun comparer_mur_ajoute_et_mur_supprime() {
        val ancien = pieceRect()
        val avecAjout = pieceRect()
        avecAjout.murs.add(Wall("m5", Pt(1.0, 1.0), Pt(1.0, 1.4)))
        val diffAjout = Comparateur.comparer(ancien, avecAjout, 0.01, 0.01)
        val ajoutes = diffAjout.filter { it.type == "mur_ajoute" }
        assertEquals(1, ajoutes.size)
        assertEquals("m5", ajoutes[0].description.substringAfter("Mur ").substringBefore(" "))
        assertEquals(0, diffAjout.count { it.type == "mur_supprime" })
        assertEquals(0, diffAjout.count { it.type == "mur_deplace" })

        val sansMur = pieceRect()
        sansMur.murs.removeAt(2)
        val diffSuppr = Comparateur.comparer(ancien, sansMur, 0.01, 0.01)
        val supprimes = diffSuppr.filter { it.type == "mur_supprime" }
        assertEquals(1, supprimes.size)
        assertTrue(supprimes[0].description.contains("m3"))
    }

    @Test
    fun comparer_ouvertures_ajoutee_supprimee_redimensionnee() {
        val ancien = pieceRect()
        ancien.ouvertures.add(Opening("o1", "m1", "porte", 1.0, 0.83, 2.04))
        ancien.ouvertures.add(Opening("o2", "m2", "fenetre", 1.0, 1.20, 1.35))

        // Même pièce avec les mêmes ouvertures : rien.
        val identique = pieceRect()
        identique.ouvertures.add(Opening("o1", "m1", "porte", 1.0, 0.83, 2.04))
        identique.ouvertures.add(Opening("o2", "m2", "fenetre", 1.0, 1.20, 1.35))
        assertTrue(Comparateur.comparer(ancien, identique, 0.01, 0.01).isEmpty())

        // Redimensionnement de 7 cm de largeur sur o1 + suppression de o2 + ajout de o3.
        val nouveau = pieceRect()
        nouveau.ouvertures.add(Opening("o1", "m1", "porte", 1.0, 0.90, 2.04))
        nouveau.ouvertures.add(Opening("o3", "m3", "baie", 0.5, 2.00, 2.15))
        val diff = Comparateur.comparer(ancien, nouveau, 0.01, 0.01)
        val redim = diff.filter { it.type == "ouverture_redimensionnee" }
        assertEquals(1, redim.size)
        assertEquals(7.0, redim[0].ecartCm, 1e-6)
        assertTrue(redim[0].significative)
        assertEquals(1, diff.count { it.type == "ouverture_supprimee" })
        assertEquals(1, diff.count { it.type == "ouverture_ajoutee" })
        // Aucun mur ne doit être signalé.
        assertEquals(0, diff.count { it.type.startsWith("mur_") })
    }

    @Test
    fun recalage_ouvertures_uniquement() {
        val ancien = pieceRect()
        ancien.ouvertures.add(Opening("o1", "m1", "porte", 1.0, 0.83, 2.04))
        val nouveau = pieceRect()
        nouveau.ouvertures.add(Opening("o1", "m1", "porte", 1.0, 0.79, 2.04))
        val calage = Comparateur.Calage(0.0, 0.0, 0.0)
        val diff = Comparateur.recalerOuvertures(ancien, nouveau, calage)
        assertEquals(1, diff.size)
        assertEquals("ouverture_redimensionnee", diff[0].type)
        assertEquals(4.0, diff[0].ecartCm, 1e-6)
        assertTrue(diff[0].significative)

        val nouveau2 = pieceRect()
        nouveau2.ouvertures.add(Opening("o1", "m1", "porte", 1.0, 0.88, 2.04))
        val diff2 = Comparateur.recalerOuvertures(ancien, nouveau2, calage)
        assertEquals(1, diff2.size)
        assertEquals(5.0, diff2[0].ecartCm, 1e-6)
        assertTrue(diff2[0].significative)
    }

    @Test
    fun appliquer_rotation_90_degres_verifiee() {
        val murs = listOf(Wall("m1", Pt(0.0, 0.0), Pt(1.0, 0.0)))
        val calage = Comparateur.Calage(90.0, 2.0, 3.0)
        val r = Comparateur.appliquer(murs, calage)
        // (1,0) -> (0,1) puis translation (2,3) = (2,4).
        assertEquals(2.0, r[0].debut.x, 1e-9)
        assertEquals(3.0, r[0].debut.y, 1e-9)
        assertEquals(2.0, r[0].fin.x, 1e-9)
        assertEquals(4.0, r[0].fin.y, 1e-9)
        assertEquals("m1", r[0].id)
    }

    @Test
    fun recalage_entrees_vides_sans_exception() {
        val c = Comparateur.recaler(emptyList(), emptyList())
        assertEquals(0.0, c.rotationDeg, 0.0)
        val p = pieceRect()
        val diff = Comparateur.comparer(Piece("vide", "Vide"), p, 0.0, 0.0)
        assertTrue(diff.any { it.type == "mur_ajoute" })
        val r = Comparateur.recalerOuvertures(Piece("a", "A"), Piece("b", "B"), c)
        assertTrue(r.isEmpty())
    }
}
