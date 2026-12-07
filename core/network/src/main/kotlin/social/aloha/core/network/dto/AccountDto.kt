// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import java.time.Instant
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import social.aloha.core.model.Account
import social.aloha.core.model.AccountField
import social.aloha.core.model.AccountRole
import social.aloha.core.model.AccountSource
import social.aloha.core.model.AccountVerification
import social.aloha.core.model.Visibility
import social.aloha.core.network.decoding.FlexibleIdSerializer
import social.aloha.core.network.decoding.LenientBoolSerializer
import social.aloha.core.network.decoding.LenientInstantSerializer
import social.aloha.core.network.decoding.LenientIntSerializer
import social.aloha.core.network.decoding.LenientUrlSerializer
import social.aloha.core.network.decoding.LossyListSerializer
import social.aloha.core.network.decoding.OptionalBoolSerializer
import social.aloha.core.network.decoding.OrNullSerializer

@Serializable
internal data class AccountDto(
    @Serializable(with = FlexibleIdSerializer::class) val id: String,
    val username: String? = null,
    val acct: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val note: String? = null,
    @Serializable(with = LenientUrlSerializer::class) val url: String? = null,
    @Serializable(with = LenientUrlSerializer::class) val uri: String? = null,
    @Serializable(with = LenientUrlSerializer::class) val avatar: String? = null,
    @SerialName("avatar_static") @Serializable(with = LenientUrlSerializer::class) val avatarStatic: String? = null,
    @SerialName("avatar_small") @Serializable(with = LenientUrlSerializer::class) val avatarSmall: String? = null,
    @Serializable(with = LenientUrlSerializer::class) val header: String? = null,
    @SerialName("header_static") @Serializable(with = LenientUrlSerializer::class) val headerStatic: String? = null,
    @SerialName("avatar_default") @Serializable(with = OptionalBoolSerializer::class)
    val avatarDefault: Boolean? = null,
    @SerialName("header_default") @Serializable(with = OptionalBoolSerializer::class)
    val headerDefault: Boolean? = null,
    @Serializable(with = LenientBoolSerializer::class) val locked: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val bot: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val discoverable: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val indexable: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val suspended: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val limited: Boolean = false,
    @SerialName("created_at") @Serializable(with = LenientInstantSerializer::class) val createdAt: Instant? = null,
    @SerialName("followers_count") @Serializable(with = LenientIntSerializer::class) val followersCount: Int = 0,
    @SerialName("following_count") @Serializable(with = LenientIntSerializer::class) val followingCount: Int = 0,
    @SerialName("statuses_count") @Serializable(with = LenientIntSerializer::class) val statusesCount: Int = 0,
    @SerialName("last_status_at") @Serializable(with = LenientInstantSerializer::class)
    val lastStatusAt: Instant? = null,
    @Serializable(with = LossyListSerializer::class) val fields: List<AccountFieldDto> = emptyList(),
    @Serializable(with = LossyListSerializer::class) val emojis: List<CustomEmojiDto> = emptyList(),
    @Serializable(with = AccountSourceOrNull::class) val source: AccountSourceDto? = null,
    @Serializable(with = AccountOrNull::class) val moved: AccountDto? = null,
    @Serializable(with = LenientBoolSerializer::class) val memorial: Boolean = false,
    @SerialName("hide_collections") @Serializable(with = OptionalBoolSerializer::class)
    val hideCollections: Boolean? = null,
    val pronouns: String? = null,
    @SerialName("support_link") @Serializable(with = LenientUrlSerializer::class) val supportLink: String? = null,
    @Serializable(with = VerificationOrNull::class) val verification: VerificationDto? = null,
    @Serializable(with = LenientBoolSerializer::class) val group: Boolean = false,
    @Serializable(with = LossyListSerializer::class) val roles: List<AccountRoleDto> = emptyList(),
    @Serializable(with = BlueskyHandleOrNull::class) val bluesky: BlueskyHandleDto? = null,
)

@Serializable
internal data class VerificationDto(
    val by: String = "",
    @SerialName("created_at") @Serializable(with = LenientInstantSerializer::class) val createdAt: Instant? = null,
)

@Serializable
internal data class AccountRoleDto(
    @Serializable(with = FlexibleIdSerializer::class) val id: String,
    val name: String = "",
)

internal object VerificationOrNull : KSerializer<VerificationDto?> by OrNullSerializer(VerificationDto.serializer())

@Serializable
internal data class AccountFieldDto(
    val name: String,
    val value: String = "",
    @SerialName("verified_at") @Serializable(with = LenientInstantSerializer::class) val verifiedAt: Instant? = null,
)

@Serializable
internal data class AccountSourceDto(
    val note: String? = null,
    @Serializable(with = LossyListSerializer::class) val fields: List<AccountFieldDto>? = null,
    val privacy: String? = null,
    @Serializable(with = LenientBoolSerializer::class) val sensitive: Boolean = false,
    val language: String? = null,
    @SerialName("follow_requests_count") @Serializable(with = LenientIntSerializer::class)
    val followRequestsCount: Int = 0,
    @SerialName("hide_collections") @Serializable(with = OptionalBoolSerializer::class)
    val hideCollections: Boolean? = null,
)

internal object BlueskyHandleOrNull : KSerializer<BlueskyHandleDto?> by OrNullSerializer(BlueskyHandleDto.serializer())

internal object AccountOrNull : KSerializer<AccountDto?> by OrNullSerializer(AccountDto.serializer())

internal object AccountSourceOrNull : KSerializer<AccountSourceDto?> by OrNullSerializer(AccountSourceDto.serializer())

internal fun AccountDto.toDomain(): Account = Account(
    id = id,
    username = username.orEmpty(),
    acct = acct ?: username.orEmpty(),
    displayName = displayName.orEmpty(),
    note = note.orEmpty(),
    url = url,
    uri = uri,
    avatar = avatar,
    avatarStatic = avatarStatic,
    avatarSmall = avatarSmall,
    avatarDefault = avatarDefault == true,
    header = header.takeUnless(::isPlaceholderHeader),
    headerStatic = headerStatic.takeUnless(::isPlaceholderHeader),
    locked = locked,
    bot = bot,
    discoverable = discoverable,
    indexable = indexable,
    suspended = suspended,
    limited = limited,
    createdAt = createdAt,
    followersCount = followersCount,
    followingCount = followingCount,
    statusesCount = statusesCount,
    lastStatusAt = lastStatusAt,
    fields = fields.map { it.toDomain() },
    emojis = emojis.map { it.toDomain() },
    source = source?.toDomain(),
    moved = moved?.toDomain(),
    memorial = memorial,
    hideCollections = hideCollections,
    pronouns = pronouns.orEmpty().trim(),
    supportLink = supportLink?.takeIf { it.startsWith("https://") },
    verification = verification?.takeIf { it.by.isNotBlank() }?.let { AccountVerification(it.by, it.createdAt) },
    group = group,
    roles = roles.filter { it.name.isNotBlank() }.map { AccountRole(it.id, it.name) },
    bluesky = bluesky?.toDomain(),
)

/**
 * Whether [header] stands in for "no header", so that the profile draws its own empty banner and the
 * editor offers no removal of a picture nobody chose. Mastodon's API requires a URL, so servers send
 * a placeholder rather than none: Aloha Social says so with `header_default`; Mastodon does not,
 * and its `headers/{style}/missing.png` is recognised by its address.
 */
private fun AccountDto.isPlaceholderHeader(header: String?): Boolean {
    if (headerDefault == true) return true
    val last = header?.toHttpUrlOrNull()?.pathSegments?.takeLast(MASTODON_MISSING_SEGMENTS) ?: return false
    return last.size == MASTODON_MISSING_SEGMENTS && last[0] == "headers" && last[2] == "missing.png"
}

private const val MASTODON_MISSING_SEGMENTS = 3

internal fun AccountFieldDto.toDomain(): AccountField = AccountField(name, value, verifiedAt)

internal fun AccountSourceDto.toDomain(): AccountSource = AccountSource(
    note = note,
    fields = fields?.map { it.toDomain() },
    privacy = privacy?.let(Visibility::fromWire),
    sensitive = sensitive,
    language = language,
    followRequestsCount = followRequestsCount,
    hideCollections = hideCollections,
)
