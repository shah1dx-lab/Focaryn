package dev.focaryn

import dev.focaryn.ui.AgreementText
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class AgreementPureTest {
    @Test
    fun versionAndCountdown() {
        assertTrue(AgreementText.VERSION > 0)
        assertEquals(60, AgreementText.COUNTDOWN_SEC)
    }

    @Test
    fun keyWordsArePresent() {
        val t = AgreementText.fullText().lowercase()
        for (w in listOf("factory reset", "permanent", "source-available", "not open source", "liable", "device owner", "no warranty", "18")) {
            assertTrue("missing: $w", t.contains(w))
        }
        assertTrue(t.contains(AgreementText.REPO_URL.lowercase()))
        assertTrue(AgreementText.CHECK_TEXT.contains("factory reset"))
    }

    @Test
    fun sectionsAreNumberedInOrder() {
        AgreementText.sections.forEachIndexed { i, s -> assertTrue(s.title.startsWith("${i + 1}. ")) }
        assertEquals(9, AgreementText.sections.size)
    }

    private fun manifest(): File? {
        val env = System.getenv("FOCARYN_MANIFEST")
        val candidates = listOfNotNull(env, "src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml", "../app/src/main/AndroidManifest.xml")
        return candidates.map { File(it) }.firstOrNull { it.isFile }
    }

    @Test
    fun everyManifestPermissionIsExplained() {
        val f = manifest()
        assumeTrue("manifest not found from this working directory", f != null)
        val names = Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(f!!.readText()).map { it.groupValues[1] }.toList()
        assertTrue(names.size >= 10)
        for (n in names) {
            val short = n.substringAfterLast('.')
            assertTrue("permission not explained: $n", AgreementText.permissionRows.any { it.first.contains(short) })
        }
    }

    @Test
    fun everyListedNetworkHostIsInTheText() {
        val t = AgreementText.fullText()
        for (h in listOf("api.drand.sh", "api2.drand.sh", "api3.drand.sh", "drand.cloudflare.com", "api.drand.secureweb3.com",
            "search.f-droid.org", "ws75.aptoide.com", "www.wikidata.org", "icons.duckduckgo.com", "www.oggy-oggy.com", "play.google.com")) {
            assertTrue("host not listed: $h", t.contains(h))
        }
    }
}
