package com.example.appletvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Version comparison and GitHub release parsing for the updater. */
class UpdateTest {

    @Test
    fun comparesDottedVersions() {
        assertTrue(Versions.isNewer("0.9.7", "0.9.6"))
        assertTrue(Versions.isNewer("v1.0.0", "0.99.99"))
        assertTrue(Versions.isNewer("0.10.0", "0.9.9"))
        assertFalse(Versions.isNewer("0.9.6", "0.9.6"))
        assertFalse(Versions.isNewer("0.9.5", "0.9.6"))
        assertEquals(0, Versions.compare("v0.9.6", "0.9.6"))
    }

    @Test
    fun parsesTheLatestReleaseApk() {
        val body = """
            {
              "tag_name": "v0.9.7",
              "assets": [
                {
                  "name": "notes.txt",
                  "browser_download_url": "https://example.com/notes.txt",
                  "size": 1
                },
                {
                  "name": "atv-remote-0.9.7.apk",
                  "browser_download_url": "https://example.com/app.apk",
                  "size": 123,
                  "digest": "sha256:abc"
                }
              ]
            }
        """.trimIndent()

        val info = GitHubUpdates.parseRelease(body)
        assertEquals("0.9.7", info.version)
        assertEquals("https://example.com/app.apk", info.url)
        assertEquals(123L, info.size)
        assertEquals("abc", info.sha256)
    }
}
