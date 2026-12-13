package cx.aswin.boxlore.core.catalog.servercards

import cx.aswin.boxlore.core.model.ServerCardColor
import cx.aswin.boxlore.core.model.ServerCardImage
import cx.aswin.boxlore.core.model.ServerCardPlace
import java.time.OffsetDateTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The document contract's skip rules: a broken card is left out, the rest of the list stays. */
class ServerCardsParserTest {
    @Test
    fun `a full card reads every field`() {
        val card = ServerCardsParser.parse(document(FULL_CARD))!!.cards.single()

        assertEquals("yir-2026", card.id)
        assertEquals(2, card.rev)
        assertEquals(ServerCardPlace.HOME_TOP, card.place)
        assertEquals(ServerCardColor.TERTIARY, card.color)
        assertEquals("Dein Jahr", card.title.resolve("de-DE"))
        assertEquals("Your year in boxlore is ready", card.title.resolve("fr"))
        assertEquals("Two minutes, one story.", card.body?.resolve(null))
        assertEquals(ServerCardImage("https://assets.boxlore.in/cards/yir-2026/card.webp", 1.7778f), card.image)
        assertEquals(listOf("boxlore://yearinreview"), card.buttons.map { it.link })
        assertEquals(OffsetDateTime.parse("2026-12-01T00:00:00+05:30").toInstant().toEpochMilli(), card.startsAtMs)
        assertEquals(36, card.minBuild)
        assertNull(card.maxBuild)
        assertEquals(false, card.dismissible)
        assertEquals(setOf("in"), card.countries)
        assertEquals(setOf("en", "hi"), card.languages)
    }

    @Test
    fun `each broken card is skipped, the good ones stay in order, and fallbacks apply`() {
        val cards = listOf(
            card("ok-first"),
            card("Bad_Id"),
            card("rev-zero", rev = "0"),
            card("rev-text", rev = "\"1\""),
            card("unknown-place", place = "\"home_bottom\""),
            card("no-english", title = """{"de":"Hallo"}"""),
            card("long-title", title = """{"en":"${"x".repeat(61)}"}"""),
            card("long-body", extra = """"body":{"en":"${"x".repeat(161)}"}"""),
            card("other-host", extra = """"image":{"url":"https://example.com/a.webp","aspectRatio":2}"""),
            card("tall-image", extra = """"image":{"url":"https://boxlore.in/a.webp","aspectRatio":0.5}"""),
            card("ends-first", starts = "2026-12-10T00:00:00Z", ends = "2026-12-01T00:00:00Z"),
            card("no-offset", starts = "2026-12-01T00:00:00"),
            card("too-long", starts = "2026-01-01T00:00:00Z", ends = "2026-06-01T00:00:00Z"),
            card("crossed-builds", extra = """"minBuild":40,"maxBuild":39"""),
            card("bad-country", extra = """"countries":["IND"]"""),
            card("text-flag", extra = """"dismissible":"no""""),
            card("three-buttons", extra = """"buttons":[$BUTTON,$BUTTON,$BUTTON]"""),
            card("odd-look", extra = """"style":"hero","color":"neon","buttons":[{"label":{"en":"Go"},"link":"boxlore://explore"},{"label":{"en":"${"x".repeat(25)}"},"link":"home"}]"""),
            card("ok-first", place = "\"settings\""),
            card("ok-last"),
        )

        val parsed = ServerCardsParser.parse(document(cards.joinToString(",")))!!.cards

        assertEquals(listOf("ok-first", "odd-look", "ok-last"), parsed.map { it.id })
        assertEquals(ServerCardPlace.HOME_TOP, parsed.first().place, "a repeated id keeps its first card")
        val oddLook = parsed[1]
        assertEquals(ServerCardColor.SURFACE, oddLook.color)
        assertEquals(listOf("boxlore://explore"), oddLook.buttons.map { it.link }, "a label past 24 characters drops its button")
        assertTrue(oddLook.dismissible)
        // Instants far enough apart to wrap a plain subtraction into a short window.
        val wraps = card("wraps-around", starts = "-292275055-05-16T16:47:04.192Z", ends = "+292278994-08-17T07:12:55.807Z")
        assertTrue(ServerCardsParser.parse(document(wraps))!!.cards.isEmpty())
    }

    @Test
    fun `a document reads at most 20 cards, another schema has none, and anything else is no document`() {
        val many = (1..25).joinToString(",") { card("card-$it") }

        assertEquals(ServerCardsParser.MAX_CARDS, ServerCardsParser.parse(document(many))!!.cards.size)
        assertEquals(emptyList<ServerCardSpec>(), ServerCardsParser.parse("""{"schema":2,"cards":[${card("ok-card")}]}""")!!.cards)
        assertNull(ServerCardsParser.parse("<html>"))
        assertNull(ServerCardsParser.parse("""{"cards":[]}"""))
        assertTrue(ServerCardsParser.parse("""{"schema":1,"cards":[],"validUntil":"2026-12-13T10:00:00Z","degraded":true}""")!!.degraded)
    }

    companion object {
        const val BUTTON = """{"label":{"en":"Open"},"link":"boxlore://yearinreview"}"""

        val FULL_CARD = """
            {"id":"yir-2026","rev":2,"place":"home_top","style":"standard","color":"tertiary",
             "title":{"en":"Your year in boxlore is ready","de":"Dein Jahr"},"body":{"en":"Two minutes, one story."},
             "image":{"url":"https://assets.boxlore.in/cards/yir-2026/card.webp","aspectRatio":1.7778},
             "buttons":[$BUTTON],"startsAt":"2026-12-01T00:00:00+05:30","endsAt":"2026-12-31T23:59:00+05:30",
             "minBuild":36,"maxBuild":null,"dismissible":false,"countries":["IN"],"languages":["en","HI"],"future":{"x":1}}
        """.trimIndent()

        fun document(cards: String) = """{"schema":1,"cards":[$cards],"validUntil":"2026-12-13T10:00:00Z"}"""

        @Suppress("LongParameterList")
        fun card(
            id: String,
            rev: String = "1",
            place: String = "\"home_top\"",
            title: String = """{"en":"Title"}""",
            starts: String = "2026-12-01T00:00:00Z",
            ends: String = "2026-12-31T00:00:00Z",
            extra: String? = null,
        ) = """{"id":"$id","rev":$rev,"place":$place,"title":$title,"startsAt":"$starts","endsAt":"$ends"${extra?.let { ",$it" }.orEmpty()}}"""
    }
}
