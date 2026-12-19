package fr.fh.plan3d.ui

import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Score
import kotlin.math.min

/** Calcul du score de qualité sur 100 (EF-100) à partir des signaux disponibles. */
object Evaluation {

    fun calculer(
        piece: Piece,
        tronconsValidesPct: Double = 100.0,
        confiancePct: Double = 80.0,
        ecartBouclageCm: Double = 0.0
    ): Score {
        if (piece.murs.size < 3) return Score(0, 0, 0, confiancePct.toInt(), ecartBouclageCm, 0)
        val anglesValides = anglesValidesPct(piece)
        val partExtrapole = if (piece.murs.isEmpty()) 0.0 else
            piece.murs.count { it.statut == "extrapole" } * 100.0 / piece.murs.size
        val noteBouclage = (100.0 - min(100.0, ecartBouclageCm * 10.0)).coerceAtLeast(0.0)
        val total = (0.40 * tronconsValidesPct + 0.20 * anglesValides + 0.15 * confiancePct +
            0.15 * noteBouclage - 0.10 * partExtrapole).coerceIn(0.0, 100.0)
        return Score(
            total = Math.round(total).toInt(),
            tronconsValidesPct = Math.round(tronconsValidesPct).toInt(),
            anglesValidesPct = Math.round(anglesValides).toInt(),
            confianceMoyennePct = Math.round(confiancePct).toInt(),
            ecartBouclageCm = ecartBouclageCm,
            partExtrapolePct = Math.round(partExtrapole).toInt()
        )
    }

    /** Part des angles du contour comprises entre 88 et 92 degrés (pièce orthogonale). */
    fun anglesValidesPct(piece: Piece): Double {
        if (piece.murs.size < 3) return 0.0
        var valides = 0
        val n = piece.murs.size
        for (i in 0 until n) {
            val precedent = piece.murs[(i - 1 + n) % n]
            val courant = piece.murs[i]
            val v1 = precedent.vecteur()
            val v2 = courant.vecteur()
            val n1 = Math.hypot(v1.x, v1.y)
            val n2 = Math.hypot(v2.x, v2.y)
            if (n1 < 1e-9 || n2 < 1e-9) continue
            val cosA = ((v1.x * v2.x + v1.y * v2.y) / (n1 * n2)).coerceIn(-1.0, 1.0)
            val angleExterne = Math.toDegrees(Math.acos(cosA))
            if (angleExterne in 87.0..93.0) valides++
        }
        return valides * 100.0 / n
    }
}
