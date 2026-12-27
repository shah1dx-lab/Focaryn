package dev.focaryn

import dev.focaryn.ui.Help
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every (?) dot id used in the screens must have a help text. */
class HelpTest {
    private fun sourceDir(): File {
        // Gradle runs unit tests with the module folder (app/) as the working directory.
        val a = File("src/main/java/dev/focaryn")
        if (a.isDirectory) return a
        return File("app/src/main/java/dev/focaryn")
    }

    private val idPattern = Regex("""(?:HelpDot|WithHelp)\(\s*(?:helpId\s*=\s*)?"([a-z0-9_.]+)"""")
    private val argPattern = Regex("""helpId\s*=\s*"([a-z0-9_.]+)"""")

    @Test
    fun everyDotIdHasAText() {
        val root = sourceDir()
        assertTrue("source folder not found: " + root.absolutePath, root.isDirectory)
        val used = HashSet<String>()
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val text = f.readText()
            idPattern.findAll(text).forEach { used.add(it.groupValues[1]) }
            argPattern.findAll(text).forEach { used.add(it.groupValues[1]) }
        }
        assertTrue("no dot ids found; the test pattern is broken", used.isNotEmpty())
        val missing = used.filter { it !in Help.ids }
        assertTrue("help text missing for: $missing", missing.isEmpty())
    }

    @Test
    fun everyTextIsPlainAndShort() {
        for (id in Help.ids) {
            val t = Help.text(id)
            assertTrue("empty text for $id", t.isNotBlank())
            assertTrue("text too long for $id", t.length < 400)
        }
    }
}
