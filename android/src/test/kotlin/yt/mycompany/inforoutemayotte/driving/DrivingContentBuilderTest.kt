package yt.mycompany.inforoutemayotte.driving

import kotlin.test.Test
import kotlin.test.assertEquals

internal class DrivingContentBuilderTest {

    // ── Repli : aucun incident ────────────────────────────────────────────
    @Test
    fun `aucun incident renvoie generic`() {
        val c = DrivingContentBuilder.fallback(loggedIn = true, localChecked = true, total = 0)
        assertEquals("generic", c.type)
        assertEquals(0, c.count)
        assertEquals("Tsikay — Info route", c.title)
        assertEquals("✅ Aucun incident signalé sur les routes autour de vous. Bonne route !", c.body)
    }

    @Test
    fun `aucun incident et deconnecte renvoie aussi generic`() {
        val c = DrivingContentBuilder.fallback(loggedIn = false, localChecked = false, total = 0)
        assertEquals("generic", c.type)
    }

    // ── Repli : deconnecte ────────────────────────────────────────────────
    @Test
    fun `deconnecte avec incidents renvoie logged_out`() {
        val c = DrivingContentBuilder.fallback(loggedIn = false, localChecked = false, total = 3)
        assertEquals("logged_out", c.type)
        assertEquals(3, c.count)
        assertEquals("🚦 3 signalements en cours à Mayotte", c.title)
        assertEquals("Ouvrez Tsikay pour voir ce qui se passe sur votre route.", c.body)
    }

    @Test
    fun `deconnecte avec un seul incident utilise le singulier`() {
        val c = DrivingContentBuilder.fallback(loggedIn = false, localChecked = false, total = 1)
        assertEquals("🚦 1 signalement en cours à Mayotte", c.title)
    }

    @Test
    fun `deconnecte prime sur la verification locale`() {
        val c = DrivingContentBuilder.fallback(loggedIn = false, localChecked = true, total = 5)
        assertEquals("logged_out", c.type)
    }

    // ── Repli : connecte, verification locale faite ───────────────────────
    @Test
    fun `connecte avec verification locale renvoie no_nearby`() {
        val c = DrivingContentBuilder.fallback(loggedIn = true, localChecked = true, total = 4)
        assertEquals("no_nearby", c.type)
        // Le chiffre en premier, et pas de "✅ Rien" en ouverture : un titre
        // rassurant faisait decrocher le lecteur avant le nombre.
        assertEquals("🚦 4 signalements en cours à Mayotte", c.title)
        assertEquals("Ouvrez Tsikay pour voir ce qui se passe sur votre route.", c.body)
    }

    @Test
    fun `no_nearby au singulier`() {
        val c = DrivingContentBuilder.fallback(loggedIn = true, localChecked = true, total = 1)
        assertEquals("🚦 1 signalement en cours à Mayotte", c.title)
    }

    @Test
    fun `les trois motifs de repli partagent le texte mais pas le type`() {
        val deconnecte = DrivingContentBuilder.fallback(loggedIn = false, localChecked = false, total = 3)
        val rienAutour = DrivingContentBuilder.fallback(loggedIn = true, localChecked = true, total = 3)
        val zoneInconnue = DrivingContentBuilder.fallback(loggedIn = true, localChecked = false, total = 3)

        // Meme formulation : le lecteur voit toujours le nombre en premier.
        assertEquals(rienAutour.title, deconnecte.title)
        assertEquals(zoneInconnue.title, deconnecte.title)
        assertEquals(rienAutour.body, deconnecte.body)

        // Types distincts : la mesure doit rester separee dans driving_notif_sent.
        assertEquals(3, setOf(deconnecte.type, rienAutour.type, zoneInconnue.type).size)
    }

    // ── Repli : connecte, aucune verification locale possible ─────────────
    @Test
    fun `connecte sans verification locale renvoie total_no_local`() {
        val c = DrivingContentBuilder.fallback(loggedIn = true, localChecked = false, total = 2)
        assertEquals("total_no_local", c.type)
    }

    @Test
    fun `total_no_local reutilise le texte neutre sans pretendre sur la proximite`() {
        val c = DrivingContentBuilder.fallback(loggedIn = true, localChecked = false, total = 2)
        assertEquals("🚦 2 signalements en cours à Mayotte", c.title)
        assertEquals("Ouvrez Tsikay pour voir ce qui se passe sur votre route.", c.body)
    }

    // ── Contenu local (nearby / commune) ──────────────────────────────────
    @Test
    fun `incident local unique`() {
        val c = DrivingContentBuilder.localIncident(
            count = 1, scope = LocalScope.NEARBY,
            libele = "Embouteillage", place = "Tsoundzou 1",
        )
        assertEquals("nearby", c.type)
        assertEquals("⚠️ 1 incident près de vous", c.title)
        assertEquals("Embouteillage à Tsoundzou 1. Ouvrez Tsikay avant de partir.", c.body)
    }

    @Test
    fun `deux incidents locaux mentionnent un autre au singulier`() {
        val c = DrivingContentBuilder.localIncident(
            count = 2, scope = LocalScope.COMMUNE,
            libele = "Accident", place = "Mamoudzou",
        )
        assertEquals("⚠️ 2 incidents dans votre commune", c.title)
        assertEquals("Accident à Mamoudzou et 1 autre. Ouvrez Tsikay avant de partir.", c.body)
    }

    @Test
    fun `trois incidents locaux mettent autres au pluriel`() {
        val c = DrivingContentBuilder.localIncident(
            count = 3, scope = LocalScope.NEARBY,
            libele = "Nid de poule", place = "Koungou",
        )
        assertEquals("Nid de poule à Koungou et 2 autres. Ouvrez Tsikay avant de partir.", c.body)
    }

    @Test
    fun `incident local sans village connu utilise Mayotte`() {
        val c = DrivingContentBuilder.localIncident(
            count = 1, scope = LocalScope.NEARBY,
            libele = "Embouteillage", place = "",
        )
        assertEquals("Embouteillage à Mayotte. Ouvrez Tsikay avant de partir.", c.body)
    }

    @Test
    fun `village fait uniquement d espaces retombe sur Mayotte`() {
        val c = DrivingContentBuilder.localIncident(
            count = 1, scope = LocalScope.NEARBY,
            libele = "Embouteillage", place = "   ",
        )
        assertEquals("Embouteillage à Mayotte. Ouvrez Tsikay avant de partir.", c.body)
    }

    @Test
    fun `village avec espaces parasites est nettoye`() {
        // Sans trim, Firestore peut produire « à  Mamoudzou . » : double espace
        // et point flottant, visibles par l'utilisateur dans la notification.
        val c = DrivingContentBuilder.localIncident(
            count = 1, scope = LocalScope.NEARBY,
            libele = "Embouteillage", place = " Mamoudzou ",
        )
        assertEquals("Embouteillage à Mamoudzou. Ouvrez Tsikay avant de partir.", c.body)
    }
}
