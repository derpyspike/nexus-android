/*
 * Copyright (c) 2026 Jentastic contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.meshtastic.core.model

/**
 * How a LoRa packet was received, from Nexus `MeshPacket.rx_sf_tier` (tag 68, firmware 2.8.301 and later).
 *
 * The low nibble is the spreading factor (5-12) and the high nibble the TIER detector (0 = main, 1-3 = side). With TIER
 * off, or on a radio without TIER, the tier is 0 and the spreading factor is the LoRa config's. The firmware sends 0
 * for a packet that did not arrive over LoRa, so a stored 0 is treated as absent.
 */
data class RxSfTier(val raw: Int) {
    val spreadingFactor: Int
        get() = raw and NIBBLE_MASK

    val tier: Int
        get() = (raw shr NIBBLE_BITS) and NIBBLE_MASK

    /** False when the firmware sent a value outside the documented range; the UI flags it instead of hiding it. */
    val isValid: Boolean
        get() = spreadingFactor in MIN_SPREADING_FACTOR..MAX_SPREADING_FACTOR && tier <= MAX_TIER

    /** A plain label for text-only summaries: `SF8`, `SF8/T3`, or `SF? 0xNN` for a value outside the range. */
    val compactLabel: String
        get() =
            when {
                !isValid -> "SF? 0x${raw.toString(HEX_RADIX).uppercase().padStart(2, '0')}"
                tier == 0 -> "SF$spreadingFactor"
                else -> "SF$spreadingFactor/T$tier"
            }

    companion object {
        const val MIN_SPREADING_FACTOR = 5
        const val MAX_SPREADING_FACTOR = 12
        const val MAX_TIER = 3
        private const val NIBBLE_BITS = 4
        private const val NIBBLE_MASK = 0x0F
        private const val BYTE_MASK = 0xFF
        private const val HEX_RADIX = 16

        /** The decoded value, or null when the packet carried none (absent field, or 0 for a non-LoRa packet). */
        fun of(raw: Int?): RxSfTier? = raw?.and(BYTE_MASK)?.takeIf { it != 0 }?.let(::RxSfTier)
    }
}
