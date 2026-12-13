// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.buildlogic

/**
 * Each application module's version code: its form-factor slot in the leading digits, the release counter
 * below, and the ABI digit last. All the apps share one application id, and a device that qualifies for two
 * of them gets the one with the higher code, so the TV app outranks the phone app on a TV in every release, a
 * Chromebook-ready phone app included. docs/12-store.md has the table, the rule and the release step.
 */
internal object VersionSlots {
    private const val SLOT_SIZE = 100_000_000

    /** One digit below the release counter, for the ABI an APK is built for. */
    private const val ABI_SPAN = 10

    // Google Play takes version codes up to 2,100,000,000
    private const val LAST_SLOT = 20

    /**
     * A module only ever moves to a higher slot, and a retired slot is never reused: Play offers no update
     * with a lower code than the one installed. A TV app merged into the phone app takes slot 4.
     */
    private val slots = mapOf(":app" to 1, ":tv" to 2, ":wear" to 3)

    /**
     * The ABI digit of an APK built for one ABI only (`aloha.abi`). An APK for every ABI has 0, so each
     * single-ABI APK of a release updates it. F-Droid gives a device the installable APK with the highest
     * code, so the order runs from the oldest ABI to the most capable.
     */
    private val abis = mapOf("armeabi-v7a" to 1, "arm64-v8a" to 2, "x86" to 3, "x86_64" to 4)

    fun versionCode(module: String, base: Int, abi: String? = null): Int {
        val slot = checkNotNull(slots[module]) { "$module has no version slot in VersionSlots" }
        check(slot in 1..LAST_SLOT) { "$module's slot $slot is past Play's highest version code" }
        require(base in 1 until SLOT_SIZE / ABI_SPAN) {
            "aloha.versionBase must be between 1 and ${SLOT_SIZE / ABI_SPAN - 1}, is $base"
        }
        val digit = if (abi == null) 0 else requireNotNull(abis[abi]) { "aloha.abi must be one of ${abis.keys}" }
        return slot * SLOT_SIZE + base * ABI_SPAN + digit
    }
}
