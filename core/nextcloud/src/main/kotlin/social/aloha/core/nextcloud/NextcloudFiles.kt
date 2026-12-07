// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.nextcloud

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import social.aloha.core.datastore.TokenVault
import social.aloha.core.datastore.VaultKey
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiError
import social.aloha.core.network.ApiResult
import social.aloha.core.network.HttpExchange
import social.aloha.core.network.di.IoDispatcher

/** Where the server's preview of a file is, and the credential it asks for, which is kept out of [toString]. */
public class Preview(public val url: String, public val authorization: String) {
    override fun toString(): String = "Preview(url=$url)"
}

/**
 * A file to save in Nextcloud Files: [source] as [name] in [folder], a path from the root of the person's
 * files. A file over ten MiB goes in chunks gathered under [id], so asking again with the same id carries
 * on from the chunks already there.
 */
public class NextcloudUpload(
    public val folder: String,
    public val name: String,
    public val source: File,
    public val id: String,
)

/**
 * A person's Nextcloud Files, through the app password of the Nextcloud connection: listings, previews,
 * and saving a file. Not a WebDAV client: only what browsing and attaching need, as Nextcloud's own
 * clients talk to Files.
 *
 * The password goes out as HTTP Basic from the first request, not after a 401, and only to the
 * Nextcloud the account runs on; OkHttp drops it from a redirect to another host. Every failure is
 * an [ApiError]: not reachable, the password revoked ([ApiError.Unauthorised]), forbidden, or gone.
 */
@Singleton
public class NextcloudFiles @Inject constructor(
    private val exchange: HttpExchange,
    private val vault: TokenVault,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    // the user id behind each app password: WebDAV paths are made of it, and the login name may differ
    private val users = ConcurrentHashMap<String, String>()

    /** [folder], a path from the root of [account]'s files, `""` being the root, and what is in it. */
    public suspend fun list(account: SignedInAccount, folder: String): ApiResult<NextcloudFolder> =
        withSession(account) { session ->
            val url = DavPaths.file(session.filesRoot, folder, folder = true)
            if (url == null) ApiResult.Failure(ApiError.UnsafePath(folder)) else propfind(session, url, folder)
        }

    /**
     * The server's preview of [file], [edge] pixels across at least, cropped by whoever draws it; null
     * where the server has none or the Nextcloud is not connected. The etag is part of the address, so a
     * cached preview of an earlier version is never shown for an edited file.
     */
    public suspend fun preview(account: SignedInAccount, file: NextcloudFile, edge: Int): Preview? {
        val fileId = file.fileId?.takeIf { file.hasPreview } ?: return null
        val root = account.capabilities.nextcloudRoot.toHttpUrlOrNull() ?: return null
        val authorization = vault.get(VaultKey.AppPassword(account.id)) ?: return null
        val url = root.newBuilder()
            .addPathSegments("index.php/core/preview")
            .addQueryParameter("fileId", fileId.toString())
            .addQueryParameter("x", edge.toString())
            .addQueryParameter("y", edge.toString())
            .addQueryParameter("a", "1")
            .addQueryParameter("mode", "cover")
            .addQueryParameter("c", file.etag)
            .build()
        return Preview(url.toString(), authorization)
    }

    /**
     * Saves [upload] in [account]'s files and returns the path it was saved at: its name, or the first of
     * `name (2).ext`, `name (3).ext` and on that is free, since a file already there is never
     * overwritten. [onSent] hears how many bytes of the file have gone, and of how many.
     */
    public suspend fun upload(
        account: SignedInAccount,
        upload: NextcloudUpload,
        onSent: (sent: Long, total: Long) -> Unit,
    ): ApiResult<String> = withSession(account) { session -> DavUpload(exchange, session, upload, io, onSent).run() }

    /** Makes [folder], a path from the root of [account]'s files, and each folder above it that is missing. */
    public suspend fun makeFolders(account: SignedInAccount, folder: String): ApiResult<Unit> =
        withSession(account) { session ->
            val segments = DavPaths.segments(folder)
            if (segments == null) return@withSession ApiResult.Failure(ApiError.UnsafePath(folder))
            var made: ApiResult<Unit> = ApiResult.Success(Unit)
            for (depth in 1..segments.size) {
                val url = DavPaths.file(DavPaths.filesRoot(session.root, session.userId), segments.take(depth), true)
                made = exchange.exchange(session.request(url).method("MKCOL", null).build(), "MKCOL folder") {
                    if (it.isSuccessful || it.code == ALREADY_THERE) ApiResult.Success(Unit) else exchange.failure(it)
                }
                if (made is ApiResult.Failure) break
            }
            made
        }

    /** The text of the file at [path], a path from the root of [account]'s files. */
    public suspend fun read(account: SignedInAccount, path: String): ApiResult<String> =
        withFile(account, path) { session, url ->
            exchange.exchange(session.request(url).get().build(), "GET file") { response ->
                if (response.isSuccessful) {
                    ApiResult.Success(withContext(io) { response.body.string() })
                } else {
                    exchange.failure(response)
                }
            }
        }

    /**
     * Writes [text] as the file at [path], a path from the root of [account]'s files, replacing what is
     * there; the file's new etag, when the server gives one.
     */
    public suspend fun write(account: SignedInAccount, path: String, text: String, type: String): ApiResult<String?> =
        withFile(account, path) { session, url ->
            val request = session.request(url).put(text.toRequestBody(type.toMediaType())).build()
            exchange.exchange(request, "PUT file") { response ->
                if (response.isSuccessful) {
                    ApiResult.Success(response.header("ETag")?.removePrefix("W/")?.removeSurrounding("\""))
                } else {
                    exchange.failure(response)
                }
            }
        }

    /** Deletes the file at [path], a path from the root of [account]'s files; one already gone is deleted. */
    public suspend fun delete(account: SignedInAccount, path: String): ApiResult<Unit> =
        withFile(account, path) { session, url ->
            exchange.exchange(session.request(url).delete().build(), "DELETE file") { response ->
                if (response.isSuccessful ||
                    response.code == GONE
                ) {
                    ApiResult.Success(Unit)
                } else {
                    exchange.failure(response)
                }
            }
        }

    /**
     * Fetches the public file at [url] into [into], sending no credential with it; a file larger than
     * [limit] bytes is a failure, stopped once it gets there.
     */
    public suspend fun fetch(url: String, into: File, limit: Long = FETCH_LIMIT): ApiResult<Unit> {
        val address = url.toHttpUrlOrNull() ?: return ApiResult.Failure(ApiError.UnsafePath(url))
        return exchange.exchange(Request.Builder().url(address).build(), "GET original", untimed = true) { response ->
            if (!response.isSuccessful) {
                exchange.failure(response)
            } else {
                val copied = withContext(io) {
                    into.outputStream().use { response.body.byteStream().copyAtMost(it, limit) }
                }
                if (copied) ApiResult.Success(Unit) else ApiResult.Failure(ApiError.Transport(IOException(TOO_LARGE)))
            }
        }
    }

    /** Removes the chunks the upload [uploadId] gathered, once it will not be carried on. */
    public suspend fun abandon(account: SignedInAccount, uploadId: String) {
        withSession(account) { session ->
            val request = session.request(DavPaths.upload(session.root, session.userId, uploadId)).delete().build()
            exchange.exchange(request, "DELETE upload") { ApiResult.Success(Unit) }
        }
    }

    private suspend fun propfind(session: DavSession, url: HttpUrl, folder: String): ApiResult<NextcloudFolder> {
        val request = session.request(url)
            .header("Depth", "1")
            .method("PROPFIND", PROPFIND.toRequestBody(XML))
            .build()
        return exchange.exchange(request, "PROPFIND files") { response ->
            when (response.code) {
                MULTI_STATUS -> listing(response, session.filesRoot, folder, io)
                else -> exchange.failure(response)
            }
        }
    }

    /** [block] with the Nextcloud, the password and the user id [account]'s requests are made with. */
    private suspend fun <T> withSession(
        account: SignedInAccount,
        block: suspend (DavSession) -> ApiResult<T>,
    ): ApiResult<T> {
        val root = account.capabilities.nextcloudRoot.toHttpUrlOrNull()
        val authorization = vault.get(VaultKey.AppPassword(account.id))
        val session: ApiResult<DavSession> = when {
            root == null -> ApiResult.Failure(ApiError.NotFound)

            authorization == null -> ApiResult.Failure(ApiError.Unauthorised(message = null))

            else -> users[authorization]?.let { ApiResult.Success(DavSession(root, authorization, it)) }
                ?: lookUp(root, authorization)
        }
        return session.then { block(it) }
    }

    private suspend fun <T> withFile(
        account: SignedInAccount,
        path: String,
        block: suspend (DavSession, HttpUrl) -> ApiResult<T>,
    ): ApiResult<T> = withSession(account) { session ->
        val url = DavPaths.file(session.filesRoot, path)
        if (url == null) ApiResult.Failure(ApiError.UnsafePath(path)) else block(session, url)
    }

    /** Asks the Nextcloud whose user [authorization] is, once per password. */
    private suspend fun lookUp(root: HttpUrl, authorization: String): ApiResult<DavSession> {
        val request = Request.Builder()
            .url(root.newBuilder().addPathSegments("ocs/v2.php/cloud/user").addQueryParameter("format", "json").build())
            .header("Authorization", authorization)
            .header("OCS-APIRequest", "true")
            .header("Accept", "application/json")
            .build()
        return exchange.exchange(request, "GET cloud/user") { response ->
            val id = if (response.isSuccessful) userId(withContext(io) { response.body.string() }) else null
            when {
                !response.isSuccessful -> exchange.failure(response)
                id == null -> ApiResult.Failure(ApiError.Decoding("GET cloud/user", "no user id"))
                else -> ApiResult.Success(DavSession(root, authorization, id).also { users[authorization] = id })
            }
        }
    }

    private fun userId(body: String): String? = try {
        Json.parseToJsonElement(body).jsonObject["ocs"]?.jsonObject?.get("data")?.jsonObject?.get("id")
            ?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() && !DavPaths.isDotSegment(it) }
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        const val ALREADY_THERE = 405
        const val GONE = 404

        /** Only what a listing shows. */
        val PROPFIND = """
            <?xml version="1.0" encoding="UTF-8"?>
            <d:propfind xmlns:d="DAV:" xmlns:oc="http://owncloud.org/ns" xmlns:nc="http://nextcloud.org/ns">
              <d:prop>
                <d:resourcetype/>
                <d:getcontenttype/>
                <d:getlastmodified/>
                <d:getetag/>
                <oc:fileid/>
                <oc:size/>
                <oc:permissions/>
                <nc:has-preview/>
                <nc:is-encrypted/>
              </d:prop>
            </d:propfind>
        """.trimIndent()
    }
}

private const val FETCH_LIMIT = 512L * 1024 * 1024
private const val TOO_LARGE = "The original is larger than this app saves"

/** Copies this stream into [out] while it stays within [limit] bytes; false once it went past. */
private fun InputStream.copyAtMost(out: OutputStream, limit: Long): Boolean {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) return true
        total += read
        if (total > limit) return false
        out.write(buffer, 0, read)
    }
}
