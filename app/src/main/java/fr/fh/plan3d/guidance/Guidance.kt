package fr.fh.plan3d.guidance

/**
 * Message de guidage affiché à l'écran et éventuellement lu par la synthèse vocale.
 *
 * @property code code stable du catalogue (G-01 à G-23)
 * @property texte texte affiché à l'écran (français, vouvoiement, une seule action)
 * @property voix texte lu par la synthèse vocale (chaîne vide si le message est muet)
 * @property priorite numéro de priorité du cahier des charges : plus le numéro est petit,
 *           plus le message est prioritaire (1 = suivi, 6 = tout validé)
 * @property icone nom de l'icône à afficher
 * @property son signal sonore associé, ou null (aucun son, aucune vibration)
 */
data class GuidanceMessage(
    val code: String,
    val texte: String,
    val voix: String,
    val priorite: Int,
    val icone: String,
    val son: String? = null
)

/**
 * Catalogue exact des messages de guidage (cahier des charges §5.3 et §9).
 * Les codes G-04, G-05 et G-07, absents du tableau §9, reprennent les textes du §5.3.
 * G-22 est volontairement muet (voix vide, aucun son) : c'est un message discret.
 */
object GuidanceCatalogue {

    val tous: List<GuidanceMessage> = listOf(
        GuidanceMessage(
            code = "G-01",
            texte = "Plus lentement",
            voix = "Plus lentement, revenez doucement.",
            priorite = 1,
            icone = "Tortue",
            son = "Son grave"
        ),
        GuidanceMessage(
            code = "G-02",
            texte = "Pas assez de lumière",
            voix = "Allumez la lumière.",
            priorite = 1,
            icone = "Ampoule"
        ),
        GuidanceMessage(
            code = "G-03",
            texte = "Visez une zone avec des détails",
            voix = "Visez un angle ou un objet.",
            priorite = 1,
            icone = "Œil barré"
        ),
        GuidanceMessage(
            code = "G-04",
            texte = "La caméra est utilisée par une autre application.",
            voix = "La caméra est utilisée par une autre application.",
            priorite = 1,
            icone = "Caméra barrée"
        ),
        GuidanceMessage(
            code = "G-05",
            texte = "Problème technique. Le scan va redémarrer depuis la dernière étape sauvegardée.",
            voix = "Problème technique. Le scan va redémarrer depuis la dernière étape sauvegardée.",
            priorite = 1,
            icone = "Avertissement"
        ),
        GuidanceMessage(
            code = "G-06",
            texte = "Plus lentement",
            voix = "Plus lentement.",
            priorite = 2,
            icone = "Tortue",
            son = "Son grave"
        ),
        GuidanceMessage(
            code = "G-07",
            texte = "Le téléphone chauffe : pause de 30 secondes recommandée.",
            voix = "Le téléphone chauffe. Pause de 30 secondes recommandée.",
            priorite = 2,
            icone = "Thermomètre"
        ),
        GuidanceMessage(
            code = "G-08",
            texte = "Reculez d'un pas",
            voix = "Reculez.",
            priorite = 3,
            icone = "Flèche bas"
        ),
        GuidanceMessage(
            code = "G-09",
            texte = "Mur trop uniforme : filmez-le en biais avec l'angle",
            voix = "Filmez ce mur en biais.",
            priorite = 3,
            icone = "Mur + flèche oblique"
        ),
        GuidanceMessage(
            code = "G-10",
            texte = "Avancez vers le mur",
            voix = "Avancez.",
            priorite = 3,
            icone = "Flèche haut"
        ),
        GuidanceMessage(
            code = "G-11",
            texte = "Placez-vous plus en face",
            voix = "Mettez-vous face au mur.",
            priorite = 3,
            icone = "Flèche latérale"
        ),
        GuidanceMessage(
            code = "G-12",
            texte = "Décalez-vous d'un pas sur le côté",
            voix = "Faites un pas de côté.",
            priorite = 3,
            icone = "Pas latéral"
        ),
        GuidanceMessage(
            code = "G-13",
            texte = "Filmez la partie à gauche / à droite",
            voix = "À gauche / À droite",
            priorite = 4,
            icone = "Flèche"
        ),
        GuidanceMessage(
            code = "G-14",
            texte = "Visez plus bas, jusqu'au sol",
            voix = "Plus bas.",
            priorite = 4,
            icone = "Flèche bas"
        ),
        GuidanceMessage(
            code = "G-15",
            texte = "Visez plus haut, jusqu'au plafond",
            voix = "Plus haut.",
            priorite = 4,
            icone = "Flèche haut"
        ),
        GuidanceMessage(
            code = "G-16",
            texte = "Filmez cet angle",
            voix = "Filmez l'angle.",
            priorite = 4,
            icone = "Angle"
        ),
        GuidanceMessage(
            code = "G-17",
            texte = "Mur caché : passez derrière ou visez par-dessus",
            voix = "Passez derrière le meuble.",
            priorite = 4,
            icone = "Meuble"
        ),
        GuidanceMessage(
            code = "G-18",
            texte = "Filmez la porte de face",
            voix = "Filmez la porte.",
            priorite = 4,
            icone = "Porte"
        ),
        GuidanceMessage(
            code = "G-19",
            texte = "Revenez au point de départ",
            voix = "Revenez au départ.",
            priorite = 5,
            icone = "Cible"
        ),
        GuidanceMessage(
            code = "G-20",
            texte = "Visez le plafond en faisant le tour",
            voix = "Le plafond, pour finir.",
            priorite = 5,
            icone = "Plafond"
        ),
        GuidanceMessage(
            code = "G-21",
            texte = "Scan complet !",
            voix = "C'est terminé.",
            priorite = 6,
            icone = "Coche",
            son = "Son aigu double"
        ),
        GuidanceMessage(
            code = "G-22",
            texte = "Boussole perturbée ici : le nord sera mesuré à un autre endroit de la pièce",
            voix = "",
            priorite = 5,
            icone = "Boussole barrée"
        ),
        GuidanceMessage(
            code = "G-23",
            texte = "Relevez le téléphone vers les murs",
            voix = "Relevez le téléphone.",
            priorite = 4,
            icone = "Téléphone incliné"
        )
    )

    private val parCodeMap: Map<String, GuidanceMessage> = tous.associateBy { it.code }

    /** Retourne le message du catalogue pour [code], ou null si le code est inconnu. */
    fun parCode(code: String): GuidanceMessage? = parCodeMap[code]
}

/**
 * Instantané des signaux du moteur de guidage, calculé à chaque image traitée (§5.1).
 * Tous les champs ont une valeur par défaut neutre (aucun problème) pour faciliter les tests.
 */
data class GuidanceSignals(
    val suiviOk: Boolean = true,
    /** EXCESSIVE_MOTION | INSUFFICIENT_LIGHT | INSUFFICIENT_FEATURES | CAMERA_UNAVAILABLE | BAD_STATE | null */
    val raisonEchec: String? = null,
    val vitesseAngulaireDegS: Double = 0.0,
    val vitesseLineaireMS: Double = 0.0,
    val dureeVitesseS: Double = 0.0,
    val choc: Boolean = false,
    /** 0 aucun, 1 léger, 2 modéré, 3 sévère, 4 critique (PowerManager THERMAL_STATUS_*). */
    val thermique: Int = 0,
    val distanceMedianeM: Double = 2.0,
    val tauxFiablesPct: Double = 100.0,
    val incidenceDeg: Double = 0.0,
    val deplacement3S: Double = 1.0,
    val profondeurFiable: Boolean = true,
    val inclinaisonSousHorizonDeg: Double = 0.0,
    val dureeInclinaisonS: Double = 0.0,
    val nordImpossible: Boolean = false,
    /** Distance de la cible visée (pour G-09 : moins de 5 m). */
    val cibleDistanteM: Double = 2.0,
    val tronconsCiblesNonVus: Int = 0,
    val tronconsCiblesPartiels: Int = 0,
    /** "gauche" ou "droite" pour le texte de G-13. */
    val coteCible: String? = null,
    val jonctionSolNonValidee: Boolean = false,
    val jonctionPlafondNonValidee: Boolean = false,
    val angleNonValide: Boolean = false,
    val zoneMasquee: Boolean = false,
    val ouvertureNonMesuree: Boolean = false,
    val tousMursValides: Boolean = false,
    val bouclageFait: Boolean = false,
    val plafondCouvert: Boolean = true,
    val toutValide: Boolean = false
)

/**
 * Moteur de guidage déterministe (§5.3).
 *
 * À chaque appel de [evaluer], les règles sont testées dans l'ordre du tableau §5.3
 * (G-01 à G-18, G-23, G-22, G-19, G-20, G-21) et la première règle déclenchée est retenue.
 *
 * Anti-bavardage (EF-06) :
 *  - un message affiché reste au moins [tenueMinMs] sauf remplacement par un message
 *    de priorité strictement supérieure (numéro de priorité plus petit) ;
 *  - un message ne s'efface (ou n'est remplacé par un message de priorité inférieure ou
 *    égale) que si sa condition reste fausse pendant [hysteresisMs] consécutifs ;
 *  - la voix d'un même code n'est autorisée qu'une fois toutes les [voixRepetitionMs].
 *
 * Le moteur n'utilise que le temps fourni par l'appelant (nowMs) : aucun accès à l'horloge
 * système, donc reproductibilité totale en test.
 */
class GuidanceEngine(
    val tenueMinMs: Long = 2000,
    val hysteresisMs: Long = 1000,
    val voixRepetitionMs: Long = 8000
) {

    private data class Regle(
        val code: String,
        val priorite: Int,
        val condition: (GuidanceSignals) -> Boolean
    )

    private val regles: List<Regle> = listOf(
        Regle("G-01", 1) { !it.suiviOk && it.raisonEchec == "EXCESSIVE_MOTION" },
        Regle("G-02", 1) { !it.suiviOk && it.raisonEchec == "INSUFFICIENT_LIGHT" },
        Regle("G-03", 1) { !it.suiviOk && it.raisonEchec == "INSUFFICIENT_FEATURES" },
        Regle("G-04", 1) { !it.suiviOk && it.raisonEchec == "CAMERA_UNAVAILABLE" },
        Regle("G-05", 1) { !it.suiviOk && it.raisonEchec == "BAD_STATE" },
        Regle("G-06", 2) {
            it.choc || ((it.vitesseAngulaireDegS > 45.0 || it.vitesseLineaireMS > 0.6) && it.dureeVitesseS > 0.3)
        },
        Regle("G-07", 2) { it.thermique >= 3 },
        Regle("G-08", 3) { it.distanceMedianeM < 0.5 },
        Regle("G-09", 3) { it.tauxFiablesPct < 25.0 && it.cibleDistanteM < 5.0 },
        Regle("G-10", 3) { it.distanceMedianeM > 5.0 },
        Regle("G-11", 3) { it.incidenceDeg > 60.0 },
        Regle("G-12", 3) { it.deplacement3S < 0.10 && !it.profondeurFiable },
        Regle("G-13", 4) { it.tronconsCiblesNonVus > 0 || it.tronconsCiblesPartiels > 0 },
        Regle("G-14", 4) { it.jonctionSolNonValidee },
        Regle("G-15", 4) { it.jonctionPlafondNonValidee },
        Regle("G-16", 4) { it.angleNonValide },
        Regle("G-17", 4) { it.zoneMasquee },
        Regle("G-18", 4) { it.ouvertureNonMesuree },
        Regle("G-23", 4) {
            it.inclinaisonSousHorizonDeg < -60.0 && it.dureeInclinaisonS > 3.0 && !it.tousMursValides
        },
        Regle("G-22", 5) { it.nordImpossible },
        Regle("G-19", 5) { it.tousMursValides && !it.bouclageFait },
        Regle("G-20", 5) { it.bouclageFait && !it.plafondCouvert },
        Regle("G-21", 6) { it.toutValide }
    )

    private val reglesParCode: Map<String, Regle> = regles.associateBy { it.code }

    private var courant: GuidanceMessage? = null
    private var debutAffichageMs: Long = 0L
    /** Instant où la condition du message courant a été observée fausse pour la première fois. */
    private var conditionFausseDepuisMs: Long? = null
    private val dernieresVoixMs = mutableMapOf<String, Long>()

    /** Première règle déclenchée, ou null. */
    private fun premierDeclenche(s: GuidanceSignals): GuidanceMessage? {
        for (r in regles) {
            if (r.condition(s)) return GuidanceCatalogue.parCode(r.code)
        }
        return null
    }

    private fun conditionDuCode(code: String, s: GuidanceSignals): Boolean =
        reglesParCode[code]?.condition?.invoke(s) ?: false

    private fun afficher(m: GuidanceMessage, nowMs: Long) {
        courant = m
        debutAffichageMs = nowMs
        conditionFausseDepuisMs = null
    }

    /**
     * Évalue les signaux à l'instant [nowMs] (millisecondes, fourni par l'appelant)
     * et retourne le message à afficher, ou null si aucun message ne doit être affiché.
     */
    fun evaluer(s: GuidanceSignals, nowMs: Long): GuidanceMessage? {
        val desire = premierDeclenche(s)
        val c = courant
        if (c == null) {
            if (desire != null) afficher(desire, nowMs)
            return courant
        }

        // Le message affiché est toujours celui attendu : sa condition est vraie.
        if (desire != null && desire.code == c.code) {
            conditionFausseDepuisMs = null
            return c
        }

        val cEncoreVrai = conditionDuCode(c.code, s)

        // Remplacement immédiat par un message de priorité strictement supérieure
        // (numéro plus petit dans le tableau §5.3).
        if (desire != null && desire.priorite < c.priorite) {
            afficher(desire, nowMs)
            return desire
        }

        if (cEncoreVrai) {
            // La condition du message courant est encore vraie et aucun message plus
            // prioritaire ne la remplace : on le garde.
            conditionFausseDepuisMs = null
            return c
        }

        // La condition du message courant est fausse : on attend l'hystérésis.
        val depuis = conditionFausseDepuisMs
        if (depuis == null) {
            conditionFausseDepuisMs = nowMs
            return c
        }
        val tenueOk = nowMs - debutAffichageMs >= tenueMinMs
        val hysteresisOk = nowMs - depuis >= hysteresisMs
        if (tenueOk && hysteresisOk) {
            if (desire != null) {
                afficher(desire, nowMs)
            } else {
                courant = null
                conditionFausseDepuisMs = null
            }
            return courant
        }
        return c
    }

    /**
     * Indique si le message peut être prononcé à [nowMs], et enregistre l'instant si oui.
     * Un message sans voix (G-22) ne parle jamais. Un même code n'est pas répété avant
     * [voixRepetitionMs] écoulées.
     */
    fun doitParler(message: GuidanceMessage, nowMs: Long): Boolean {
        if (message.voix.isBlank()) return false
        val dernier = dernieresVoixMs[message.code]
        if (dernier != null && nowMs - dernier < voixRepetitionMs) return false
        dernieresVoixMs[message.code] = nowMs
        return true
    }

    /** Remet le moteur à zéro : plus de message affiché, plus aucun historique de voix. */
    fun reinitialiser() {
        courant = null
        debutAffichageMs = 0L
        conditionFausseDepuisMs = null
        dernieresVoixMs.clear()
    }
}
