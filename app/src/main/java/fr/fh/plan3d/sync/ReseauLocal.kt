package fr.fh.plan3d.sync

import java.net.URI
import java.util.Locale

/**
 * Validation des destinations de synchronisation (EF-211, CA-N9).
 *
 * Seules les adresses du réseau local sont acceptées : IPv4 privées 10.0.0.0/8,
 * 172.16.0.0/12, 192.168.0.0/16, boucle locale 127.0.0.0/8, « localhost », noms en
 * « .local », noms d'hôte simples du réseau local et IPv6 locales (::1, fe80::/10, fc00::/7).
 * Toute adresse publique, IPv6 publique ou nom de domaine public est refusée.
 */
object ReseauLocal {

    /**
     * Vrai si [hote] désigne une machine du réseau local ou de la boucle locale.
     * Accepte un hôte sans schéma ni port (exemple : "192.168.0.180").
     */
    fun estAdressePrivee(hote: String): Boolean {
        var h = hote.trim().lowercase(Locale.ROOT)
        if (h.startsWith("[") && h.endsWith("]") && h.length > 2) {
            h = h.substring(1, h.length - 1)
        }
        if (h.endsWith(".")) h = h.dropLast(1)
        if (h.isEmpty()) return false

        if (h == "localhost") return true
        if (h.endsWith(".local") && h.length > ".local".length) {
            val label = h.dropLast(".local".length)
            return label.isNotEmpty() && label.all { it.isLetterOrDigit() || it == '-' || it == '_' }
        }

        // Zone IPv6 éventuelle (fe80::1%wlan0) retirée.
        val sansZone = h.substringBefore('%')
        if (sansZone.contains(':')) return estIpv6Locale(sansZone)

        val ipv4 = analyserIpv4(sansZone)
        if (ipv4 != null) {
            val (a, b) = ipv4
            return when {
                a == 10 -> true
                a == 172 && b in 16..31 -> true
                a == 192 && b == 168 -> true
                a == 127 -> true
                else -> false
            }
        }

        // Nom d'hôte simple sans point (NetBIOS / DNS local), mais pas un domaine public.
        if (!h.contains('.')) {
            return h.isNotEmpty() && h.all { it.isLetterOrDigit() || it == '-' || it == '_' }
        }
        return false
    }

    /**
     * Valide une URL de synchronisation : retourne null si elle est valide (http ou https
     * vers un hôte privé ou local), sinon un message d'erreur en français.
     */
    fun validerUrl(url: String): String? {
        val u = url.trim()
        if (u.isEmpty()) return "Adresse vide."
        val uri: URI = try {
            URI(u)
        } catch (e: Exception) {
            return "Adresse invalide."
        }
        val schema = uri.scheme?.lowercase(Locale.ROOT)
            ?: return "Adresse sans protocole http ou https."
        if (schema != "http" && schema != "https") {
            return "Seuls les protocoles http et https sont acceptés."
        }
        val hote = uri.host
        if (hote.isNullOrBlank()) return "Adresse sans nom d'hôte."
        if (!estAdressePrivee(hote)) {
            return "Adresse hors réseau local : seules les adresses privées ou locales sont acceptées."
        }
        return null
    }

    private fun analyserIpv4(texte: String): Pair<Int, Int>? {
        val parties = texte.split('.')
        if (parties.size != 4) return null
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val p = parties[i]
            if (p.isEmpty() || p.length > 3) return null
            if (!p.all { it in '0'..'9' }) return null
            val v = p.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            octets[i] = v
        }
        return Pair(octets[0], octets[1])
    }

    private fun estIpv6Locale(adresse: String): Boolean {
        if (adresse == "::1") return true
        // IPv4 encapsulée : ::ffff:a.b.c.d
        val minuscule = adresse.lowercase(Locale.ROOT)
        if (minuscule.startsWith("::ffff:")) {
            return estAdressePrivee(minuscule.removePrefix("::ffff:"))
        }
        // fe80::/10 : premier groupe entre fe80 et febf.
        val premierGroupe = minuscule.substringBefore(':')
        if (premierGroupe.length == 4 && premierGroupe.startsWith("fe")) {
            val second = premierGroupe.substring(2).toIntOrNull(16) ?: return false
            if (second in 0x80..0xbf) return true
        }
        // fc00::/7 (adresses locales uniques) : premier octet fc ou fd.
        if (premierGroupe.length >= 2 && (premierGroupe.startsWith("fc") || premierGroupe.startsWith("fd"))) {
            return true
        }
        return false
    }
}
