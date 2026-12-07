// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.nextcloud

import javax.inject.Inject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.toAnswer
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.TalkCapabilities
import social.aloha.core.network.ApiError
import social.aloha.core.network.endpoints.NextcloudEndpoints

/**
 * Nextcloud Talk on the Nextcloud a Social account runs on, through its app password: whether calls can
 * start, and a public room whose link starts one. Without the Nextcloud connection there is no Talk.
 */
public class TalkCalls @Inject constructor(
    private val clients: ClientFactory,
    private val accounts: AccountRepository,
) {
    /** What the Nextcloud's Talk lets this person do; null where it has no Talk, or could not be asked. */
    public suspend fun capabilities(account: SignedInAccount): TalkCapabilities? =
        (root(account)?.execute(NextcloudEndpoints.talk()).toAnswer() as? Answer.Got)?.value

    /** Makes a public Talk room called [name]; the answer is the link that joins its call. */
    public suspend fun start(account: SignedInAccount, talk: TalkCapabilities, name: String): Answer<String> =
        when (val room = root(account)?.execute(NextcloudEndpoints.createTalkRoom(talk.apiVersion, name)).toAnswer()) {
            is Answer.Missed -> room

            is Answer.Got -> if (room.value.isEmpty()) {
                Answer.Missed(ApiError.Decoding("talk room", "no token"))
            } else {
                Answer.Got(account.capabilities.nextcloudRoot.trimEnd('/') + "/index.php/call/" + room.value)
            }
        }

    private fun root(account: SignedInAccount) = account.capabilities.nextcloudRoot.toHttpUrlOrNull()?.let { base ->
        clients.create(base) { accounts.credentials(account.id) }
    }
}
