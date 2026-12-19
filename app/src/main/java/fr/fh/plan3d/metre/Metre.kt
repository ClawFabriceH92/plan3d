package fr.fh.plan3d.metre

import fr.fh.plan3d.model.Piece
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Règle de déduction des ouvertures (EF-151). */
enum class RegleDeduction { TOUTES, AU_DESSUS_SEUIL }

/** Ouverture telle que restituée dans le métré. */
data class MetreOuverture(val type: String, val largeurM: Double, val hauteurM: Double, val allegeM: Double)

/** Quantités métrées d'une pièce (EF-150). */
data class MetrePiece(
    val nom: String, val niveau: String,
    val solM2: Double, val plafondM2: Double, val mursBrutM2: Double, val mursNetM2: Double,
    val plinthesM: Double, val perimetreM: Double, val volumeM3: Double,
    val ouvertures: List<MetreOuverture>, val pointsInteret: Map<String, Int>, val incertitudeRelativePct: Double
)

object Metre {

    /**
     * Calcule le métré d'une pièce.
     * - sol = surface du polygone des murs ; plafond = sol (plafond plan, EF-50) ;
     * - murs bruts = somme(longueur x hauteur de la pièce) ;
     * - murs nets = murs bruts - somme(largeur x hauteur des ouvertures déduites selon [regle]) ;
     *   en mode AU_DESSUS_SEUIL, seules les ouvertures dont la surface (largeur x hauteur) dépasse
     *   strictement [seuilM2] sont déduites (EF-151) ;
     * - plinthes = périmètre - largeurs des ouvertures qui touchent le sol (allegeM <= 0.01) ;
     * - volume = sol x hauteur ;
     * - pointsInteret = comptage par type des points au statut "valide".
     */
    fun calculer(
        piece: Piece,
        regle: RegleDeduction = RegleDeduction.TOUTES,
        seuilM2: Double = 0.0,
        niveau: String = "",
        incertitudePct: Double = 0.0
    ): MetrePiece {
        val hauteur = if (piece.hauteurM.isFinite() && piece.hauteurM > 0.0) piece.hauteurM else 0.0
        val murs = piece.murs
        val sol = arrondi2(surface(murs))
        val perimetre = arrondi2(perimetre(murs))
        val mursBrut = arrondi2(murs.sumOf { if (it.longueur().isFinite()) it.longueur() * hauteur else 0.0 })

        val mursDePiece = piece.murs.map { it.id }.toSet()
        val ouvertures = ArrayList<MetreOuverture>()
        var deduction = 0.0
        var plinthesRetire = 0.0
        for (o in piece.ouvertures) {
            if (mursDePiece.isNotEmpty() && o.murId.isNotEmpty() && o.murId !in mursDePiece) continue
            val l = if (o.largeurM.isFinite() && o.largeurM > 0.0) o.largeurM else 0.0
            val h = if (o.hauteurM.isFinite() && o.hauteurM > 0.0) o.hauteurM else 0.0
            val al = if (o.allegeM.isFinite() && o.allegeM > 0.0) o.allegeM else 0.0
            if (l <= 0.0) continue
            ouvertures.add(MetreOuverture(o.type, arrondi2(l), arrondi2(h), arrondi2(al)))
            val surfaceOuverture = l * h
            val deduite = when (regle) {
                RegleDeduction.TOUTES -> true
                RegleDeduction.AU_DESSUS_SEUIL -> surfaceOuverture > seuilM2
            }
            if (deduite) deduction += surfaceOuverture
            if (al <= 0.01) plinthesRetire += l
        }
        val mursNet = arrondi2((mursBrut - deduction).coerceAtLeast(0.0))
        val plinthes = arrondi2((perimetre - plinthesRetire).coerceAtLeast(0.0))
        val volume = arrondi2(sol * hauteur)

        val comptes = LinkedHashMap<String, Int>()
        for (p in piece.pointsInteret) {
            if (p.statut == "valide") comptes[p.type] = (comptes[p.type] ?: 0) + 1
        }
        val incertitude = arrondi2(if (incertitudePct.isFinite() && incertitudePct > 0.0) incertitudePct else 0.0)

        return MetrePiece(
            nom = piece.nom, niveau = niveau,
            solM2 = sol, plafondM2 = sol, mursBrutM2 = mursBrut, mursNetM2 = mursNet,
            plinthesM = plinthes, perimetreM = perimetre, volumeM3 = volume,
            ouvertures = ouvertures, pointsInteret = comptes, incertitudeRelativePct = incertitude
        )
    }

    /** Sérialise un métré de pièce au format metre.json (§ 7.15). */
    fun versJson(mp: MetrePiece): String {
        val o = JSONObject()
        o.put("nom", mp.nom)
        o.put("niveau", mp.niveau)
        o.put("sol_m2", mp.solM2)
        o.put("plafond_m2", mp.plafondM2)
        o.put("murs_brut_m2", mp.mursBrutM2)
        o.put("murs_net_m2", mp.mursNetM2)
        o.put("plinthes_m", mp.plinthesM)
        o.put("perimetre_m", mp.perimetreM)
        o.put("volume_m3", mp.volumeM3)
        o.put("ouvertures", ouverturesJson(mp.ouvertures))
        o.put("points_interet", JSONObject(mp.pointsInteret.toSortedMap()))
        o.put("incertitude_relative_pct", mp.incertitudeRelativePct)
        return o.toString(2)
    }

    private fun ouverturesJson(ouvertures: List<MetreOuverture>): JSONArray {
        val arr = JSONArray()
        for (o in ouvertures) {
            val jo = JSONObject()
            jo.put("type", o.type)
            jo.put("largeur_m", o.largeurM)
            jo.put("hauteur_m", o.hauteurM)
            jo.put("allege_m", o.allegeM)
            arr.put(jo)
        }
        return arr
    }

    /** Document metre.json complet avec en-tête, règle de déduction et pièces. */
    fun jsonProjet(
        projet: String,
        pieces: List<MetrePiece>,
        regle: RegleDeduction,
        seuilM2: Double = 0.0
    ): String {
        val root = JSONObject()
        root.put("format", "plan3d-metre")
        root.put("version", 1)
        root.put("unites", JSONObject().put("longueur", "m").put("surface", "m2").put("volume", "m3"))
        root.put("projet", projet)
        val regleJson = JSONObject()
        when (regle) {
            RegleDeduction.TOUTES -> regleJson.put("mode", "toutes")
            RegleDeduction.AU_DESSUS_SEUIL -> {
                regleJson.put("mode", "au_dessus_seuil")
                regleJson.put("seuil_m2", arrondi2(seuilM2))
            }
        }
        root.put("regle_deduction_ouvertures", regleJson)
        val arr = JSONArray()
        for (p in pieces) arr.put(JSONObject(versJson(p)))
        root.put("pieces", arr)
        return root.toString(2)
    }

    /** Totaux (EF-152) : somme des quantités, nom "Total". */
    fun totaux(pieces: List<MetrePiece>): MetrePiece {
        var sol = 0.0; var plafond = 0.0; var brut = 0.0; var net = 0.0
        var plinthes = 0.0; var perim = 0.0; var vol = 0.0; var inc = 0.0
        val ouvs = ArrayList<MetreOuverture>()
        val points = LinkedHashMap<String, Int>()
        for (p in pieces) {
            sol += p.solM2; plafond += p.plafondM2; brut += p.mursBrutM2; net += p.mursNetM2
            plinthes += p.plinthesM; perim += p.perimetreM; vol += p.volumeM3
            inc += p.incertitudeRelativePct
            ouvs.addAll(p.ouvertures)
            for ((k, v) in p.pointsInteret) points[k] = (points[k] ?: 0) + v
        }
        val n = pieces.size
        return MetrePiece(
            nom = "Total", niveau = "",
            solM2 = arrondi2(sol), plafondM2 = arrondi2(plafond), mursBrutM2 = arrondi2(brut),
            mursNetM2 = arrondi2(net), plinthesM = arrondi2(plinthes), perimetreM = arrondi2(perim),
            volumeM3 = arrondi2(vol), ouvertures = ouvs, pointsInteret = points,
            incertitudeRelativePct = if (n == 0) 0.0 else arrondi2(inc / n)
        )
    }

    /** CSV ';' avec BOM UTF-8 et fins de ligne CRLF. */
    fun versCsv(pieces: List<MetrePiece>): String {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.append("nom;niveau;sol_m2;plafond_m2;murs_brut_m2;murs_net_m2;plinthes_m;perimetre_m;volume_m3;nb_ouvertures;points_interet;incertitude_relative_pct\r\n")
        for (p in pieces) {
            sb.append(echapperCsv(p.nom)).append(';')
            sb.append(echapperCsv(p.niveau)).append(';')
            sb.append(fmt(p.solM2)).append(';')
            sb.append(fmt(p.plafondM2)).append(';')
            sb.append(fmt(p.mursBrutM2)).append(';')
            sb.append(fmt(p.mursNetM2)).append(';')
            sb.append(fmt(p.plinthesM)).append(';')
            sb.append(fmt(p.perimetreM)).append(';')
            sb.append(fmt(p.volumeM3)).append(';')
            sb.append(p.ouvertures.size).append(';')
            val pts = p.pointsInteret.entries.joinToString(" ") { "${it.key}=${it.value}" }
            sb.append(echapperCsv(pts)).append(';')
            sb.append(fmt(p.incertitudeRelativePct)).append("\r\n")
        }
        return sb.toString()
    }

    private fun echapperCsv(s: String): String =
        if (s.contains(';') || s.contains('"') || s.contains('\n') || s.contains('\r'))
            "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun fmt(v: Double): String = String.format(Locale.ROOT, "%.2f", v)

    /** Surface du polygone (formule du lacet, valeur absolue) sur les murs. */
    fun surface(murs: List<fr.fh.plan3d.model.Wall>): Double {
        if (murs.size < 3) return 0.0
        var s = 0.0
        for (m in murs) s += m.debut.x * m.fin.y - m.fin.x * m.debut.y
        return kotlin.math.abs(s) / 2.0
    }

    /** Périmètre (somme des longueurs des murs). */
    fun perimetre(murs: List<fr.fh.plan3d.model.Wall>): Double = murs.sumOf { it.longueur() }

    private fun arrondi2(v: Double): Double = if (v.isFinite()) Math.round(v * 100.0) / 100.0 else 0.0
}
