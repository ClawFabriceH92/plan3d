package fr.fh.plan3d.export

import fr.fh.plan3d.model.Correction
import fr.fh.plan3d.model.Level
import fr.fh.plan3d.model.NordInfo
import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Poi
import fr.fh.plan3d.model.Project
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.ScaleCheck
import fr.fh.plan3d.model.Score
import fr.fh.plan3d.model.Wall
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Format natif Plan3D (§ 10.4) : format "plan3d", version 1.
 * Aller-retour sans perte sur les champs du modèle de données.
 */
object PlanJson {

    const val FORMAT = "plan3d"
    const val VERSION = 1

    // -----------------------------------------------------------------------------------
    // Écriture
    // -----------------------------------------------------------------------------------

    fun exporter(piece: Piece, projet: Project? = null): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", VERSION)
        val pj = JSONObject()
        pj.put("id", projet?.id ?: "")
        pj.put("nom", projet?.nom ?: "")
        pj.put("cree_le", projet?.creeLe ?: "")
        root.put("projet", pj)
        val niveaux = JSONArray()
        var contientPiece = false
        for (lv in projet?.niveaux ?: emptyList()) {
            if (lv.pieces.any { it.id == piece.id }) contientPiece = true
            niveaux.put(niveauJson(lv, null))
        }
        if (!contientPiece) {
            // Pièce isolée (ou absente du projet) : niveau neutre, structure du §10.4 respectée.
            val lv = JSONObject()
            lv.put("id", "")
            lv.put("nom", "")
            lv.put("altitude_m", 0.0)
            lv.put("pieces", JSONArray().put(pieceJson(piece)))
            niveaux.put(lv)
        }
        root.put("niveaux", niveaux)
        return root.toString(2)
    }

    fun exporterProjet(projet: Project): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", VERSION)
        val pj = JSONObject()
        pj.put("id", projet.id)
        pj.put("nom", projet.nom)
        pj.put("cree_le", projet.creeLe)
        root.put("projet", pj)
        val niveaux = JSONArray()
        for (lv in projet.niveaux) niveaux.put(niveauJson(lv, null))
        root.put("niveaux", niveaux)
        return root.toString(2)
    }

    private fun niveauJson(lv: Level, pieceUnique: Piece?): JSONObject {
        val o = JSONObject()
        o.put("id", lv.id)
        o.put("nom", lv.nom)
        o.put("altitude_m", lv.altitudeM)
        val arr = JSONArray()
        val pieces = if (pieceUnique != null) listOf(pieceUnique) else lv.pieces
        for (p in pieces) arr.put(pieceJson(p))
        o.put("pieces", arr)
        return o
    }

    private fun pieceJson(p: Piece): JSONObject {
        val o = JSONObject()
        o.put("id", p.id)
        o.put("nom", p.nom)
        o.put("type", p.type)
        o.put("hauteur_m", p.hauteurM)
        o.put("surface_m2", arrondi2(p.surfaceM2()))
        o.put("perimetre_m", arrondi2(p.perimetreM()))
        if (p.date.isNotEmpty()) o.put("date", p.date)
        if (p.telephone.isNotEmpty()) o.put("telephone", p.telephone)
        p.score?.let { o.put("score", scoreJson(it)) }
        o.put("transform_niveau", JSONArray().apply { for (v in p.transformNiveau) put(v) })
        p.nord?.let { o.put("nord", nordJson(it)) }
        o.put("sol_pente_pct", p.solPentePct)
        p.echelle?.let { o.put("echelle", echelleJson(it)) }

        val murs = JSONArray()
        for (m in p.murs) murs.put(murJson(m))
        o.put("murs", murs)

        val ouvs = JSONArray()
        for (x in p.ouvertures) ouvs.put(ouvertureJson(x))
        o.put("ouvertures", ouvs)

        val pois = JSONArray()
        for (x in p.pointsInteret) pois.put(poiJson(x))
        o.put("points_interet", pois)

        if (p.corrections.isNotEmpty()) {
            val cs = JSONArray()
            for (c in p.corrections) cs.put(correctionJson(c))
            o.put("corrections", cs)
        }

        val fichiers = JSONObject()
        for ((k, v) in p.fichiers) fichiers.put(k, v)
        o.put("fichiers", fichiers)
        return o
    }

    private fun scoreJson(s: Score): JSONObject {
        val o = JSONObject()
        o.put("total", s.total)
        o.put("troncons_valides_pct", s.tronconsValidesPct)
        o.put("angles_valides_pct", s.anglesValidesPct)
        o.put("confiance_moyenne_pct", s.confianceMoyennePct)
        o.put("ecart_bouclage_cm", arrondi2(s.ecartBouclageCm))
        o.put("part_extrapole_pct", s.partExtrapolePct)
        return o
    }

    private fun nordJson(n: NordInfo): JSONObject {
        val o = JSONObject()
        o.put("reference", n.reference)
        o.put("angle_axe_x_deg", n.angleAxeXDeg)
        o.put("dispersion_deg", n.dispersionDeg)
        o.put("mesures_valides", n.mesuresValides)
        o.put("statut", n.statut)
        if (n.declinaisonDeg != null) o.put("declinaison_deg", n.declinaisonDeg) else o.put("declinaison_deg", JSONObject.NULL)
        return o
    }

    private fun echelleJson(e: ScaleCheck): JSONObject {
        val o = JSONObject()
        o.put("ecart_pct", e.ecartPct)
        o.put("methode", e.methode)
        o.put("statut", e.statut)
        o.put("cotes_m", JSONArray().apply { for (v in e.cotesM) put(v) })
        o.put("theorique_m", JSONArray().apply { for (v in e.theoriqueM) put(v) })
        return o
    }

    private fun murJson(m: Wall): JSONObject {
        val o = JSONObject()
        o.put("id", m.id)
        o.put("debut", JSONArray().put(m.debut.x).put(m.debut.y))
        o.put("fin", JSONArray().put(m.fin.x).put(m.fin.y))
        o.put("longueur_m", arrondi2(m.longueur()))
        o.put("incertitude_m", m.incertitudeM)
        o.put("statut", m.statut)
        o.put("epaisseur_m", m.epaisseurM)
        val cs = JSONArray()
        for (c in m.corrections) cs.put(correctionJson(c))
        o.put("corrections", cs)
        return o
    }

    private fun correctionJson(c: Correction): JSONObject {
        val o = JSONObject()
        o.put("type", c.type)
        o.put("avant", c.avant)
        o.put("apres", c.apres)
        o.put("appliquee", c.appliquee)
        o.put("description", c.description)
        // Compatibilité avec l'extrait du §10.4 (angle_deg / deplacement_m).
        val estAngle = c.type == "orthogonalisation" || c.type == "parallelisme" || c.type == "alignement"
        if (estAngle) o.put("angle_deg", c.avant) else o.put("deplacement_m", c.avant / 100.0)
        return o
    }

    private fun ouvertureJson(x: Opening): JSONObject {
        val o = JSONObject()
        o.put("id", x.id)
        o.put("mur_id", x.murId)
        o.put("type", x.type)
        o.put("position_m", x.positionM)
        o.put("largeur_m", x.largeurM)
        o.put("hauteur_m", x.hauteurM)
        o.put("allege_m", x.allegeM)
        o.put("sens_ouverture", x.sensOuverture)
        return o
    }

    private fun poiJson(x: Poi): JSONObject {
        val o = JSONObject()
        o.put("id", x.id)
        o.put("type", x.type)
        o.put("x", x.x)
        o.put("y", x.y)
        o.put("hauteur_m", x.hauteurM)
        if (x.murId != null) o.put("mur_id", x.murId)
        o.put("note", x.note)
        if (x.photo != null) o.put("photo", x.photo)
        o.put("statut", x.statut)
        o.put("date", x.date)
        return o
    }

    // -----------------------------------------------------------------------------------
    // Lecture
    // -----------------------------------------------------------------------------------

    fun importer(json: String): Piece {
        val root = JSONObject(json)
        val niveaux = root.optJSONArray("niveaux") ?: JSONArray()
        val premier = niveaux.optJSONObject(0)?.optJSONArray("pieces")?.optJSONObject(0)
        if (premier != null) return pieceDepuisJson(premier)
        // Tolérance : objet pièce direct (sans enveloppe).
        if (root.has("murs")) return pieceDepuisJson(root)
        return Piece(id = "", nom = "")
    }

    fun importerProjet(json: String): Project {
        val root = JSONObject(json)
        val pj = root.optJSONObject("projet") ?: JSONObject()
        val projet = Project(
            id = pj.optString("id", ""),
            nom = pj.optString("nom", ""),
            creeLe = pj.optString("cree_le", "")
        )
        val niveaux = root.optJSONArray("niveaux") ?: JSONArray()
        for (i in 0 until niveaux.length()) {
            val no = niveaux.getJSONObject(i)
            val lv = Level(
                id = no.optString("id", ""),
                nom = no.optString("nom", ""),
                altitudeM = no.optDouble("altitude_m", 0.0)
            )
            val pieces = no.optJSONArray("pieces") ?: JSONArray()
            for (j in 0 until pieces.length()) {
                lv.pieces.add(pieceDepuisJson(pieces.getJSONObject(j)))
            }
            projet.niveaux.add(lv)
        }
        return projet
    }

    private fun pieceDepuisJson(o: JSONObject): Piece {
        val tn = o.optJSONArray("transform_niveau")
        val transform = if (tn != null && tn.length() == 16) {
            val liste = ArrayList<Double>(16)
            for (i in 0 until 16) liste.add(tn.optDouble(i, 0.0))
            liste.toList()
        } else {
            listOf(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0)
        }
        val piece = Piece(
            id = o.optString("id", ""),
            nom = o.optString("nom", ""),
            type = o.optString("type", "autre"),
            hauteurM = o.optDouble("hauteur_m", 2.50),
            date = o.optString("date", ""),
            telephone = o.optString("telephone", ""),
            transformNiveau = transform
        )
        if (o.has("score") && !o.isNull("score")) {
            val s = o.getJSONObject("score")
            piece.score = Score(
                total = s.optInt("total", 0),
                tronconsValidesPct = s.optInt("troncons_valides_pct", 0),
                anglesValidesPct = s.optInt("angles_valides_pct", 0),
                confianceMoyennePct = s.optInt("confiance_moyenne_pct", 0),
                ecartBouclageCm = s.optDouble("ecart_bouclage_cm", 0.0),
                partExtrapolePct = s.optInt("part_extrapole_pct", 0)
            )
        }
        if (o.has("nord") && !o.isNull("nord")) {
            val n = o.getJSONObject("nord")
            piece.nord = NordInfo(
                reference = n.optString("reference", "magnetique"),
                angleAxeXDeg = n.optDouble("angle_axe_x_deg", 0.0),
                dispersionDeg = n.optDouble("dispersion_deg", 0.0),
                mesuresValides = n.optInt("mesures_valides", 0),
                statut = n.optString("statut", "indisponible"),
                declinaisonDeg = if (n.has("declinaison_deg") && !n.isNull("declinaison_deg")) n.getDouble("declinaison_deg") else null
            )
        }
        if (o.has("echelle") && !o.isNull("echelle")) {
            val e = o.getJSONObject("echelle")
            piece.echelle = ScaleCheck(
                ecartPct = e.optDouble("ecart_pct", 0.0),
                methode = e.optString("methode", "a4"),
                statut = e.optString("statut", ""),
                cotesM = doubleList(e.optJSONArray("cotes_m")),
                theoriqueM = doubleList(e.optJSONArray("theorique_m"))
            )
        }
        piece.solPentePct = o.optDouble("sol_pente_pct", 0.0)
        val murs = o.optJSONArray("murs") ?: JSONArray()
        for (i in 0 until murs.length()) {
            val mo = murs.getJSONObject(i)
            val debut = point(mo.optJSONArray("debut"))
            val fin = point(mo.optJSONArray("fin"))
            val corrections = mutableListOf<Correction>()
            val ca = mo.optJSONArray("corrections") ?: JSONArray()
            for (k in 0 until ca.length()) corrections.add(correctionDepuisJson(ca.getJSONObject(k)))
            piece.murs.add(
                Wall(
                    id = mo.optString("id", "m${i + 1}"),
                    debut = debut, fin = fin,
                    statut = mo.optString("statut", "mesure"),
                    epaisseurM = mo.optDouble("epaisseur_m", 0.10),
                    incertitudeM = mo.optDouble("incertitude_m", 0.0),
                    corrections = corrections
                )
            )
        }
        val ouvs = o.optJSONArray("ouvertures") ?: JSONArray()
        for (i in 0 until ouvs.length()) {
            val xo = ouvs.getJSONObject(i)
            piece.ouvertures.add(
                Opening(
                    id = xo.optString("id", "o${i + 1}"),
                    murId = xo.optString("mur_id", ""),
                    type = xo.optString("type", "ouverture"),
                    positionM = xo.optDouble("position_m", 0.0),
                    largeurM = xo.optDouble("largeur_m", 0.0),
                    hauteurM = xo.optDouble("hauteur_m", 0.0),
                    allegeM = xo.optDouble("allege_m", 0.0),
                    sensOuverture = xo.optString("sens_ouverture", "interieur_gauche")
                )
            )
        }
        val pois = o.optJSONArray("points_interet") ?: JSONArray()
        for (i in 0 until pois.length()) {
            val po = pois.getJSONObject(i)
            piece.pointsInteret.add(
                Poi(
                    id = po.optString("id", "p${i + 1}"),
                    type = po.optString("type", "autre"),
                    x = po.optDouble("x", 0.0),
                    y = po.optDouble("y", 0.0),
                    hauteurM = po.optDouble("hauteur_m", 0.0),
                    murId = if (po.has("mur_id") && !po.isNull("mur_id")) po.optString("mur_id", null) else null,
                    note = po.optString("note", ""),
                    photo = if (po.has("photo") && !po.isNull("photo")) po.optString("photo", null) else null,
                    statut = po.optString("statut", "valide"),
                    date = po.optString("date", "")
                )
            )
        }
        val ca = o.optJSONArray("corrections") ?: JSONArray()
        for (i in 0 until ca.length()) piece.corrections.add(correctionDepuisJson(ca.getJSONObject(i)))
        val fichiers = o.optJSONObject("fichiers") ?: JSONObject()
        for (k in fichiers.keys()) piece.fichiers[k] = fichiers.optString(k, "")
        return piece
    }

    private fun correctionDepuisJson(o: JSONObject): Correction {
        val estAngle = o.has("angle_deg")
        val avant = when {
            o.has("avant") -> o.optDouble("avant", 0.0)
            estAngle -> o.optDouble("angle_deg", 0.0)
            o.has("deplacement_m") -> o.optDouble("deplacement_m", 0.0) * 100.0
            else -> 0.0
        }
        val apres = o.optDouble("apres", 0.0)
        return Correction(
            type = o.optString("type", ""),
            avant = avant,
            apres = apres,
            appliquee = o.optBoolean("appliquee", true),
            description = o.optString("description", "")
        )
    }

    private fun point(a: JSONArray?): Pt {
        if (a == null || a.length() < 2) return Pt(0.0, 0.0)
        return Pt(a.optDouble(0, 0.0), a.optDouble(1, 0.0))
    }

    private fun doubleList(a: JSONArray?): List<Double> {
        if (a == null) return emptyList()
        val res = ArrayList<Double>(a.length())
        for (i in 0 until a.length()) res.add(a.optDouble(i, 0.0))
        return res
    }

    private fun arrondi2(v: Double): Double = if (v.isFinite()) Math.round(v * 100.0) / 100.0 else 0.0

    /** Formatage numérique à 2 décimales, point décimal (Locale.ROOT). */
    internal fun fmt2(v: Double): String = String.format(Locale.ROOT, "%.2f", if (v.isFinite()) v else 0.0)
}
