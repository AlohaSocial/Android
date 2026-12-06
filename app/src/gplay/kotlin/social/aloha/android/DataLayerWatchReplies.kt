// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import android.content.Context
import android.net.Uri
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import kotlinx.coroutines.tasks.await
import social.aloha.core.model.LogArea
import social.aloha.core.model.WatchHandover
import social.aloha.feature.settings.WatchReplySync
import timber.log.Timber

/** The quick replies as a Data Layer item, which Wear keeps and hands to every watch of this app once in reach. */
class DataLayerWatchReplies @Inject constructor(@ApplicationContext private val context: Context) : WatchReplySync {
    override suspend fun send(replies: List<String>?) {
        val data = Wearable.getDataClient(context)
        try {
            if (replies == null) {
                data.deleteDataItems(Uri.Builder().scheme(WEAR).path(WatchHandover.QUICK_REPLIES).build()).await()
            } else {
                val request = PutDataMapRequest.create(WatchHandover.QUICK_REPLIES).apply {
                    dataMap.putStringArrayList(WatchHandover.REPLIES, ArrayList(replies))
                }
                data.putDataItem(request.asPutDataRequest().setUrgent()).await()
            }
        } catch (e: ApiException) {
            Timber.tag(LogArea.Sync.name).d("Quick replies not handed to the watch: %s", e.statusCode)
        }
    }

    private companion object {
        const val WEAR = "wear"
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface WatchRepliesModule {
    @Binds
    fun watchReplies(replies: DataLayerWatchReplies): WatchReplySync
}
