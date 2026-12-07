// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

/** What the Nextcloud's Talk lets this person do: the room API version it speaks, and whether calls can start. */
public data class TalkCapabilities(val apiVersion: Int, val canStartCalls: Boolean)
