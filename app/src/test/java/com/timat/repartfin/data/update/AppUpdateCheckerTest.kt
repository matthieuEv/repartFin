package com.timat.repartfin.data.update

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {
    @Test
    fun semanticVersionTreatsPrefixedAndPlainVersionsAsEqual() {
        assertEquals(
            SemanticVersion.parse("v1.2.3"),
            SemanticVersion.parse("1.2.3"),
        )
    }

    @Test
    fun semanticVersionComparesPatchVersions() {
        assertTrue(SemanticVersion.parse("v1.2.4")!! > SemanticVersion.parse("v1.2.3")!!)
    }

    @Test
    fun semanticVersionComparesMinorVersions() {
        assertTrue(SemanticVersion.parse("v1.3.0")!! > SemanticVersion.parse("v1.2.9")!!)
    }

    @Test
    fun invalidReleaseTagDoesNotTriggerUpdate() = runTest {
        val checker = AppUpdateChecker(
            FakeGitHubReleaseApi(
                response = GitHubReleaseResponse(
                    tagName = "latest",
                    htmlUrl = "https://github.com/matthieuEv/repartFin/releases/tag/v1.2.4",
                ),
            ),
        )

        assertEquals(AppUpdateResult.Unavailable, checker.checkForUpdate("v1.2.3"))
    }

    @Test
    fun missingReleaseTagDoesNotTriggerUpdate() = runTest {
        val checker = AppUpdateChecker(
            FakeGitHubReleaseApi(
                response = GitHubReleaseResponse(
                    tagName = null,
                    htmlUrl = "https://github.com/matthieuEv/repartFin/releases/tag/v1.2.4",
                ),
            ),
        )

        assertEquals(AppUpdateResult.Unavailable, checker.checkForUpdate("v1.2.3"))
    }

    @Test
    fun newerReleaseReturnsUpdateAvailable() = runTest {
        val checker = AppUpdateChecker(
            FakeGitHubReleaseApi(
                response = GitHubReleaseResponse(
                    tagName = "v1.2.4",
                    htmlUrl = "https://github.com/matthieuEv/repartFin/releases/tag/v1.2.4",
                ),
            ),
        )

        val result = checker.checkForUpdate("v1.2.3")

        assertEquals(
            AppUpdateResult.UpdateAvailable(
                latestVersionName = "v1.2.4",
                releaseUrl = "https://github.com/matthieuEv/repartFin/releases/tag/v1.2.4",
            ),
            result,
        )
    }

    @Test
    fun sameReleaseReturnsUpToDate() = runTest {
        val checker = AppUpdateChecker(
            FakeGitHubReleaseApi(
                response = GitHubReleaseResponse(
                    tagName = "v1.2.3",
                    htmlUrl = "https://github.com/matthieuEv/repartFin/releases/tag/v1.2.3",
                ),
            ),
        )

        assertEquals(AppUpdateResult.UpToDate, checker.checkForUpdate("1.2.3"))
    }

    @Test
    fun apiFailureReturnsUnavailable() = runTest {
        val checker = AppUpdateChecker(
            FakeGitHubReleaseApi(error = IllegalStateException("network failed")),
        )

        assertEquals(AppUpdateResult.Unavailable, checker.checkForUpdate("v1.2.3"))
    }
}

private class FakeGitHubReleaseApi(
    private val response: GitHubReleaseResponse? = null,
    private val error: Throwable? = null,
) : GitHubReleaseApi {
    override suspend fun latestRelease(): GitHubReleaseResponse {
        error?.let { throw it }
        return checkNotNull(response)
    }
}
