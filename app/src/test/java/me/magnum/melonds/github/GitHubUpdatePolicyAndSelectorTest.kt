package me.magnum.melonds.github

import me.magnum.melonds.domain.model.Version
import me.magnum.melonds.github.dtos.AssetDto
import me.magnum.melonds.github.dtos.ReleaseDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class GitHubUpdatePolicyAndSelectorTest {

    @Test
    fun checkPolicy_respectsEnabledFlagAndOneHourCooldown() {
        val now = 10_000_000L
        assertFalse(GitHubUpdateCheckPolicy.shouldCheckProduction(enabled = false, lastCheckMillis = -1L, nowMillis = now))
        assertTrue(GitHubUpdateCheckPolicy.shouldCheckProduction(enabled = true, lastCheckMillis = -1L, nowMillis = now))

        val thirtyMinutesAgo = now - TimeUnit.MINUTES.toMillis(30)
        assertFalse(GitHubUpdateCheckPolicy.shouldCheckProduction(enabled = true, lastCheckMillis = thirtyMinutesAgo, nowMillis = now))

        val twoHoursAgo = now - TimeUnit.HOURS.toMillis(2)
        assertTrue(GitHubUpdateCheckPolicy.shouldCheckProduction(enabled = true, lastCheckMillis = twoHoursAgo, nowMillis = now))
    }

    @Test
    fun selector_respectsSkippedVersionUntilCleared() {
        val candidateVersion = Version(Version.ReleaseType.FINAL, 9, 1, 0)
        val installedVersion = Version(Version.ReleaseType.FINAL, 9, 0, 1)
        val release = ReleaseDto(
            tagName = "9.1.0",
            name = "STORM DS 9.1.0",
            body = "Release notes",
            prerelease = false,
            createdAt = "2026-12-01T10:00:00Z",
            publishedAt = "2026-12-01T10:00:00Z",
            htmlUrl = "https://github.com/ReiKatari/STORM_DS/releases/tag/9.1.0",
            assets = listOf(
                AssetDto(
                    id = 1L,
                    url = "https://github.com/ReiKatari/STORM_DS/releases/download/9.1.0/STORM_DS_9.1.0.apk",
                    name = "STORM_DS_9.1.0.apk",
                    contentType = "application/vnd.android.package-archive",
                    size = 75_000_000L,
                ),
            ),
        )

        val skippedResult = GitHubReleaseSelector.selectProduction(
            releases = listOf(release),
            currentVersion = installedVersion,
            channel = GitHubUpdateChannel.STABLE,
            skippedVersion = candidateVersion,
            preferLegacyApk = false,
        )
        assertNull(skippedResult)

        val clearedResult = GitHubReleaseSelector.selectProduction(
            releases = listOf(release),
            currentVersion = installedVersion,
            channel = GitHubUpdateChannel.STABLE,
            skippedVersion = null,
            preferLegacyApk = false,
        )
        assertNotNull(clearedResult)
        assertEquals(candidateVersion, clearedResult?.version)
    }

    @Test
    fun selector_preservesBothGitHubAndStormGamesWorldSourcesWithLowercaseUrl() {
        val currentVersion = Version(Version.ReleaseType.FINAL, 9, 1, 0)
        val githubRelease = ReleaseDto(
            tagName = "9.1.1",
            name = "STORM DS 9.1.1",
            body = "GitHub notes",
            prerelease = false,
            createdAt = "2026-12-01T12:00:00Z",
            publishedAt = "2026-12-01T12:00:00Z",
            htmlUrl = "https://github.com/ReiKatari/STORM_DS/releases/tag/9.1.1",
            assets = listOf(
                AssetDto(
                    id = 10L,
                    url = "https://github.com/ReiKatari/STORM_DS/releases/download/9.1.1/STORM_DS_9.1.1.apk",
                    name = "STORM_DS_9.1.1.apk",
                    contentType = APK_CONTENT_TYPE,
                    size = 80_000_000L,
                ),
            ),
        )
        val sgwRelease = ReleaseDto(
            tagName = "9.1.1",
            name = "STORM DS 9.1.1",
            body = "SGW notes",
            prerelease = false,
            createdAt = "2026-12-01T12:01:00Z",
            publishedAt = "2026-12-01T12:01:00Z",
            htmlUrl = "https://stormgamesworld.ru/programs?repo=STORM_DS&tag=9.1.1",
            assets = listOf(
                AssetDto(
                    id = 11L,
                    url = "https://stormgamesworld.ru/uploads/programs/storm_ds/STORM_DS_9.1.1.apk",
                    name = "STORM_DS_9.1.1.apk",
                    contentType = APK_CONTENT_TYPE,
                    size = 80_000_000L,
                ),
            ),
        )
        val sgwApiFallbackRelease = sgwRelease.copy(
            assets = listOf(
                AssetDto(
                    id = 12L,
                    url = "https://stormgamesworld.ru/api/programs/git?repo=STORM_DS&action=download_asset&releaseId=rel_1&assetId=asset_1",
                    name = "STORM_DS_9.1.1.apk",
                    contentType = APK_CONTENT_TYPE,
                    size = 80_000_000L,
                ),
            ),
        )

        val candidate = GitHubReleaseSelector.selectProduction(
            releases = listOf(githubRelease, sgwRelease),
            currentVersion = currentVersion,
            channel = GitHubUpdateChannel.STABLE,
            skippedVersion = null,
            preferLegacyApk = false,
        )
        assertNotNull(candidate)
        assertEquals(2, candidate?.mirrorSources?.size)
        assertTrue(candidate?.mirrorSources?.containsKey(UpdateDownloadSource.GITHUB) == true)
        assertTrue(candidate?.mirrorSources?.containsKey(UpdateDownloadSource.STORM_GAMES_WORLD) == true)

        val fallbackCandidate = GitHubReleaseSelector.selectProduction(
            releases = listOf(githubRelease, sgwApiFallbackRelease),
            currentVersion = currentVersion,
            channel = GitHubUpdateChannel.STABLE,
            skippedVersion = null,
            preferLegacyApk = false,
        )
        assertNotNull(fallbackCandidate)
        assertTrue(fallbackCandidate?.mirrorSources?.containsKey(UpdateDownloadSource.STORM_GAMES_WORLD) == true)
    }
}
