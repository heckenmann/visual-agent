/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.update

import de.heckenmann.danny.agent.provider.ServerTrustManagerProvider
import de.heckenmann.danny.agent.provider.resolveSslContext
import de.heckenmann.danny.branding.APP_NAME
import de.heckenmann.danny.protocol.ProjectMetadata
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.http.MediaType
import org.springframework.http.client.reactive.JdkClientHttpConnector
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.util.UriUtils
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.io.IOException
import java.net.http.HttpClient
import java.nio.charset.StandardCharsets
import java.time.Duration

/** Release metadata consumed from the GitHub Releases API. */
internal data class GitHubRelease(
    /** Exact Git tag used to identify the release. */
    val tagName: String,
    /** Display title, when supplied by GitHub. */
    val name: String?,
    /** Release notes as supplied by GitHub. */
    val body: String?,
    /** Public web page for the release, when available. */
    val htmlUrl: String?,
    /** Publication timestamp reported by GitHub. */
    val publishedAt: String?,
    /** Creation timestamp reported by GitHub. */
    val createdAt: String?,
    /** Whether GitHub flags the release as a draft. */
    val draft: Boolean,
    /** Whether GitHub flags the release as a prerelease. */
    val prerelease: Boolean,
    /** Downloadable files attached to the release. */
    val assets: List<GitHubReleaseAsset>,
)

/** Release asset metadata returned by GitHub. */
internal data class GitHubReleaseAsset(
    /** Filename used to match the package format and platform. */
    val name: String,
    /** Expected download length in bytes. */
    val sizeBytes: Long,
    /** Digest supplied by GitHub, including its algorithm prefix when provided. */
    val digest: String?,
    /** Public download URL, or empty when not provided. */
    val downloadUrl: String = "",
)

/** Boundary for retrieving release metadata without coupling update selection to HTTP. */
internal interface GitHubReleaseClient {
    fun latestRelease(): Mono<GitHubRelease>

    fun releases(): Mono<List<GitHubRelease>>

    /** Retrieves one release by its exact Git tag. */
    fun releaseByTag(tagName: String): Mono<GitHubRelease> =
        releases()
            .flatMapMany { candidates -> Flux.fromIterable(candidates) }
            .filter { it.tagName == tagName }
            .next()

    /** Streams a release asset without buffering the complete file in memory. */
    fun download(asset: GitHubReleaseAsset): Flux<DataBuffer> =
        Flux.error(UnsupportedOperationException("Asset download is not configured"))
}

/** Public unauthenticated GitHub Releases API client for the Danny repository. */
@Component
internal class GitHubReleaseHttpClient(
    webClientOverride: WebClient? = null,
    serverTrustManagerProvider: ServerTrustManagerProvider? = null,
) : GitHubReleaseClient {
    private val webClient = webClientOverride ?: defaultWebClient(serverTrustManagerProvider)
    private val json = Json { ignoreUnknownKeys = true }

    override fun latestRelease(): Mono<GitHubRelease> =
        request("/releases/latest")
            .map { json.decodeFromString<GitHubReleasePayload>(it).toDomain() }

    override fun releases(): Mono<List<GitHubRelease>> =
        request("/releases?per_page=$MAX_RELEASES")
            .map { json.decodeFromString<List<GitHubReleasePayload>>(it).map(GitHubReleasePayload::toDomain) }

    override fun releaseByTag(tagName: String): Mono<GitHubRelease> =
        request("/releases/tags/${UriUtils.encodePathSegment(tagName, StandardCharsets.UTF_8)}")
            .map { json.decodeFromString<GitHubReleasePayload>(it).toDomain() }

    override fun download(asset: GitHubReleaseAsset): Flux<DataBuffer> =
        webClient
            .get()
            .uri(asset.downloadUrl)
            .accept(MediaType.APPLICATION_OCTET_STREAM)
            .header("User-Agent", USER_AGENT)
            .exchangeToFlux { response ->
                if (response.statusCode().is2xxSuccessful) {
                    response.bodyToFlux(DataBuffer::class.java)
                } else {
                    response
                        .releaseBody()
                        .thenMany(Flux.error(IOException("GitHub asset download failed")))
                }
            }

    private fun request(path: String): Mono<String> =
        webClient
            .get()
            .uri("$API_BASE_URL$path")
            .accept(MediaType.APPLICATION_JSON)
            .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
            .header("User-Agent", USER_AGENT)
            .exchangeToMono { response ->
                when {
                    response.statusCode().value() == 404 -> response.releaseBody().then(Mono.empty())
                    response.statusCode().is2xxSuccessful -> response.bodyToMono(String::class.java)
                    else ->
                        response
                            .releaseBody()
                            .then(Mono.error(IOException("GitHub release lookup failed")))
                }
            }

    private companion object {
        const val API_BASE_URL = "https://api.github.com/repos/${ProjectMetadata.PROJECT_OWNER}/${ProjectMetadata.REPOSITORY_NAME}"
        const val GITHUB_API_VERSION = "2026-03-10"
        const val MAX_RELEASES = 100
        const val USER_AGENT = "${APP_NAME}UpdateCheck/1.0"

        fun defaultWebClient(serverTrustManagerProvider: ServerTrustManagerProvider?): WebClient {
            val httpClient =
                HttpClient
                    .newBuilder()
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofMillis(CONNECT_TIMEOUT_MILLIS.toLong()))
                    .sslContext(serverTrustManagerProvider.resolveSslContext())
                    .build()
            return WebClient
                .builder()
                .clientConnector(JdkClientHttpConnector(httpClient).apply { setReadTimeout(Duration.ofSeconds(10)) })
                .build()
        }

        const val CONNECT_TIMEOUT_MILLIS = 5_000
    }
}

/**
 * The GitHub API response fields used to identify a release.
 */
@Serializable
private data class GitHubReleasePayload(
    /** Exact Git tag used to identify the release. */
    @SerialName("tag_name") val tagName: String,
    /** Display title, when supplied by GitHub. */
    val name: String? = null,
    /** Release notes as supplied by GitHub. */
    val body: String? = null,
    /** Public web page for the release, when available. */
    @SerialName("html_url") val htmlUrl: String? = null,
    /** Publication timestamp reported by GitHub. */
    @SerialName("published_at") val publishedAt: String? = null,
    /** Creation timestamp reported by GitHub. */
    @SerialName("created_at") val createdAt: String? = null,
    /** Whether GitHub flags the release as a draft. */
    val draft: Boolean = false,
    /** Whether GitHub flags the release as a prerelease. */
    val prerelease: Boolean = false,
    /** Downloadable files attached to the release. */
    val assets: List<GitHubReleaseAssetPayload> = emptyList(),
) {
    fun toDomain() =
        GitHubRelease(
            tagName,
            name,
            body,
            htmlUrl,
            publishedAt,
            createdAt,
            draft,
            prerelease,
            assets.map(GitHubReleaseAssetPayload::toDomain),
        )
}

/**
 * The GitHub API fields describing one downloadable release asset.
 */
@Serializable
private data class GitHubReleaseAssetPayload(
    /** Asset filename exposed by the REST API. */
    val name: String,
    /** Asset length in bytes, defaulting to zero when omitted. */
    val size: Long = 0,
    /** Optional digest as returned by the REST API. */
    val digest: String? = null,
    /** Public browser download URL, defaulting to empty when omitted. */
    @SerialName("browser_download_url") val downloadUrl: String = "",
) {
    fun toDomain() = GitHubReleaseAsset(name, size, digest, downloadUrl)
}
