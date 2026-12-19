package fr.fh.plan3d.guidance

import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.V3
import fr.fh.plan3d.model.Wall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectionTest {

    // Caméra à l'origine regardant vers -Z (convention OpenGL).
    private val pose = CamPose(
        position = V3(0.0, 0.0, 0.0),
        forward = V3(0.0, 0.0, -1.0),
        up = V3(0.0, 1.0, 0.0),
        right = V3(1.0, 0.0, 0.0)
    )

    @Test
    fun position_et_visee_correctes() {
        val d = DirectionCalcul.direction(pose, V3(0.0, 0.0, 0.0), V3(0.0, 0.0, -2.0))
        assertEquals("POSITION_OK", d.code)
        assertEquals("Position correcte", d.texte)
    }

    @Test
    fun avancer_et_reculer() {
        val av = DirectionCalcul.direction(pose, V3(0.0, 0.0, -3.0), V3(0.0, 0.0, -3.5))
        assertEquals("Avancez", av.texte)
        assertEquals("AVANCEZ", av.code)
        assertEquals(3.0, av.distanceM, 1e-9)

        val rec = DirectionCalcul.direction(pose, V3(0.0, 0.0, 1.0), V3(0.0, 0.0, -2.0))
        assertEquals("Reculez", rec.texte)
        assertEquals("RECULEZ", rec.code)
    }

    @Test
    fun decalage_lateral_gauche_droite() {
        // Cible devant (angle < 120°) mais position recommandée à droite de la caméra.
        val droite = DirectionCalcul.direction(pose, V3(1.0, 0.0, -0.2), V3(0.0, 0.0, -2.0))
        assertEquals("Décalez-vous à droite", droite.texte)
        assertEquals("DECALEZ_DROITE", droite.code)

        val gauche = DirectionCalcul.direction(pose, V3(-1.0, 0.0, -0.2), V3(0.0, 0.0, -2.0))
        assertEquals("Décalez-vous à gauche", gauche.texte)
        assertEquals("DECALEZ_GAUCHE", gauche.code)
    }

    @Test
    fun rotation_lacet_gauche_droite() {
        val d = DirectionCalcul.direction(pose, V3(0.0, 0.0, 0.0), V3(2.0, 0.0, -2.0))
        assertEquals("Tournez à droite", d.texte)
        assertEquals("TOURNEZ_DROITE", d.code)
        assertEquals(45.0, d.rotationDeg, 1e-9)

        val g = DirectionCalcul.direction(pose, V3(0.0, 0.0, 0.0), V3(-2.0, 0.0, -2.0))
        assertEquals("Tournez à gauche", g.texte)
        assertEquals("TOURNEZ_GAUCHE", g.code)
        assertEquals(-45.0, g.rotationDeg, 1e-9)
    }

    @Test
    fun rotation_tangage_haut_bas() {
        val h = DirectionCalcul.direction(pose, V3(0.0, 0.0, 0.0), V3(0.0, 2.0, -2.0))
        assertEquals("Visez plus haut", h.texte)
        assertEquals("VISEZ_HAUT", h.code)
        assertEquals(45.0, h.rotationDeg, 1e-9)

        val b = DirectionCalcul.direction(pose, V3(0.0, 0.0, 0.0), V3(0.0, -2.0, -2.0))
        assertEquals("Visez plus bas", b.texte)
        assertEquals("VISEZ_BAS", b.code)
        assertEquals(-45.0, b.rotationDeg, 1e-9)
    }

    @Test
    fun cible_derriere_retournez_vous() {
        val d = DirectionCalcul.direction(pose, V3(0.0, 0.0, 2.0), V3(0.0, 0.0, 2.0))
        assertEquals("Retournez-vous", d.texte)
        assertEquals("RETOURNEZ_VOUS", d.code)
        assertEquals(180.0, d.rotationDeg, 1e-9)
    }

    @Test
    fun seuils_de_15_degres_et_de_30cm_respectes() {
        // 10° de lacet : sous le seuil, pas de consigne de rotation.
        val cible = V3(2.0 * kotlin.math.tan(Math.toRadians(10.0)), 0.0, -2.0)
        val d = DirectionCalcul.direction(pose, V3(0.0, 0.0, 0.0), cible)
        assertEquals("POSITION_OK", d.code)
        // 20° de lacet : au-dessus du seuil.
        val cible20 = V3(2.0 * kotlin.math.tan(Math.toRadians(20.0)), 0.0, -2.0)
        val d20 = DirectionCalcul.direction(pose, V3(0.0, 0.0, 0.0), cible20)
        assertEquals("TOURNEZ_DROITE", d20.code)
        // Déplacement de 0,2 m : sous le seuil de translation.
        val dTrans = DirectionCalcul.direction(pose, V3(0.0, 0.0, -0.2), V3(0.0, 0.0, -0.2))
        assertEquals("POSITION_OK", dTrans.code)
    }

    @Test
    fun position_recommandee_sur_la_normale_par_defaut() {
        val mur = Wall("m1", Pt(0.0, 0.0), Pt(4.0, 0.0))
        // Normale du mur horizontal vers +Y : point à 2 m devant.
        val p = DirectionCalcul.positionRecommandee(mur, Pt(2.0, 0.0))
        assertEquals(2.0, p.x, 1e-9)
        assertEquals(2.0, p.y, 1e-9)

        // Côté utilisateur imposé : sous le mur.
        val pBas = DirectionCalcul.positionRecommandee(mur, Pt(2.0, 0.0), 2.0, Pt(2.0, -1.0))
        assertEquals(2.0, pBas.x, 1e-9)
        assertEquals(-2.0, pBas.y, 1e-9)

        // Côté utilisateur du côté positif : normale par défaut.
        val pHaut = DirectionCalcul.positionRecommandee(mur, Pt(2.0, 0.0), 2.0, Pt(2.0, 1.0))
        assertEquals(2.0, pHaut.y, 1e-9)
    }

    @Test
    fun position_recommandee_distance_bornee_et_projection() {
        val mur = Wall("m1", Pt(0.0, 0.0), Pt(4.0, 0.0))
        // distance 5 m bornée à 3 m.
        val p5 = DirectionCalcul.positionRecommandee(mur, Pt(1.0, 0.0), 5.0)
        assertEquals(3.0, p5.y, 1e-9)
        // distance 0,5 m relevée à 1,5 m.
        val p05 = DirectionCalcul.positionRecommandee(mur, Pt(1.0, 0.0), 0.5)
        assertEquals(1.5, p05.y, 1e-9)
        // Cible au-delà du segment : projection bornée à l'extrémité (4,0).
        val pExt = DirectionCalcul.positionRecommandee(mur, Pt(10.0, 0.0), 2.0)
        assertEquals(4.0, pExt.x, 1e-9)
        assertEquals(2.0, pExt.y, 1e-9)
        // Cible avant le début du segment : projection bornée à (0,0).
        val pDeb = DirectionCalcul.positionRecommandee(mur, Pt(-3.0, 0.0), 2.0)
        assertEquals(0.0, pDeb.x, 1e-9)
        assertEquals(2.0, pDeb.y, 1e-9)
    }

    @Test
    fun position_recommandee_mur_vertical() {
        val mur = Wall("m1", Pt(0.0, 0.0), Pt(0.0, 3.0))
        // Normale gauche = (-1, 0) : point à 2 m du côté négatif en X.
        val p = DirectionCalcul.positionRecommandee(mur, Pt(0.0, 1.5), 2.0)
        assertEquals(-2.0, p.x, 1e-9)
        assertEquals(1.5, p.y, 1e-9)
        // Utilisateur à droite du mur : on passe du côté +X.
        val pd = DirectionCalcul.positionRecommandee(mur, Pt(0.0, 1.5), 2.0, Pt(1.0, 1.5))
        assertEquals(2.0, pd.x, 1e-9)
        assertEquals(1.5, pd.y, 1e-9)
    }

    @Test
    fun direction_avec_camera_tournee_vers_l_est() {
        // Caméra regardant vers -X : forward=(-1,0,0), right=(0,0,-1), up=(0,1,0).
        val poseEst = CamPose(V3(0.0, 0.0, 0.0), V3(-1.0, 0.0, 0.0), V3(0.0, 1.0, 0.0), V3(0.0, 0.0, -1.0))
        val d = DirectionCalcul.direction(poseEst, V3(0.0, 0.0, 0.0), V3(-2.0, 0.0, 0.0))
        assertEquals("POSITION_OK", d.code)
        // Position recommandée vers -Z (à droite de la caméra qui regarde -X).
        val droite = DirectionCalcul.direction(poseEst, V3(0.0, 0.0, -1.0), V3(-2.0, 0.0, 0.0))
        assertTrue(droite.texte == "Décalez-vous à droite")
    }
}
