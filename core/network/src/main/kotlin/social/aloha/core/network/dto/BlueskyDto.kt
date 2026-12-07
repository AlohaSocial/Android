// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import social.aloha.core.model.BlueskyFeed
import social.aloha.core.model.BlueskyHandle
import social.aloha.core.model.BlueskyIdentity
import social.aloha.core.model.BlueskyPerson
import social.aloha.core.model.BlueskyStarterPack
import social.aloha.core.model.BlueskyTrend
import social.aloha.core.model.ModerationList
import social.aloha.core.model.StarterPackFollow
import social.aloha.core.network.decoding.LenientBoolSerializer
import social.aloha.core.network.decoding.LenientIntSerializer
import social.aloha.core.network.decoding.LenientTextSerializer
import social.aloha.core.network.decoding.LenientUrlSerializer
import social.aloha.core.network.decoding.ListOrMemberSerializer
import social.aloha.core.network.decoding.OptionalBoolSerializer

@Serializable
internal data class BlueskyHandleDto(
    @Serializable(with = LenientTextSerializer::class) val handle: String? = null,
    @Serializable(with = LenientTextSerializer::class) val did: String? = null,
    @Serializable(with = LenientUrlSerializer::class) val url: String? = null,
    @Serializable(with = OptionalBoolSerializer::class) val active: Boolean? = null,
)

internal fun BlueskyHandleDto.toDomain(): BlueskyHandle? =
    handle?.takeIf { it.isNotEmpty() }?.let { BlueskyHandle(it, did.orEmpty(), url, active) }

/** The public page of a local account, for the one field the app reads off it. */
@Serializable
internal data class AccountInfoDto(val bluesky: BlueskyHandleDto? = null)

@Serializable
internal data class BlueskyFeedDto(
    @Serializable(with = LenientTextSerializer::class) val uri: String? = null,
    @Serializable(with = LenientTextSerializer::class) val type: String? = null,
    @Serializable(with = LenientTextSerializer::class) val name: String? = null,
    @Serializable(with = LenientTextSerializer::class) val description: String? = null,
    @Serializable(with = LenientUrlSerializer::class) val avatar: String? = null,
    @Serializable(with = LenientTextSerializer::class) val creator: String? = null,
    @Serializable(with = LenientBoolSerializer::class) val pinned: Boolean = false,
)

internal fun BlueskyFeedDto.toDomain(): BlueskyFeed? = uri?.takeIf { it.isNotEmpty() }?.let {
    BlueskyFeed(it, name.orEmpty(), description.orEmpty(), avatar, creator.orEmpty(), type == "list", pinned)
}

@Serializable
internal data class BlueskyFeedEnvelopeDto(val feed: BlueskyFeedDto? = null)

@Serializable
internal data class BlueskyIdentityDto(
    @Serializable(with = LenientTextSerializer::class) val handle: String? = null,
    @Serializable(with = LenientTextSerializer::class) val did: String? = null,
    @Serializable(with = LenientUrlSerializer::class) val url: String? = null,
    @Serializable(with = LenientBoolSerializer::class) val active: Boolean = false,
    @SerialName("assigned_handle") @Serializable(with = LenientTextSerializer::class)
    val assignedHandle: String? = null,
    @SerialName("custom_handle") @Serializable(with = LenientTextSerializer::class) val customHandle: String? = null,
    @SerialName("custom_handle_broken") @Serializable(with = LenientBoolSerializer::class)
    val customHandleBroken: Boolean = false,
    @SerialName("publish_blocks") @Serializable(with = OptionalBoolSerializer::class)
    val publishBlocks: Boolean? = null,
)

internal fun BlueskyIdentityDto.toDomain(): BlueskyIdentity = BlueskyIdentity(
    handle.orEmpty(),
    did.orEmpty(),
    url,
    active,
    assignedHandle.orEmpty(),
    customHandle.orEmpty(),
    customHandleBroken,
    publishBlocks,
)

@Serializable
internal data class PublishBlocksDto(
    @SerialName("publish_blocks") @Serializable(with = LenientBoolSerializer::class) val publishBlocks: Boolean = false,
)

@Serializable
internal data class BlueskyTrendDto(
    @Serializable(with = LenientTextSerializer::class) val topic: String? = null,
    @Serializable(with = LenientTextSerializer::class) val label: String? = null,
    @Serializable(with = LenientTextSerializer::class) val feed: String? = null,
    @Serializable(with = LenientTextSerializer::class) val search: String? = null,
)

internal fun BlueskyTrendDto.toDomain(): BlueskyTrend? = topic?.takeIf { it.isNotEmpty() }
    ?.let { BlueskyTrend(it, label.orEmpty(), feed.orEmpty(), search.orEmpty()) }

/** Suggestions send `did/handle/name/description`; starter-pack members may come as accounts instead. */
@Serializable
internal data class BlueskyPersonDto(
    @Serializable(with = LenientTextSerializer::class) val did: String? = null,
    @Serializable(with = LenientTextSerializer::class) val id: String? = null,
    @Serializable(with = LenientTextSerializer::class) val handle: String? = null,
    @Serializable(with = LenientTextSerializer::class) val acct: String? = null,
    @Serializable(with = LenientTextSerializer::class) val name: String? = null,
    @SerialName("display_name") @Serializable(with = LenientTextSerializer::class) val displayName: String? = null,
    @Serializable(with = LenientUrlSerializer::class) val avatar: String? = null,
    @Serializable(with = LenientTextSerializer::class) val description: String? = null,
)

internal fun BlueskyPersonDto.toDomain(): BlueskyPerson? {
    val handle = (handle ?: acct)?.takeIf { it.isNotEmpty() } ?: return null
    return BlueskyPerson((did ?: id).orEmpty(), handle, (name ?: displayName).orEmpty(), avatar, description.orEmpty())
}

@Serializable
internal data class BlueskyStarterPackDto(
    @Serializable(with = LenientTextSerializer::class) val uri: String? = null,
    @Serializable(with = LenientUrlSerializer::class) val url: String? = null,
    @Serializable(with = LenientTextSerializer::class) val name: String? = null,
    @Serializable(with = LenientTextSerializer::class) val description: String? = null,
    @Serializable(with = LenientIntSerializer::class) val joined: Int = 0,
    val creator: BlueskyPersonDto? = null,
    @Serializable(with = PeopleSerializer::class) val members: List<BlueskyPersonDto> = emptyList(),
    @Serializable(with = FeedsSerializer::class) val feeds: List<BlueskyFeedDto> = emptyList(),
)

internal fun BlueskyStarterPackDto.toDomain(): BlueskyStarterPack = BlueskyStarterPack(
    uri.orEmpty(),
    url,
    name.orEmpty(),
    description.orEmpty(),
    joined,
    creator?.toDomain(),
    members.mapNotNull { it.toDomain() },
    feeds.mapNotNull { it.toDomain() },
)

@Serializable
internal data class BlueskyStarterPackEnvelopeDto(val pack: BlueskyStarterPackDto)

@Serializable
internal data class StarterPackFollowDto(
    @Serializable(with = StringsSerializer::class) val followed: List<String> = emptyList(),
    @Serializable(with = StringsSerializer::class) val failed: List<String> = emptyList(),
)

internal fun StarterPackFollowDto.toDomain(): StarterPackFollow = StarterPackFollow(followed, failed)

@Serializable
internal data class ModerationListDto(
    @Serializable(with = LenientTextSerializer::class) val uri: String? = null,
    @Serializable(with = LenientTextSerializer::class) val name: String? = null,
    @Serializable(with = LenientTextSerializer::class) val kind: String? = null,
    @Serializable(with = LenientIntSerializer::class) val accounts: Int = 0,
)

internal fun ModerationListDto.toDomain(): ModerationList? = uri?.takeIf { it.isNotEmpty() }
    ?.let { ModerationList(it, name.orEmpty().ifEmpty { it }, kind == "block", accounts) }

private object PeopleSerializer : KSerializer<List<BlueskyPersonDto>> by
ListOrMemberSerializer(BlueskyPersonDto.serializer(), "accounts")

private object FeedsSerializer : KSerializer<List<BlueskyFeedDto>> by
ListOrMemberSerializer(BlueskyFeedDto.serializer(), "feeds")

private object StringsSerializer : KSerializer<List<String>> by
ListOrMemberSerializer(String.serializer(), "items")
