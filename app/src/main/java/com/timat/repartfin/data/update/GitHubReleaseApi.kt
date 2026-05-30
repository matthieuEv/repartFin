package com.timat.repartfin.data.update

import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Headers

interface GitHubReleaseApi {
    @Headers(
        "Accept: application/vnd.github+json",
        "User-Agent: repartFin-Android",
        "X-GitHub-Api-Version: 2022-11-28",
    )
    @GET("repos/matthieuEv/repartFin/releases/latest")
    suspend fun latestRelease(): GitHubReleaseResponse
}

data class GitHubReleaseResponse(
    @SerializedName("tag_name")
    val tagName: String? = null,
    @SerializedName("html_url")
    val htmlUrl: String? = null,
)
