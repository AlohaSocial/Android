// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.endpoints

import java.io.File
import kotlinx.serialization.builtins.serializer
import social.aloha.core.model.AccountStatistics
import social.aloha.core.model.ImportJob
import social.aloha.core.model.MigrationAnnouncement
import social.aloha.core.model.MigrationListKind
import social.aloha.core.model.MigrationLookup
import social.aloha.core.model.MigrationReport
import social.aloha.core.model.MoveInCandidate
import social.aloha.core.model.MoveStatus
import social.aloha.core.model.VideoChannel
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Authentication
import social.aloha.core.network.Body
import social.aloha.core.network.Endpoint
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.Part
import social.aloha.core.network.QueryItem
import social.aloha.core.network.decoding.ListOrMemberSerializer
import social.aloha.core.network.dto.ImportJobDto
import social.aloha.core.network.dto.InspectedDto
import social.aloha.core.network.dto.MigrationAnnouncementDto
import social.aloha.core.network.dto.MigrationLookupSerializer
import social.aloha.core.network.dto.MigrationReportSerializer
import social.aloha.core.network.dto.MoveStatusDto
import social.aloha.core.network.dto.QueuedImportDto
import social.aloha.core.network.dto.StatisticsDto
import social.aloha.core.network.dto.VideoChannelDto
import social.aloha.core.network.dto.toDomain
import social.aloha.core.network.flagQuery
import social.aloha.core.network.repeatedQuery
import social.aloha.core.network.request

private fun Boolean.asFlag(): String = if (this) "1" else "0"

private const val ZIP = "application/zip"
private const val CSV = "text/csv"
private val SESSION_OR_TOKEN = Authentication.SessionOrBearer
private val SESSION = Authentication.NextcloudSession

/**
 * The account to keep or take to another server. Routes taking the session or the token, and downloads
 * rather than JSON, so they are for `ApiClient.download`.
 */
public object ExportEndpoints {
    /** The whole account as a Mastodon-style archive: a zip of the actor, its posts and its media. */
    public fun archive(): Endpoint =
        Endpoint("api/v1/migration/export", authentication = Authentication.SessionOrBearer)

    /** One of the account's lists as the CSV other servers import, without the whole archive. */
    public fun list(kind: MigrationListKind): Endpoint =
        Endpoint("api/v1/migration/export/${kind.wire}", authentication = Authentication.SessionOrBearer)
}

private fun upload(
    path: String,
    file: File,
    fileName: String,
    mimeType: String,
    query: List<QueryItem> = emptyList(),
) = Endpoint(
    path,
    HttpMethod.POST,
    query = query,
    body = Body.Multipart(listOf(Part.FileContent("file", file, fileName, mimeType))),
    authentication = SESSION_OR_TOKEN,
)

/** Files from another server that Aloha Social queues and works through in the background. */
public object ImportEndpoints {
    /** Queues a list from another server's CSV; the server answers with the import it queued. */
    public fun list(kind: MigrationListKind, csv: File, fileName: String): ApiRequest<ImportJob> =
        queued(upload("api/v1/migration/${kind.importPath}", csv, fileName, CSV))

    public fun posts(archive: File, fileName: String, fetchMedia: Boolean): ApiRequest<ImportJob> = queued(
        upload("api/v1/migration/posts", archive, fileName, ZIP, listOf(QueryItem("fetch_media", fetchMedia.asFlag()))),
    )

    /** The imports the account asked for, newest first. */
    public fun all(): ApiRequest<List<ImportJob>> =
        imports(Endpoint("api/v1/migration/imports", authentication = SESSION_OR_TOKEN))

    /** Takes finished import [id] off the list, answering with what is left; one still running is not found. */
    public fun dismiss(id: String): ApiRequest<List<ImportJob>> =
        imports(Endpoint("api/v1/migration/imports/$id", HttpMethod.DELETE, authentication = SESSION_OR_TOKEN))

    private fun imports(endpoint: Endpoint): ApiRequest<List<ImportJob>> =
        request(endpoint, ListOrMemberSerializer(ImportJobDto.serializer(), "imports")) { jobs ->
            jobs.map { it.toDomain() }
        }

    private fun queued(endpoint: Endpoint): ApiRequest<ImportJob> =
        request(endpoint, QueuedImportDto.serializer()) { it.job.toDomain() }
}

/** Taking the account somewhere else, or bringing one here. */
public object MigrationEndpoints {
    private fun report(endpoint: Endpoint): ApiRequest<MigrationReport> =
        request(endpoint, MigrationReportSerializer) { it }

    private fun aliases(endpoint: Endpoint): ApiRequest<List<String>> =
        request(endpoint, ListOrMemberSerializer(String.serializer(), "aliases")) { it }

    /** The whole account from another server's archive: profile, posts, media, relationships. */
    public fun importArchive(archive: File, fileName: String): ApiRequest<MigrationReport> =
        report(upload("api/v1/migration/import", archive, fileName, ZIP))

    /** One video, by its address on another server. */
    public fun importVideo(url: String, fetchMedia: Boolean): ApiRequest<MigrationReport> = report(
        Endpoint(
            "api/v1/migration/video",
            HttpMethod.POST,
            body = Body.Form(listOf(QueryItem("url", url), QueryItem("fetch_media", fetchMedia.asFlag()))),
        ),
    )

    /** Candidate handles pulled out of an Instagram archive. */
    public fun instagramPeople(archive: File, fileName: String): ApiRequest<List<String>> = request(
        upload("api/v1/migration/people", archive, fileName, ZIP),
        ListOrMemberSerializer(String.serializer(), "handles"),
    ) { it }

    /** Which of [handles] exist somewhere. */
    public fun findPeople(handles: List<String>): ApiRequest<MigrationLookup> = request(
        Endpoint("api/v1/migration/people/find", HttpMethod.POST, body = Body.Form(repeatedQuery("handles", handles))),
        MigrationLookupSerializer,
    ) { it }

    /** What to paste into the old server's "move to" box. */
    public fun announcement(): ApiRequest<MigrationAnnouncement> = request(
        Endpoint("api/v1/migration/announcement", authentication = SESSION),
        MigrationAnnouncementDto.serializer(),
    ) { it.toDomain() }

    public fun aliases(): ApiRequest<List<String>> =
        aliases(Endpoint("api/v1/migration/aliases", authentication = SESSION))

    public fun addAlias(alias: String): ApiRequest<List<String>> = aliases(
        Endpoint(
            "api/v1/migration/aliases",
            HttpMethod.POST,
            body = Body.Form(listOf(QueryItem("alias", alias))),
            authentication = SESSION,
        ),
    )

    /** The alias rides in the query: a DELETE with a body is dropped by some of the proxies a Nextcloud sits behind. */
    public fun removeAlias(alias: String): ApiRequest<List<String>> = aliases(
        Endpoint(
            "api/v1/migration/aliases",
            HttpMethod.DELETE,
            query = listOf(QueryItem("alias", alias)),
            authentication = SESSION,
        ),
    )

    /** Whether the account moved away; moving away itself asks for the password, so the web does it. */
    public fun moveStatus(): ApiRequest<MoveStatus> =
        request(Endpoint("api/v1/migration/move", authentication = SESSION), MoveStatusDto.serializer()) {
            it.toDomain()
        }

    /** The account at [handle] elsewhere, and how much of it moving here can copy. */
    public fun inspectMoveIn(handle: String): ApiRequest<MoveInCandidate> = request(
        Endpoint(
            "api/v1/migration/move-in/inspect",
            HttpMethod.POST,
            body = Body.Form(listOf(QueryItem("handle", handle))),
            authentication = SESSION_OR_TOKEN,
        ),
        InspectedDto.serializer(),
    ) { it.toDomain() }

    /** Moves here from [handle]: sets the alias and queues following its follows and copying its posts. */
    public fun moveIn(handle: String, follows: Boolean, posts: Boolean): ApiRequest<ImportJob> = request(
        Endpoint(
            "api/v1/migration/move-in",
            HttpMethod.POST,
            body = Body.Form(
                listOf(
                    QueryItem("handle", handle),
                    QueryItem("follows", follows.asFlag()),
                    QueryItem("posts", posts.asFlag()),
                ),
            ),
            authentication = SESSION_OR_TOKEN,
        ),
        QueuedImportDto.serializer(),
    ) { it.job.toDomain() }
}

/** The reader's own numbers; routes taking the session or the token. */
public object StatisticsEndpoints {
    /** The same numbers over [days] (0 for everything) as a CSV; a download, so `ApiClient.download`. */
    public fun export(days: Int): Endpoint = Endpoint(
        "api/v1/statistics/export",
        query = listOf(QueryItem("days", days.toString())),
        authentication = Authentication.SessionOrBearer,
    )

    /** [days] 0 means everything; [fresh] bypasses the server's cache. */
    public fun overview(days: Int, fresh: Boolean = false): ApiRequest<AccountStatistics> = request(
        Endpoint(
            "api/v1/statistics",
            query = listOf(QueryItem("days", days.toString())) + flagQuery("fresh", fresh),
            authentication = Authentication.SessionOrBearer,
        ),
        StatisticsDto.serializer(),
    ) { it.toDomain() }
}

/** The reader's video channels, PeerTube's `Group`. Session or token; every answer is `{channels: [...]}`. */
public object ChannelEndpoints {
    private fun channels(endpoint: Endpoint): ApiRequest<List<VideoChannel>> =
        request(endpoint, ListOrMemberSerializer(VideoChannelDto.serializer(), "channels")) { list ->
            list.map { it.toDomain() }
        }

    public fun all(): ApiRequest<List<VideoChannel>> =
        channels(Endpoint("api/v1/channels", authentication = Authentication.SessionOrBearer))

    public fun create(handle: String, name: String, description: String): ApiRequest<List<VideoChannel>> = channels(
        Endpoint(
            "api/v1/channels",
            HttpMethod.POST,
            body = Body.Form(
                listOf(QueryItem("handle", handle), QueryItem("name", name), QueryItem("description", description)),
            ),
            authentication = Authentication.SessionOrBearer,
        ),
    )

    public fun update(id: String, name: String, description: String): ApiRequest<List<VideoChannel>> = channels(
        Endpoint(
            "api/v1/channels/$id",
            HttpMethod.PUT,
            body = Body.Form(listOf(QueryItem("name", name), QueryItem("description", description))),
            authentication = Authentication.SessionOrBearer,
        ),
    )
}
