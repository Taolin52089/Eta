package io.github.qilaiwing.eta.agent.common

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedInfrastructureIsolationTest {

    @Test
    fun commonSourcesDoNotDependOnFeaturePackagesOrAndroidUi() {
        val sourceRoot = listOf(
            File("src/main/kotlin/io/github/qilaiwing/eta/agent/common"),
            File("app/src/main/kotlin/io/github/qilaiwing/eta/agent/common"),
        ).firstOrNull { it.isDirectory }
            ?: error("Cannot locate agent/common source directory")

        val sourceFiles = sourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("agent/common must contain source files", sourceFiles.isNotEmpty())

        val forbiddenReferences = mapOf(
            "agent.manga" to Regex("""\bio\.github\.qilaiwing\.eta\.agent\.manga\b"""),
            "agent.pixiv" to Regex("""\bio\.github\.qilaiwing\.eta\.agent\.pixiv\b"""),
            "ui packages" to Regex("""\bio\.github\.qilaiwing\.eta\.ui\b"""),
            "Android Activity/Service" to Regex("""\bandroid\.app\.(?:Activity|Service|BroadcastReceiver)\b"""),
            "Compose UI" to Regex("""\bandroidx\.compose\b"""),
            "Android View/Widget" to Regex("""\bandroid\.(?:view|widget)\b"""),
        )

        sourceFiles.forEach { file ->
            val text = file.readText()
            forbiddenReferences.forEach { (label, regex) ->
                assertFalse(
                    "${file.name} must not reference $label in common infrastructure",
                    regex.containsMatchIn(text),
                )
            }
        }
    }
}
