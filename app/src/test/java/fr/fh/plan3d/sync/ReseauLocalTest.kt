package fr.fh.plan3d.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReseauLocalTest {

    @Test
    fun adresses_ipv4_privees_acceptees() {
        assertTrue(ReseauLocal.estAdressePrivee("192.168.0.180"))
        assertTrue(ReseauLocal.estAdressePrivee("10.1.2.3"))
        assertTrue(ReseauLocal.estAdressePrivee("172.16.0.1"))
        assertTrue(ReseauLocal.estAdressePrivee("172.20.0.1"))
        assertTrue(ReseauLocal.estAdressePrivee("172.31.255.255"))
        assertTrue(ReseauLocal.estAdressePrivee("127.0.0.1"))
        assertTrue(ReseauLocal.estAdressePrivee("10.0.0.1"))
        assertTrue(ReseauLocal.estAdressePrivee("192.168.255.254"))
    }

    @Test
    fun adresses_publiques_et_domaines_refuses() {
        assertFalse(ReseauLocal.estAdressePrivee("172.32.0.1"))
        assertFalse(ReseauLocal.estAdressePrivee("172.15.255.255"))
        assertFalse(ReseauLocal.estAdressePrivee("8.8.8.8"))
        assertFalse(ReseauLocal.estAdressePrivee("192.169.0.1"))
        assertFalse(ReseauLocal.estAdressePrivee("11.0.0.1"))
        assertFalse(ReseauLocal.estAdressePrivee("github.com"))
        assertFalse(ReseauLocal.estAdressePrivee("example.com"))
        assertFalse(ReseauLocal.estAdressePrivee("nas.example.com"))
        assertFalse(ReseauLocal.estAdressePrivee("256.1.1.1"))
        assertFalse(ReseauLocal.estAdressePrivee("192.168.0"))
        assertFalse(ReseauLocal.estAdressePrivee(""))
        assertFalse(ReseauLocal.estAdressePrivee("   "))
    }

    @Test
    fun localhost_et_noms_locaux_acceptes() {
        assertTrue(ReseauLocal.estAdressePrivee("localhost"))
        assertTrue(ReseauLocal.estAdressePrivee("LOCALHOST"))
        assertTrue(ReseauLocal.estAdressePrivee("nas.local"))
        assertTrue(ReseauLocal.estAdressePrivee("atlas.local"))
        assertTrue(ReseauLocal.estAdressePrivee("serveur"))
        assertTrue(ReseauLocal.estAdressePrivee("192.168.0.180"))
        assertTrue(ReseauLocal.estAdressePrivee("localhost."))
    }

    @Test
    fun ipv6_locale_acceptee_publique_refusee() {
        assertTrue(ReseauLocal.estAdressePrivee("::1"))
        assertTrue(ReseauLocal.estAdressePrivee("fe80::1"))
        assertTrue(ReseauLocal.estAdressePrivee("fe80::1%wlan0"))
        assertTrue(ReseauLocal.estAdressePrivee("fc00::1"))
        assertTrue(ReseauLocal.estAdressePrivee("fd12:3456::1"))
        assertTrue(ReseauLocal.estAdressePrivee("::ffff:192.168.1.2"))
        assertFalse(ReseauLocal.estAdressePrivee("2001:4860:4860::8888"))
        assertFalse(ReseauLocal.estAdressePrivee("2a01:e0a:123::1"))
        assertFalse(ReseauLocal.estAdressePrivee("::ffff:8.8.8.8"))
    }

    @Test
    fun valider_url_accepte_http_et_https_vers_reseau_local() {
        assertNull(ReseauLocal.validerUrl("https://192.168.0.180:8080/x"))
        assertNull(ReseauLocal.validerUrl("http://192.168.0.180:8080/x"))
        assertNull(ReseauLocal.validerUrl("https://10.1.2.3/plan3d"))
        assertNull(ReseauLocal.validerUrl("https://172.16.0.1"))
        assertNull(ReseauLocal.validerUrl("http://localhost:8080"))
        assertNull(ReseauLocal.validerUrl("https://nas.local/dav"))
        assertNull(ReseauLocal.validerUrl("https://[::1]:8080/x"))
    }

    @Test
    fun valider_url_refuse_adresses_publiques_et_domaines() {
        val m1 = ReseauLocal.validerUrl("https://example.com/x")
        assertNotNull(m1)
        assertTrue(m1!!.contains("hors réseau local"))

        val m2 = ReseauLocal.validerUrl("https://8.8.8.8/x")
        assertNotNull(m2)
        assertTrue(m2!!.contains("hors réseau local"))

        assertNotNull(ReseauLocal.validerUrl("https://172.32.0.1/x"))
        assertNotNull(ReseauLocal.validerUrl("https://github.com/ClawFabriceH92/plan3d"))
        assertNotNull(ReseauLocal.validerUrl("http://[2001:4860:4860::8888]/x"))
    }

    @Test
    fun valider_url_erreurs_de_format_et_de_schema() {
        val vide = ReseauLocal.validerUrl("")
        assertNotNull(vide)
        val espaces = ReseauLocal.validerUrl("   ")
        assertNotNull(espaces)

        val ftp = ReseauLocal.validerUrl("ftp://192.168.0.180/x")
        assertNotNull(ftp)
        assertTrue(ftp!!.contains("http"))

        val file = ReseauLocal.validerUrl("file:///etc/passwd")
        assertNotNull(file)

        val sansSchema = ReseauLocal.validerUrl("192.168.0.180:8080")
        assertNotNull(sansSchema)

        val sansHote = ReseauLocal.validerUrl("https://")
        assertNotNull(sansHote)

        val invalide = ReseauLocal.validerUrl("http://exa mple.com")
        assertNotNull(invalide)
    }

    @Test
    fun valider_url_messages_en_francais_sans_tiret_cadratin() {
        val messages = listOf(
            ReseauLocal.validerUrl(""),
            ReseauLocal.validerUrl("ftp://192.168.0.180/x"),
            ReseauLocal.validerUrl("https://example.com/x")
        )
        for (m in messages) {
            assertNotNull(m)
            assertFalse(m!!.contains("—"))
            assertEquals(m, m.trim())
        }
        assertTrue(messages[2]!!.startsWith("Adresse"))
    }
}
