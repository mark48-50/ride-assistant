package com.example.rideassistant.domain

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** The domain package must stay free of the Android platform so it runs on a plain JVM. */
class DomainPurityTest {
    @Test
    fun domainSourcesDoNotReferenceAndroid() {
        val dir = File(requireNotNull(System.getProperty("project.dir")), "src/main/java/com/example/rideassistant/domain")
        val files = dir.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.toList()
        assertTrue("No domain sources found in $dir", files.size >= 10)
        val offenders = files.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (Regex("""\bandroidx?\.""").containsMatchIn(line) || line.contains("import android"))
                    "${file.name}:${index + 1}: $line" else null
            }
        }
        assertTrue("Android references in domain: $offenders", offenders.isEmpty())
    }
}
