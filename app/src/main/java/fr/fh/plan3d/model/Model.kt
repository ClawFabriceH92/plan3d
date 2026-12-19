package fr.fh.plan3d.model

import kotlin.math.hypot

/** Point 2D en mètres (repère de la pièce, X vers la droite du plan, Y vers le haut du plan). */
data class Pt(val x: Double, val y: Double)

/** Point 3D en mètres, repère ARCore (OpenGL : -Z devant, +X droite, +Y haut). */
data class V3(val x: Double, val y: Double, val z: Double)

/** Correction automatique ou manuelle tracée (EF-65). */
data class Correction(
    val type: String,
    val avant: Double,
    val apres: Double,
    val appliquee: Boolean = true,
    val description: String = ""
)

/** Mur du plan 2D : segment orienté, dans l'ordre du contour de la pièce. */
data class Wall(
    val id: String,
    val debut: Pt,
    val fin: Pt,
    val statut: String = "mesure", // mesure | extrapole | laser | manuel
    val epaisseurM: Double = 0.10,
    val incertitudeM: Double = 0.0,
    val corrections: List<Correction> = emptyList()
) {
    fun longueur(): Double = hypot(fin.x - debut.x, fin.y - debut.y)
    fun angleDeg(): Double = Math.toDegrees(kotlin.math.atan2(fin.y - debut.y, fin.x - debut.x))
    fun vecteur(): Pt = Pt(fin.x - debut.x, fin.y - debut.y)
    fun normale(): Pt {
        val v = vecteur()
        val n = hypot(v.x, v.y)
        if (n < 1e-9) return Pt(0.0, 0.0)
        return Pt(-v.y / n, v.x / n)
    }
    /** Point à la distance [d] du début du mur (mètres). */
    fun pointA(d: Double): Pt {
        val l = longueur()
        if (l < 1e-9) return debut
        val t = d / l
        return Pt(debut.x + (fin.x - debut.x) * t, debut.y + (fin.y - debut.y) * t)
    }
}

/** Ouverture (porte, fenêtre, baie, ouverture générique) portée par un mur. */
data class Opening(
    val id: String,
    val murId: String,
    val type: String, // porte | fenetre | baie | ouverture
    val positionM: Double,
    val largeurM: Double,
    val hauteurM: Double,
    val allegeM: Double = 0.0,
    val sensOuverture: String = "interieur_gauche"
)

/** Point d'intérêt épinglé (prise, interrupteur, radiateur, défaut…). */
data class Poi(
    val id: String,
    val type: String,
    val x: Double,
    val y: Double,
    val hauteurM: Double,
    val murId: String? = null,
    val note: String = "",
    val photo: String? = null,
    val statut: String = "valide", // valide | propose
    val date: String = ""
)

/** Orientation du plan par rapport au nord (EF-115 à EF-120). */
data class NordInfo(
    val reference: String = "magnetique", // magnetique | geographique
    val angleAxeXDeg: Double = 0.0,
    val dispersionDeg: Double = 0.0,
    val mesuresValides: Int = 0,
    val statut: String = "indisponible", // fiable | approximatif | indisponible
    val declinaisonDeg: Double? = null
)

/** Score de qualité sur 100 (EF-100). */
data class Score(
    val total: Int,
    val tronconsValidesPct: Int,
    val anglesValidesPct: Int,
    val confianceMoyennePct: Int = 0,
    val ecartBouclageCm: Double = 0.0,
    val partExtrapolePct: Int = 0
) {
    fun libelle(): String = when {
        total >= 85 -> "Excellent"
        total >= 70 -> "Bon"
        total >= 50 -> "À compléter"
        else -> "Insuffisant"
    }
}

/** Résultat du contrôle d'échelle A4 (EF-130 à EF-134). */
data class ScaleCheck(
    val ecartPct: Double,
    val methode: String = "a4",
    val statut: String = "", // correct | approximatif | mauvais
    val cotesM: List<Double> = emptyList(),
    val theoriqueM: List<Double> = emptyList()
)

/** Pièce relevée : contour (murs), ouvertures, points d'intérêt, métadonnées. */
data class Piece(
    val id: String,
    var nom: String,
    var type: String = "autre",
    var hauteurM: Double = 2.50,
    var date: String = "",
    var telephone: String = "",
    var score: Score? = null,
    var nord: NordInfo? = null,
    var echelle: ScaleCheck? = null,
    var solPentePct: Double = 0.0,
    val murs: MutableList<Wall> = mutableListOf(),
    val ouvertures: MutableList<Opening> = mutableListOf(),
    val pointsInteret: MutableList<Poi> = mutableListOf(),
    val corrections: MutableList<Correction> = mutableListOf(),
    val transformNiveau: List<Double> = listOf(
        1.0, 0.0, 0.0, 0.0,
        0.0, 1.0, 0.0, 0.0,
        0.0, 0.0, 1.0, 0.0,
        0.0, 0.0, 0.0, 1.0
    ),
    val fichiers: MutableMap<String, String> = mutableMapOf()
) {
    fun surfaceM2(): Double = surface(this.murs)
    fun perimetreM(): Double = perimetre(this.murs)
    fun mur(id: String?): Wall? = if (id == null) null else murs.firstOrNull { it.id == id }

    companion object {
        /** Surface du polygone (formule du lacet, valeur absolue). */
        fun surface(murs: List<Wall>): Double {
            if (murs.size < 3) return 0.0
            var s = 0.0
            for (m in murs) {
                s += m.debut.x * m.fin.y - m.fin.x * m.debut.y
            }
            return kotlin.math.abs(s) / 2.0
        }

        fun perimetre(murs: List<Wall>): Double = murs.sumOf { it.longueur() }

        /** Vrai si le polygone est fermé (fin du dernier mur = début du premier). */
        fun ferme(murs: List<Wall>, toleranceM: Double = 0.001): Boolean {
            if (murs.isEmpty()) return false
            val a = murs.last().fin
            val b = murs.first().debut
            return hypot(a.x - b.x, a.y - b.y) <= toleranceM
        }
    }
}

/** Niveau d'un logement (RDC, R+1…). */
data class Level(
    val id: String,
    var nom: String,
    var altitudeM: Double = 0.0,
    val pieces: MutableList<Piece> = mutableListOf()
)

/** Projet (logement, bâtiment). */
data class Project(
    val id: String,
    var nom: String,
    var creeLe: String = "",
    val niveaux: MutableList<Level> = mutableListOf()
)
