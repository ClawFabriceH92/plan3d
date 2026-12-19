package fr.fh.plan3d.scalecheck

import fr.fh.plan3d.model.V3
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Contrôle d'échelle par une feuille A4 (EF-130 à EF-134).
 *
 * Une feuille A4 mesure 210 mm sur 297 mm ; sa diagonale vaut hypot(0,210 ; 0,297).
 * Les écarts sont exprimés en pourcentage positif.
 */
object ScaleCheck {

    const val A4_COURT_M = 0.210
    const val A4_LONG_M = 0.297

    /** Diagonale d'une feuille A4, calculée à partir des deux côtés. */
    val A4_DIAG_M: Double = hypot(A4_COURT_M, A4_LONG_M)

    /**
     * Résultat d'un contrôle d'échelle.
     *
     * @property ecartPct écart relatif maximal en pourcentage
     * @property statut "correct", "approximatif" ou "mauvais"
     * @property cotesM cotes mesurées (m)
     * @property theoriqueM cotes théoriques correspondantes (m)
     * @property message message affiché en français
     */
    data class Resultat(
        val ecartPct: Double,
        val statut: String,
        val cotesM: List<Double>,
        val theoriqueM: List<Double>,
        val message: String
    )

    /** Statut selon l'écart : <= 1 % correct, <= 3 % approximatif, sinon mauvais. */
    fun statut(ecartPct: Double): String {
        if (!ecartPct.isFinite()) return "mauvais"
        val e = abs(ecartPct)
        return when {
            e <= 1.0 -> "correct"
            e <= 3.0 -> "approximatif"
            else -> "mauvais"
        }
    }

    private fun messagePour(statut: String): String = when (statut) {
        "correct" -> "Échelle correcte"
        "approximatif" -> "Échelle approximative"
        else -> "Le téléphone mesure mal ici"
    }

    private fun resultat(ecartPct: Double, cotes: List<Double>, theoriques: List<Double>): Resultat {
        val s = statut(ecartPct)
        return Resultat(
            ecartPct = ecartPct,
            statut = s,
            cotesM = cotes,
            theoriqueM = theoriques,
            message = messagePour(s)
        )
    }

    /**
     * Contrôle à partir des 4 coins de la feuille A4, donnés dans l'ordre du tour du
     * quadrilatère (0-1-2-3). On mesure les 4 côtés et les 2 diagonales en 3D :
     *  - côté 0-1 comparé à 0,210 m, côté 1-2 à 0,297 m, côté 2-3 à 0,210 m, côté 3-0 à 0,297 m ;
     *  - diagonales 0-2 et 1-3 comparées à [A4_DIAG_M].
     * L'écart retenu est l'écart relatif MAXIMAL parmi les 6 mesures (le plus défavorable,
     * pour ne pas masquer un coin mal cliqué). Retourne un résultat « mauvais » sans
     * exception si la liste ne contient pas exactement 4 coins.
     */
    fun depuisQuad(coins: List<V3>): Resultat {
        if (coins.size != 4) {
            return Resultat(
                ecartPct = 100.0,
                statut = "mauvais",
                cotesM = emptyList(),
                theoriqueM = emptyList(),
                message = "Quatre coins sont nécessaires pour mesurer la feuille A4."
            )
        }
        val cotes = listOf(
            distance(coins[0], coins[1]),
            distance(coins[1], coins[2]),
            distance(coins[2], coins[3]),
            distance(coins[3], coins[0]),
            distance(coins[0], coins[2]),
            distance(coins[1], coins[3])
        )
        val theoriques = listOf(
            A4_COURT_M,
            A4_LONG_M,
            A4_COURT_M,
            A4_LONG_M,
            A4_DIAG_M,
            A4_DIAG_M
        )

        var ecartMax = 0.0
        for (i in cotes.indices) {
            val theorique = theoriques[i]
            if (theorique <= 0.0) continue
            val e = abs(cotes[i] - theorique) / theorique * 100.0
            if (!e.isFinite()) return resultat(100.0, cotes, theoriques)
            if (e > ecartMax) ecartMax = e
        }
        return resultat(ecartMax, cotes, theoriques)
    }

    /**
     * Contrôle à partir d'une cote mesurée et de sa référence (EF-133) :
     * écart relatif en pourcentage, en valeur absolue.
     */
    fun depuisCoteMesuree(mesureM: Double, referenceM: Double): Resultat {
        if (!mesureM.isFinite() || !referenceM.isFinite() || referenceM <= 0.0) {
            return Resultat(
                ecartPct = 100.0,
                statut = "mauvais",
                cotesM = listOf(mesureM),
                theoriqueM = listOf(referenceM),
                message = "Référence invalide."
            )
        }
        val ecart = abs(mesureM - referenceM) / referenceM * 100.0
        return resultat(ecart, listOf(mesureM), listOf(referenceM))
    }

    private fun distance(a: V3, b: V3): Double {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
    }
}
