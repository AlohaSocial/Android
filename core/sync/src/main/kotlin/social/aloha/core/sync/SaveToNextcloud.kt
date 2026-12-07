// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiResult
import social.aloha.core.nextcloud.NextcloudFiles

/**
 * Saves a post's media into the reader's own Nextcloud Files, in `Aloha Social/Saved`: the original file,
 * fetched as the server keeps it, never the preview, then sent by an upload that survives the app.
 */
@Singleton
public class SaveToNextcloud @Inject constructor(
    @ApplicationContext private val context: Context,
    private val files: NextcloudFiles,
    private val uploads: FilesUploads,
) {
    /**
     * Whether the original at [url] was fetched and its upload into [account]'s files is on its way; what was
     * fetched of one that failed or was given up is deleted.
     */
    public suspend fun save(account: SignedInAccount, url: String): Boolean {
        val file = File(context.cacheDir, "nextcloud-saves/${UUID.randomUUID()}").apply { parentFile?.mkdirs() }
        var queued = false
        try {
            val ready =
                files.fetch(url, file) is ApiResult.Success && files.makeFolders(account, FOLDER) is ApiResult.Success
            if (ready) {
                uploads.enqueue(account.id, file, nameOf(url), FOLDER)
                queued = true
            }
        } finally {
            if (!queued) file.delete()
        }
        return queued
    }

    private fun nameOf(url: String): String =
        url.toHttpUrlOrNull()?.pathSegments?.lastOrNull()?.takeIf { it.isNotBlank() } ?: "media"

    private companion object {
        const val FOLDER = "Aloha Social/Saved"
    }
}
