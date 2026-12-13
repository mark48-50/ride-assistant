package com.example.rideassistant.domain

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Differential test against the committed golden master. The expected files were written by
 * the Java harness and are read-only here. Lines must match exactly, which is stricter than the
 * one-ULP allowance the migration plan permits.
 */
class GoldenMasterTest {
    private val golden = File(requireNotNull(System.getProperty("golden.dir")) { "golden.dir not set" })

    private fun check(dir: File, expectedAccepted: Int, expectedRejected: Int) {
        assertTrue("Missing fixtures in $dir", File(dir, "fixes.csv").isFile)
        val out = GoldenReplay.run(GoldenReplay.readFixes(File(dir, "fixes.csv")))
        assertLines("ride-trace.txt", File(dir, "ride-trace.txt").readLines(), out.ride)
        assertLines("gauge-trace.txt", File(dir, "gauge-trace.txt").readLines(), out.gauge)
        assertLines("summary.txt", File(dir, "summary.txt").readLines(), out.summary)
        val total = out.summary[0]
        assertEquals(
            "fixes_total=${expectedAccepted + expectedRejected} accepted=$expectedAccepted rejected=$expectedRejected",
            total,
        )
    }

    private fun assertLines(name: String, expected: List<String>, actual: List<String>) {
        assertEquals("$name line count", expected.size, actual.size)
        for (i in expected.indices) {
            assertEquals("$name line ${i + 1}", expected[i], actual[i])
        }
    }

    @Test
    fun mainScenarioMatchesJavaGoldenMaster() = check(golden, expectedAccepted = 166, expectedRejected = 6)

    @Test
    fun compatScenarioMatchesJavaGoldenMaster() {
        val dir = File(golden, "compat")
        val rows = GoldenReplay.readFixes(File(dir, "fixes.csv"))
        check(dir, expectedAccepted = rows.size, expectedRejected = 0)
    }
}
