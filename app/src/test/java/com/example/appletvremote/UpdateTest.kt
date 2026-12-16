package com.example.appletvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Version comparison for the updater.
 *
 * The release JSON parser is exercised on-device against the real GitHub API;
 * it is intentionally not unit-tested here because the JVM-only org.json test
 * dependency made CI depend on Maven Central availability.
 */
class UpdateTest {

    @Test
    fun comparesDottedVersions() {
        assertTrue(Versions.isNewer("0.9.7", "0.9.6"))
        assertTrue(Versions.isNewer("v1.0.0", "0.99.99"))
        assertTrue(Versions.isNewer("0.10.0", "0.9.9"))
        assertTrue(Versions.isNewer("1.0", "0.9.9"))
        assertTrue(Versions.isNewer("1.0.1", "1.0"))
        assertFalse(Versions.isNewer("0.9.6", "0.9.6"))
        assertFalse(Versions.isNewer("0.9.5", "0.9.6"))
        assertEquals(0, Versions.compare("v0.9.6", "0.9.6"))
    }
}
