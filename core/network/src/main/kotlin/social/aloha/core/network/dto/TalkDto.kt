// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import social.aloha.core.model.TalkCapabilities
import social.aloha.core.network.decoding.LenientTextSerializer
import social.aloha.core.network.decoding.OptionalBoolSerializer
import social.aloha.core.network.decoding.OrNullSerializer
import social.aloha.core.network.decoding.StringListSerializer

/** Talk's part of the signed-in capabilities: the API it speaks and whether calls and new rooms are on. */
@Serializable
internal data class SpreedDto(
    @Serializable(with = StringListSerializer::class) val features: List<String> = emptyList(),
    @Serializable(with = SpreedConfigOrNull::class) val config: SpreedConfigDto? = null,
)

@Serializable
internal data class SpreedConfigDto(
    @Serializable(with = SpreedSwitchOrNull::class) val call: SpreedSwitchDto? = null,
    @Serializable(with = SpreedSwitchOrNull::class) val conversations: SpreedSwitchDto? = null,
)

@Serializable
internal data class SpreedSwitchDto(
    @Serializable(with = OptionalBoolSerializer::class) val enabled: Boolean? = null,
    @SerialName("can-create") @Serializable(with = OptionalBoolSerializer::class) val canCreate: Boolean? = null,
)

/** The room Talk made, as OCS wraps it. */
@Serializable
internal data class OcsRoomDto(@Serializable(with = OcsRoomBodyOrNull::class) val ocs: OcsRoomBodyDto? = null)

@Serializable
internal data class OcsRoomBodyDto(@Serializable(with = RoomOrNull::class) val data: RoomDto? = null)

@Serializable
internal data class RoomDto(@Serializable(with = LenientTextSerializer::class) val token: String? = null)

internal object SpreedOrNull : KSerializer<SpreedDto?> by OrNullSerializer(SpreedDto.serializer())

internal object SpreedConfigOrNull : KSerializer<SpreedConfigDto?> by OrNullSerializer(SpreedConfigDto.serializer())

internal object SpreedSwitchOrNull : KSerializer<SpreedSwitchDto?> by OrNullSerializer(SpreedSwitchDto.serializer())

internal object OcsRoomBodyOrNull : KSerializer<OcsRoomBodyDto?> by OrNullSerializer(OcsRoomBodyDto.serializer())

internal object RoomOrNull : KSerializer<RoomDto?> by OrNullSerializer(RoomDto.serializer())

/** The room APIs this app speaks, newest first, by the feature Talk names each with. */
private val ROOM_APIS = linkedMapOf("conversation-v4" to 4, "conversation-v3" to 3)

/** Null for a Talk without the conversation API v3 or v4, which rooms are made through. */
internal fun SpreedDto.toDomain(): TalkCapabilities? {
    val version = ROOM_APIS.entries.firstOrNull { it.key in features }?.value ?: return null
    val calls = config?.call?.enabled ?: true
    val rooms = config?.conversations?.canCreate ?: true
    return TalkCapabilities(version, canStartCalls = calls && rooms)
}
