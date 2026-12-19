package fr.fh.plan3d.guidance

import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.V3
import fr.fh.plan3d.model.Wall
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** État d'un tronçon de mur sur la carte de couverture (EF-02). */
enum class EtatTroncon { NON_VU, PARTIEL, VALIDE }

/**
 * Tronçon de mur de 25 cm environ (le dernier tronçon d'un mur peut être plus court).
 *
 * @property debutM abscisse du début du tronçon le long du mur, depuis le début du mur (m)
 * @property finM abscisse de la fin du tronçon le long du mur (m)
 * @property etat état courant
 * @property observations nombre total d'observations enregistrées sur le tronçon
 * @property confianceMoyenne moyenne des confiances de toutes les observations
 * @property jonctionBas jonction sol-mur validée
 * @property jonctionHaut jonction mur-plafond validée
 */
data class Troncon(
    val murId: String,
    val index: Int,
    val debutM: Double,
    val finM: Double,
    val etat: EtatTroncon = EtatTroncon.NON_VU,
    val observations: Int = 0,
    val confianceMoyenne: Double = 0.0,
    val jonctionBas: Boolean = false,
    val jonctionHaut: Boolean = false
)

/**
 * Carte de couverture des murs (EF-01 à EF-05).
 *
 * Chaque mur est découpé en tronçons de [longueurTronconM] (25 cm par défaut).
 * Un tronçon est VALIDE lorsqu'il cumule au moins [observationsRequises] observations
 * fiables (confiance >= 0,5 et incidence < [incidenceMaxDeg]), provenant de positions
 * dont l'écart maximal atteint au moins [positionsMinDistinctesM] (30 cm), et que les
 * deux jonctions (bas et haut) sont validées. Il est PARTIEL s'il possède au moins une
 * observation fiable ou une confiance moyenne >= 0,5, sinon NON_VU.
 *
 * La carte est déterministe : les égalités de distance sont départagées par l'ordre
 * des murs puis l'index du tronçon.
 */
class CoverageMap(
    val murs: List<Wall>,
    val longueurTronconM: Double = 0.25,
    val observationsRequises: Int = 3,
    val positionsMinDistinctesM: Double = 0.30,
    val incidenceMaxDeg: Double = 60.0
) {

    companion object {
        /** Seuil de confiance par défaut d'une observation fiable. */
        const val CONFIANCE_MIN: Double = 0.5

        /** Longueur minimale validée de part et d'autre d'un angle (EF-04). */
        const val LONGUEUR_ANGLE_VALIDE_M: Double = 0.50
    }

    private data class Observation(
        val position: V3,
        val incidenceDeg: Double,
        val confiance: Double,
        val jonctionBas: Boolean,
        val jonctionHaut: Boolean
    )

    private fun estFiable(o: Observation): Boolean =
        o.confiance.isFinite() &&
            o.confiance >= CONFIANCE_MIN &&
            o.incidenceDeg.isFinite() &&
            o.incidenceDeg >= 0.0 &&
            o.incidenceDeg < incidenceMaxDeg

    private class TronconInterne(
        val murId: String,
        val index: Int,
        val debutM: Double,
        val finM: Double
    ) {
        val observations = mutableListOf<Observation>()
        var etat: EtatTroncon = EtatTroncon.NON_VU
        var jonctionBas: Boolean = false
        var jonctionHaut: Boolean = false

        val longueurM: Double get() = (finM - debutM).coerceAtLeast(0.0)
        val milieuM: Double get() = (debutM + finM) / 2.0
    }

    private val parMur: LinkedHashMap<String, MutableList<TronconInterne>> = LinkedHashMap()
    private val ordre: MutableList<TronconInterne> = mutableListOf()

    init {
        val pas = if (longueurTronconM > 1e-9) longueurTronconM else 0.25
        for (mur in murs) {
            val l = mur.longueur()
            if (l <= 1e-9) continue
            val nombre = max(1, ceil(l / pas - 1e-9).toInt())
            val liste = mutableListOf<TronconInterne>()
            for (i in 0 until nombre) {
                val debut = i * pas
                val fin = min((i + 1) * pas, l)
                val t = TronconInterne(mur.id, i, debut, fin)
                liste.add(t)
                ordre.add(t)
            }
            parMur[mur.id] = liste
        }
    }

    private fun tronconInterne(murId: String, index: Int): TronconInterne? {
        val liste = parMur[murId] ?: return null
        if (index < 0 || index >= liste.size) return null
        return liste[index]
    }

    private fun recalculerEtat(t: TronconInterne) {
        val total = t.observations.size
        if (total == 0) {
            t.etat = EtatTroncon.NON_VU
            return
        }
        val fiables = t.observations.filter { estFiable(it) }
        val moyenneConfiance = t.observations.sumOf { it.confiance } / total

        // Écart maximal entre deux positions d'observation fiables (30 cm requis).
        var ecartMax = 0.0
        for (i in fiables.indices) {
            for (j in i + 1 until fiables.size) {
                val a = fiables[i].position
                val b = fiables[j].position
                val d = hypot(hypot(a.x - b.x, a.y - b.y), a.z - b.z)
                if (d > ecartMax) ecartMax = d
            }
        }

        t.etat = when {
            fiables.size >= observationsRequises &&
                ecartMax >= positionsMinDistinctesM - 1e-9 &&
                t.jonctionBas && t.jonctionHaut -> EtatTroncon.VALIDE

            fiables.isNotEmpty() || moyenneConfiance >= CONFIANCE_MIN -> EtatTroncon.PARTIEL
            else -> EtatTroncon.NON_VU
        }
    }

    /** Copie publique du tronçon interne. */
    private fun versTroncon(t: TronconInterne): Troncon = Troncon(
        murId = t.murId,
        index = t.index,
        debutM = t.debutM,
        finM = t.finM,
        etat = t.etat,
        observations = t.observations.size,
        confianceMoyenne = if (t.observations.isEmpty()) 0.0
        else t.observations.sumOf { it.confiance } / t.observations.size,
        jonctionBas = t.jonctionBas,
        jonctionHaut = t.jonctionHaut
    )

    /** Liste ordonnée de tous les tronçons (murs dans l'ordre fourni, puis index croissant). */
    fun troncons(): List<Troncon> = ordre.map { versTroncon(it) }

    /**
     * Enregistre une observation d'un tronçon et retourne son nouvel état.
     * Si le mur ou l'index est inconnu, retourne NON_VU sans exception.
     */
    fun ajouterObservation(
        murId: String,
        indexTroncon: Int,
        position: V3,
        incidenceDeg: Double,
        confiance: Double,
        jonctionBas: Boolean = true,
        jonctionHaut: Boolean = true
    ): EtatTroncon {
        val t = tronconInterne(murId, indexTroncon) ?: return EtatTroncon.NON_VU
        val obs = Observation(position, incidenceDeg, confiance, jonctionBas, jonctionHaut)
        t.observations.add(obs)
        if (estFiable(obs)) {
            if (jonctionBas) t.jonctionBas = true
            if (jonctionHaut) t.jonctionHaut = true
        }
        recalculerEtat(t)
        return t.etat
    }

    /** État d'un tronçon, ou NON_VU si le mur ou l'index est inconnu. */
    fun etat(murId: String, indexTroncon: Int): EtatTroncon =
        tronconInterne(murId, indexTroncon)?.etat ?: EtatTroncon.NON_VU

    /** Progression globale entre 0,0 et 1,0 : part des tronçons validés. */
    fun progression(): Double {
        if (ordre.isEmpty()) return 0.0
        val valides = ordre.count { it.etat == EtatTroncon.VALIDE }
        return valides.toDouble() / ordre.size.toDouble()
    }

    /** Nombre de tronçons non vus. */
    fun tronconsNonVus(): Int = ordre.count { it.etat == EtatTroncon.NON_VU }

    /** Nombre de tronçons partiels. */
    fun tronconsPartiels(): Int = ordre.count { it.etat == EtatTroncon.PARTIEL }

    /** Met à jour les jonctions validées d'un tronçon (bas et haut). */
    fun marquerJonctions(murId: String, indexTroncon: Int, bas: Boolean, haut: Boolean) {
        val t = tronconInterne(murId, indexTroncon) ?: return
        t.jonctionBas = bas
        t.jonctionHaut = haut
        recalculerEtat(t)
    }

    /**
     * Angle situé à la fin du mur [indexMur], entre ce mur et le mur suivant
     * (index (indexMur + 1) modulo le nombre de murs). Il est validé lorsque les deux
     * murs adjacents sont validés sur au moins 50 cm continus de part et d'autre.
     */
    fun angleValide(indexMur: Int): Boolean {
        if (murs.size < 2) return false
        if (indexMur < 0 || indexMur >= murs.size) return false
        val i = indexMur
        val j = (indexMur + 1) % murs.size
        val mursListe = murs
        val coteFin = parMur[mursListe[i].id] ?: return false
        val coteDebut = parMur[mursListe[j].id] ?: return false

        // Côté fin du mur i : on remonte depuis le dernier tronçon.
        var longueurAvant = 0.0
        for (k in coteFin.indices.reversed()) {
            val t = coteFin[k]
            if (t.etat == EtatTroncon.VALIDE) longueurAvant += t.longueurM else break
        }
        // Côté début du mur j : on descend depuis le premier tronçon.
        var longueurApres = 0.0
        for (k in coteDebut.indices) {
            val t = coteDebut[k]
            if (t.etat == EtatTroncon.VALIDE) longueurApres += t.longueurM else break
        }
        return longueurAvant >= LONGUEUR_ANGLE_VALIDE_M - 1e-9 &&
            longueurApres >= LONGUEUR_ANGLE_VALIDE_M - 1e-9
    }

    /** Pourcentage d'angles validés (0,0 à 100,0). */
    fun anglesValidesPct(): Double {
        if (murs.isEmpty()) return 0.0
        val n = murs.size
        var c = 0
        for (i in 0 until n) if (angleValide(i)) c++
        return c.toDouble() * 100.0 / n.toDouble()
    }

    /**
     * Prochain tronçon à filmer : le tronçon non validé dont le milieu du segment est
     * le plus proche de [position] (distance horizontale, le plan de la pièce étant
     * assimilé au plan X/Z du repère ARCore : Pt(x, y) -> V3(x, 0, y)).
     * Retourne null si tous les tronçons sont validés.
     */
    fun prochainTroncon(position: V3): Troncon? {
        var meilleur: TronconInterne? = null
        var meilleureDistance = Double.MAX_VALUE
        val murParId = murs.associateBy { it.id }
        for (t in ordre) {
            if (t.etat == EtatTroncon.VALIDE) continue
            val mur = murParId[t.murId] ?: continue
            val p: Pt = mur.pointA(t.milieuM)
            val d = hypot(position.x - p.x, position.z - p.y)
            if (d < meilleureDistance) {
                meilleureDistance = d
                meilleur = t
            }
        }
        return meilleur?.let { versTroncon(it) }
    }

    /**
     * Surlignage pour l'affichage : index global (ordre de [troncons]) -> état.
     */
    fun surlignes(): Map<Int, EtatTroncon> {
        val res = LinkedHashMap<Int, EtatTroncon>()
        for (i in ordre.indices) res[i] = ordre[i].etat
        return res
    }
}
