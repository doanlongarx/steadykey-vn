package com.steadykey.vn.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubAppUpdaterTest {

    @Test
    fun testCompareVersionsNewer() {
        assertTrue(GitHubAppUpdater.compareVersions("v0.2.0", "0.1.0") > 0)
        assertTrue(GitHubAppUpdater.compareVersions("v0.2.0", "0.1.0-stage1") > 0)
        assertTrue(GitHubAppUpdater.compareVersions("0.2.1", "0.2.0") > 0)
        assertTrue(GitHubAppUpdater.compareVersions("v1.0.0", "0.9.9") > 0)
        assertTrue(GitHubAppUpdater.compareVersions("v0.2.0.1", "0.2.0") > 0)
    }

    @Test
    fun testCompareVersionsEqual() {
        assertEquals(0, GitHubAppUpdater.compareVersions("v0.2.0", "0.2.0"))
        assertEquals(0, GitHubAppUpdater.compareVersions("V0.2.0", "0.2.0-beta1"))
        assertEquals(0, GitHubAppUpdater.compareVersions("0.2", "0.2.0"))
    }

    @Test
    fun testCompareVersionsOlder() {
        assertTrue(GitHubAppUpdater.compareVersions("v0.1.9", "0.2.0") < 0)
        assertTrue(GitHubAppUpdater.compareVersions("0.1.0", "0.2.0") < 0)
    }
}
