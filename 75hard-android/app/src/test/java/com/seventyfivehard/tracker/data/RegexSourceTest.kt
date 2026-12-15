package com.seventyfivehard.tracker.data

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Android's regex engine (ICU) is stricter than the JVM's that these tests run on: a bare "}" or
 * "{" outside a {n,m} count is a syntax error on the phone but fine here. Check every Regex("...")
 * in the app's source by Android's rule.
 */
class RegexSourceTest {
    @Test fun bracesAreEscapedForAndroid() {
        val root = listOf(File("src/main/java"), File(System.getProperty("baxmax.src", "")), File("../app/src/main/java"))
            .firstOrNull { it.isDirectory }
        assumeTrue("app sources not found from ${File(".").absolutePath}", root != null)
        val literal = Regex("""Regex\("((?:[^"\\]|\\.)*)"""")
        val bad = root!!.walk().filter { it.extension == "kt" }.flatMap { f ->
            literal.findAll(f.readText()).map { m -> f.name to m.groupValues[1] }
                .filter { (_, p) ->
                    // Source escapes: \\{ and \\} are escaped braces; {2} {2,} {2,5} are counts.
                    val rest = p.replace("\\\\{", "").replace("\\\\}", "").replace(Regex("""\{\d+(,\d*)?\}"""), "")
                    '{' in rest || '}' in rest
                }
        }.toList()
        assertTrue("Unescaped { or } in: $bad", bad.isEmpty())
    }

    @Test fun theCheckCatchesTheOldBug() {
        val p = "\\\\{(\\\\d+)}\$"
        val rest = p.replace("\\\\{", "").replace("\\\\}", "").replace(Regex("""\{\d+(,\d*)?\}"""), "")
        assertTrue('}' in rest)
    }
}
