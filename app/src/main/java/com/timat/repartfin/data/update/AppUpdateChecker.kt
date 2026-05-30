package com.timat.repartfin.data.update

class AppUpdateChecker(
    private val api: GitHubReleaseApi,
) {
    suspend fun checkForUpdate(currentVersionName: String): AppUpdateResult {
        return runCatching {
            val release = api.latestRelease()
            val latestVersion = SemanticVersion.parse(release.tagName)
                ?: return AppUpdateResult.Unavailable
            val currentVersion = SemanticVersion.parse(currentVersionName)
                ?: return AppUpdateResult.Unavailable
            val releaseUrl = release.htmlUrl?.takeIf { it.isNotBlank() }
                ?: return AppUpdateResult.Unavailable

            if (latestVersion > currentVersion) {
                AppUpdateResult.UpdateAvailable(
                    latestVersionName = release.tagName.orEmpty(),
                    releaseUrl = releaseUrl,
                )
            } else {
                AppUpdateResult.UpToDate
            }
        }.getOrElse {
            AppUpdateResult.Unavailable
        }
    }
}

sealed interface AppUpdateResult {
    data class UpdateAvailable(
        val latestVersionName: String,
        val releaseUrl: String,
    ) : AppUpdateResult

    data object UpToDate : AppUpdateResult
    data object Unavailable : AppUpdateResult
}

data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int {
        return compareValuesBy(
            this,
            other,
            SemanticVersion::major,
            SemanticVersion::minor,
            SemanticVersion::patch,
        )
    }

    companion object {
        private val VersionRegex = Regex("""^v?(\d+)\.(\d+)\.(\d+)(?:[-+].*)?$""")

        fun parse(value: String?): SemanticVersion? {
            val match = value
                ?.trim()
                ?.let(VersionRegex::matchEntire)
                ?: return null
            return SemanticVersion(
                major = match.groupValues[1].toInt(),
                minor = match.groupValues[2].toInt(),
                patch = match.groupValues[3].toInt(),
            )
        }
    }
}
