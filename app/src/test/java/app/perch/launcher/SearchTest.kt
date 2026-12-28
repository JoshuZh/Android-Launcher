package app.perch.launcher

import android.content.pm.ApplicationInfo
import app.perch.launcher.apps.Categorizer
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.Category
import app.perch.launcher.data.Usage
import app.perch.launcher.search.Calculator
import app.perch.launcher.search.Search
import app.perch.launcher.ui.letterOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private val apps = listOf("Google Maps", "Gmail", "Messages", "Camera", "Calculator", "Calendar", "WhatsApp", "Play Store", "Pokémon GO", "YouTube Music")
    private fun find(query: String, use: Map<String, Double> = emptyMap()) = Search.rank(query, apps, { it }, { use[it] ?: 0.0 })

    @Test fun `finds by prefix, word, initials, accents and gaps`() {
        assertEquals("Gmail", find("gm").first())
        assertEquals("Google Maps", find("maps").first())
        assertEquals("YouTube Music", find("ym").first())
        assertEquals("Pokémon GO", find("pokemon").first())
        assertEquals("WhatsApp", find("whats app").first())
        assertEquals("Play Store", find("playstore").first())
    }

    @Test fun `forgives one typo`() {
        assertEquals("Camera", find("camrea").first())
        assertEquals("Messages", find("mesages").first())
        assertEquals("Calendar", find("calender").first())
        assertTrue(find("xyzzy").isEmpty())
        assertTrue(find("  ").isEmpty())
    }

    @Test fun `prefers apps you open more`() {
        assertEquals("Calendar", find("cal").first())
        assertEquals("Calculator", find("cal", mapOf("Calculator" to 12.0)).first())
    }

    @Test fun `use fades over weeks`() {
        val key = AppKey("a", "b", 0)
        val week = 7 * 24 * 3600 * 1000L
        val usage = Usage().opened(key, 0).opened(key, 0)
        assertEquals(2.0, usage.score(key, 0), 1e-9)
        assertEquals(1.0, usage.score(key, week), 1e-9)
    }

    @Test fun `does sums in the right order`() {
        assertEquals("14", Calculator.evaluate("2+3*4"))
        assertEquals("20", Calculator.evaluate("(2 + 3) * 4"))
        assertEquals("0.3", Calculator.evaluate("0.1+0.2"))
        assertEquals("-4", Calculator.evaluate("-2^2"))
        assertEquals("30", Calculator.evaluate("200*15%"))
        assertEquals("2500", Calculator.evaluate("1,250x2"))
        assertEquals("0.333333333333", Calculator.evaluate("1/3"))
    }

    @Test fun `ignores what is not a sum`() {
        listOf("1/0", "2+", "hello", "42", "-5", "(1+2", "1..2+3", "9^99999", "fox+1").forEach { assertNull(it, Calculator.evaluate(it)) }
    }

    @Test fun `sorts apps into categories`() {
        fun of(pkg: String, label: String, declared: Int = ApplicationInfo.CATEGORY_UNDEFINED) = Categorizer.categorize(pkg, label, declared)
        assertEquals(Category.COMMUNICATION, of("com.whatsapp", "WhatsApp", ApplicationInfo.CATEGORY_SOCIAL))
        assertEquals(Category.GAMES, of("com.nianticlabs.pokemongo", "Pokémon GO", ApplicationInfo.CATEGORY_GAME))
        assertEquals(Category.PHOTOS, of("com.oem.app", "Camera"))
        assertEquals(Category.MEDIA, of("com.unknown.thing", "Thing", ApplicationInfo.CATEGORY_VIDEO))
        assertEquals(Category.TOOLS, of("com.unknown.thing", "Thing"))
        assertEquals("whole words only", Category.TOOLS, of("com.x.payload", "Smartphonetics"))
    }

    @Test fun `files apps under letters`() {
        assertEquals(listOf('G', 'E', '#', '#'), listOf("gmail", "Éclair", "1Password", "…").map(::letterOf))
    }
}
