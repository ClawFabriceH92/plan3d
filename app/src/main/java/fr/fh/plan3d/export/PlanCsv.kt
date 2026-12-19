package fr.fh.plan3d.export

import fr.fh.plan3d.model.Piece
import java.util.Locale

/**
 * Export CSV récapitulatif des pièces : séparateur ';', BOM UTF-8, fins de ligne CRLF.
 * En-tête : nom;type;surface_m2;perimetre_m;hauteur_m;nb_ouvertures;score
 */
object PlanCsv {

    fun exporter(pieces: List<Piece>): String {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.append("nom;type;surface_m2;perimetre_m;hauteur_m;nb_ouvertures;score\r\n")
        for (p in pieces) {
            sb.append(echapper(p.nom.ifEmpty { "Pièce" })).append(';')
            sb.append(echapper(p.type)).append(';')
            sb.append(fmt2(p.surfaceM2())).append(';')
            sb.append(fmt2(p.perimetreM())).append(';')
            sb.append(fmt2(p.hauteurM)).append(';')
            sb.append(p.ouvertures.size).append(';')
            sb.append(p.score?.total?.toString() ?: "").append("\r\n")
        }
        return sb.toString()
    }

    private fun echapper(s: String): String =
        if (s.contains(';') || s.contains('"') || s.contains('\n') || s.contains('\r'))
            "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun fmt2(v: Double): String = String.format(Locale.ROOT, "%.2f", if (v.isFinite()) v else 0.0)
}
