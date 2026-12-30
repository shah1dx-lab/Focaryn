package dev.focaryn

import dev.focaryn.resolve.Candidate
import dev.focaryn.resolve.LogoSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Reading logo addresses out of the answers of Aptoide and the Play Store. */
class LogoPureTest {
    @Test
    fun aptoideAnswer() {
        assertEquals(
            "https://pool.img.aptoide.com/a.png",
            LogoSources.parseAptoideMeta("""{"info":{"status":"OK"},"data":{"icon":"https://pool.img.aptoide.com/a.png"}}"""),
        )
        assertEquals("", LogoSources.parseAptoideMeta("""{"data":{"icon":"http://plain.example/a.png"}}"""))
        assertEquals("", LogoSources.parseAptoideMeta("""{"info":{"status":"FAIL"}}"""))
        assertEquals("", LogoSources.parseAptoideMeta("not json"))
    }

    @Test
    fun playPage() {
        assertEquals(
            "https://play-lh.googleusercontent.com/abc=s192",
            LogoSources.parsePlayPage("""<head><meta property="og:image" content="https://play-lh.googleusercontent.com/abc"></head>"""),
        )
        assertEquals(
            "https://example.com/i.png?a=1&b=2",
            LogoSources.parsePlayPage("""<meta content="https://example.com/i.png?a=1&amp;b=2" property="og:image">"""),
        )
        assertEquals("", LogoSources.parsePlayPage("<html></html>"))
    }

    private fun app(name: String, icon: String) =
        Candidate(pkg = "x.y.z" + name.length, name = name, installed = false, source = "test", icon = icon)

    @Test
    fun bestNameWins() {
        val found = listOf(app("Orbot helper for Tor", "https://a/1"), app("Orbot", "https://a/2"), app("Orbot lite", ""))
        assertEquals("https://a/2", LogoSources.bestByName("orbot", found)?.icon)
        assertEquals("Omni Browser", LogoSources.bestByName("omni browser", listOf(app("Omni Browser", "https://a/3")))?.name)
        assertNull(LogoSources.bestByName("firefox", found))
        assertNull(LogoSources.bestByName("or", found))
    }
}
