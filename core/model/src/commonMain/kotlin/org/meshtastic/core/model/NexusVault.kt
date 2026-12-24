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
@file:Suppress("MagicNumber", "TooManyFunctions", "LongMethod", "MaxLineLength")

package org.meshtastic.core.model

import okio.ByteString.Companion.toByteString
import org.meshtastic.core.common.util.crc32
import org.meshtastic.core.common.util.formatString

/** One readable row in the Nexus vault display. */
data class NexusVaultField(val group: String, val label: String, val value: String)

/** Decoded contents of `/nexus.bin`. */
data class NexusVaultInfo(
    val version: Int,
    val sizeBytes: Int,
    val crcValid: Boolean,
    val fields: List<NexusVaultField>,
    val warning: String? = null,
)

/**
 * Parser for the packed `NexusVault` written by `/nexus SAVE`.
 *
 * The firmware appends fields to a packed struct and bumps the version; the CRC covers every byte before the final
 * `uint32`. Unknown trailing versions are still read for the fields this build knows, with a warning rather than a
 * failure.
 */
object NexusVaultParser {
    @Suppress("ReturnCount")
    fun parse(bytes: ByteArray): NexusVaultInfo? {
        if (bytes.size < MIN_SIZE) return null
        val magic = bytes.copyOfRange(0, 4).decodeToString()
        if (magic != MAGIC) {
            return NexusVaultInfo(
                version = 0,
                sizeBytes = bytes.size,
                crcValid = false,
                fields = emptyList(),
                warning = "Not a Nexus vault (bad magic '$magic')",
            )
        }

        val reader = Reader(bytes)
        reader.skip(4)
        val version = reader.u32()
        val fields = mutableListOf<NexusVaultField>()

        // Once a read has run past the end, every later value is a zero placeholder, not vault content: drop it
        // instead of showing it as if the vault said so.
        fun add(group: String, label: String, value: String) {
            if (!reader.truncated) fields += NexusVaultField(group, label, value)
        }

        add("Overview", "Version", version.toString())
        add("Overview", "Size", "${bytes.size} bytes")
        add("Overview", "CRC32", if (crcValid(bytes)) "valid" else "MISMATCH")

        val dropMask = reader.u64()
        add("Filters", "Drop mask", hex64(dropMask))
        val pingMask = reader.u16()
        add("Filters", "Ping mask", hex16(pingMask))
        add("Filters", "JenTag enabled", bool(reader.u8()))
        val jentagKey = reader.bytes(28)
        add("Filters", "JenTag key", if (jentagKey.any { it != 0.toByte() }) "set (28 bytes)" else "not set")
        val groups = (0 until 4).map { reader.cstring(8) }
        add("Filters", "Groups", groups.filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "none" })
        add("Filters", "Hop mask", "${reader.u8()} / start ${reader.u8()} / limit ${reader.u8()}")
        add("Filters", "Mode M_S", reader.i8().toString())
        add("Filters", "Client always", bool(reader.u8()))
        add("Filters", "Base texts", bool(reader.u8()))
        add("Filters", "R_S", "mode ${reader.u8()} id ${reader.u8()}")
        val secondaryKeys = (0 until 4).count { reader.bytes(32).any { byte -> byte != 0.toByte() } }
        add("Filters", "Secondary keys", "$secondaryKeys / 4 set")
        val whitelist = (0 until 16).map { reader.u32() }.filter { it != 0 }
        val blacklist = (0 until 16).map { reader.u32() }.filter { it != 0 }
        add("Filters", "Channel whitelist", whitelist.joinToString { hex32(it) }.ifEmpty { "none" })
        add("Filters", "Channel blacklist", blacklist.joinToString { hex32(it) }.ifEmpty { "none" })
        add("Filters", "DM forward", bool(reader.u8()))
        add("Filters", "V11", "id ${reader.u32()} mode ${reader.u8()}")
        add("Filters", "T_S", "mode ${reader.u8()} id ${reader.u32()}")

        val cron =
            (0 until 8).mapNotNull {
                val active = reader.u8() != 0
                val mode = reader.u8()
                val value = reader.u32()
                val last = reader.u32()
                val command = reader.cstring(64)
                if (active && command.isNotEmpty()) {
                    "mode $mode value $value last $last: $command"
                } else {
                    null
                }
            }
        add("Automation", "Cron", cron.joinToString("\n").ifEmpty { "none" })
        add("Automation", "Custom PPING", bool(reader.u8()))
        add("Automation", "PPING header", reader.cstring(64).ifEmpty { "none" })
        add("Automation", "Trace alert", bool(reader.u8()))
        add("Automation", "Trace alert mode", reader.u8().toString())
        add("Automation", "Trusted channels", "active ${reader.u8()} / ${reader.u8()}")
        val trusted = (0 until 2).map { reader.cstring(16) }.filter { it.isNotEmpty() }
        add("Automation", "Trusted names", trusted.joinToString(", ").ifEmpty { "none" })
        add("Automation", "Meta alert", bool(reader.u8()))
        add("Automation", "Meta alert mode", reader.u8().toString())
        add("Automation", "Skip skip handle", bool(reader.u8()))
        val outDropMask = reader.u64()
        add("Filters", "Out drop mask", hex64(outDropMask))
        val ignoreCount = reader.u16()
        val ignoreList = (0 until 64).map { reader.u32() }.filter { it != 0 }
        add("Filters", "Ignore list", "$ignoreCount entries; ${ignoreList.joinToString { hex32(it) }}")
        add("Filters", "Zero-hop config", hex8(reader.u8()))
        reader.bytes(32)
        reader.bytes(32)
        reader.bytes(32)
        add("Filters", "MQTT override", reader.u8().toString())
        add("Filters", "INA legacy math", bool(reader.u8()))
        add("Filters", "B_S", "active ${bool(reader.u8())} offset ${reader.float()}")
        val rlText = reader.u16()
        val rlTrace = reader.u16()
        val rlOther = reader.u16()
        val rlNodeInfo = reader.u16()
        val rlPosition = reader.u16()
        val rlTelemetry = reader.u16()
        val rlPrivate = reader.u16()
        add(
            "Rate limits",
            "Per hour",
            "text $rlText, trace $rlTrace, other $rlOther, nodeinfo $rlNodeInfo, position $rlPosition, " +
                "telemetry $rlTelemetry, private $rlPrivate",
        )
        add("Filters", "Invalid mask", hex32(reader.u32()))

        val aliases =
            (0 until 16).mapNotNull {
                val nodeId = reader.u32()
                val alias = reader.cstring(5)
                if (nodeId != 0 && alias.isNotEmpty()) "!${hex32(nodeId).removePrefix("0x")} -> $alias" else null
            }
        add("Automation", "Aliases", aliases.joinToString("\n").ifEmpty { "none" })
        val macros =
            (0 until 4).mapNotNull {
                val name = reader.cstring(12)
                val command = reader.cstring(128)
                if (name.isNotEmpty()) "$name: $command" else null
            }
        add("Automation", "Macros", macros.joinToString("\n").ifEmpty { "none" })
        repeat(8) {
            add(
                "Radio",
                "Channel ${it + 1} hop mask",
                "active ${reader.u8()} start ${reader.u8()} limit ${reader.u8()}",
            )
        }
        repeat(5) {
            add("Radio", "Port hop mask ${it + 1}", "active ${reader.u8()} start ${reader.u8()} limit ${reader.u8()}")
        }
        add("Radio", "T_M", reader.u8().toString())
        add("Radio", "S_O", "active ${bool(reader.u8())} value ${reader.float()}")
        add("Radio", "Preamble override", reader.u16().toString())
        add("Radio", "GPIO watch mask", hex64(reader.u64()))
        val signatures =
            (0 until 8).count {
                val signature = reader.bytes(16)
                val length = reader.u8()
                reader.u8() // type
                signature.any { byte -> byte != 0.toByte() } && length != 0
            }
        add("Filters", "Signatures", "$signatures / 8 configured")
        add("Radio", "Syncword override", hex8(reader.u8()))
        add("Radio", "PPING emoji mode", reader.u8().toString())
        add("Radio", "Freeze flags", hex8(reader.u8()))
        add("Radio", "Broadcast delay max", "${reader.u16()} s")
        add("Features", "Security mask", hex32(reader.u32()))
        val features = reader.u64()
        add("Features", "Feature mask", featureSummary(features))
        add("Features", "Variant bits", hex64(reader.u64()))
        repeat(4) {
            val mv = reader.u16()
            val action = reader.u8()
            val direction = reader.u8()
            val channel = reader.u8()
            val flags = reader.u8()
            val command = reader.cstring(32)
            add(
                "Automation",
                "Volt rule ${it + 1}",
                "${mv}mV action $action dir $direction ch $channel flags $flags ${if (command.isEmpty()) "" else command}",
            )
        }
        val splitMode = reader.u8()
        val splitFlags = reader.u8()
        val altSf = reader.u8()
        val altCr = reader.u8()
        val altBw = reader.u16()
        val altFreq = reader.float()
        val altPower = reader.i8()
        val apcMin = reader.i8()
        add(
            "Radio",
            "Split",
            "mode $splitMode flags $splitFlags alt SF$altSf CR$altCr ${altBw}kHz ${altFreq}MHz pwr $altPower apc $apcMin",
        )
        val multiSfEnabled = reader.u8()
        val mainProtocol = reader.u8()
        val mainSync = reader.u8()
        val mainPower = reader.i8()
        val sideCount = reader.u8()
        val txSlot = reader.u8()
        reader.u8()
        add(
            "Radio",
            "Multi-SF",
            "enabled ${bool(
                multiSfEnabled,
            )} main proto $mainProtocol sync ${hex8(mainSync)} pwr $mainPower sides $sideCount tx $txSlot",
        )
        repeat(3) {
            val enabled = reader.u8()
            val sf = reader.u8()
            val sync = reader.u8()
            val protocol = reader.u8()
            val power = reader.i8()
            val flags = reader.u8()
            add(
                "Radio",
                "Tier side ${it + 1}",
                "enabled ${bool(enabled)} SF$sf proto $protocol sync ${hex8(sync)} pwr $power flags $flags",
            )
        }
        val rnodeMode = reader.u8()
        val rnodeTcp = reader.u8()
        val rnodeBle = reader.u8()
        val rnodeSf = reader.u8()
        val jcEnabled = reader.u8()
        val jcRelay = reader.u8()
        val jcPath = reader.u8()
        reader.u8()
        add("OxiCore", "RNode", "mode $rnodeMode tcp ${bool(rnodeTcp)} ble ${bool(rnodeBle)} SF$rnodeSf")
        add("OxiCore", "OxiCore", "enabled ${bool(jcEnabled)} relay ${bool(jcRelay)} path hash $jcPath")
        val regionCount = reader.u8()
        val home = reader.u8()
        val unscoped = reader.u8()
        reader.u8()
        val regionNames = (0 until 4).map { reader.cstring(24) }
        add(
            "OxiCore",
            "Regions",
            "$regionCount home $home unscoped ${bool(unscoped)}: ${regionNames.filter {
                it.isNotEmpty()
            }.joinToString(", ")}",
        )
        val tierCount = reader.u8()
        add("OxiCore", "Tier channels", "$tierCount configured")
        reader.bytes(3)
        repeat(8) {
            val channel = reader.u8()
            val sf = reader.u8()
            reader.bytes(2)
            add("OxiCore", "Tier channel ${it + 1}", "ch $channel SF$sf")
        }
        add("OxiCore", "ADVERT", "local ${reader.u16()} min, flood ${reader.u16()} min")
        add("OxiCore", "Flood", "max ${reader.u8()} unscoped ${reader.u8()} advert ${reader.u8()}")
        reader.u8()
        reader.u32() // trailing CRC, already reported above

        return NexusVaultInfo(
            version = version,
            sizeBytes = bytes.size,
            crcValid = crcValid(bytes),
            fields = fields,
            warning =
            if (reader.truncated) {
                "Vault is shorter than this parser expects; fields past the end of the file are not shown."
            } else {
                null
            },
        )
    }

    private fun crcValid(bytes: ByteArray): Boolean {
        if (bytes.size < MIN_SIZE) return false
        val stored =
            (bytes[bytes.size - 4].toLong() and 0xFF) or
                ((bytes[bytes.size - 3].toLong() and 0xFF) shl 8) or
                ((bytes[bytes.size - 2].toLong() and 0xFF) shl 16) or
                ((bytes[bytes.size - 1].toLong() and 0xFF) shl 24)
        val actual = bytes.copyOfRange(0, bytes.size - 4).toByteString().crc32().toLong() and 0xFFFFFFFFL
        return stored == actual
    }

    private fun featureSummary(mask: Long): String {
        val names = buildList {
            if (mask and (1L shl 0) != 0L) add("FORWARD_OPAQUE")
            if (mask and (1L shl 1) != 0L) add("FORWARD_FOREIGN_PKI")
            if (mask and (1L shl 2) != 0L) add("DISABLE_AGC_RESET")
            if (mask and (1L shl 3) != 0L) add("LATEBASE")
            if (mask and (1L shl 4) != 0L) add("RAW_TUNNEL")
            if (mask and (1L shl 5) != 0L) add("BASEFILL")
            if (mask and (1L shl 6) != 0L) add("BASEEARLY")
        }
        return "${hex64(mask)} (${if (names.isEmpty()) "none" else names.joinToString(", ")})"
    }

    private fun bool(value: Int) = if (value != 0) "ON" else "off"

    private fun hex8(value: Int) = formatString("0x%02X", value)

    private fun hex16(value: Int) = formatString("0x%04X", value)

    private fun hex32(value: Int) = formatString("0x%08X", value)

    // Not formatString: its %X renders a Long with bit 63 set as a negative number.
    private fun hex64(value: Long) = "0x" + value.toULong().toString(HEX_RADIX).uppercase().padStart(HEX64_DIGITS, '0')

    private class Reader(private val bytes: ByteArray) {
        var offset = 0
            private set

        var truncated = false
            private set

        fun skip(count: Int) {
            offset = (offset + count).coerceAtMost(bytes.size)
        }

        fun u8(): Int = take(1)?.let { bytes[it].toInt() and 0xFF } ?: 0

        fun i8(): Int = take(1)?.let { bytes[it].toInt() } ?: 0

        fun u16(): Int = take(2)?.let { (bytes[it].toInt() and 0xFF) or ((bytes[it + 1].toInt() and 0xFF) shl 8) } ?: 0

        fun u32(): Int = take(4)?.let {
            (bytes[it].toInt() and 0xFF) or
                ((bytes[it + 1].toInt() and 0xFF) shl 8) or
                ((bytes[it + 2].toInt() and 0xFF) shl 16) or
                ((bytes[it + 3].toInt() and 0xFF) shl 24)
        } ?: 0

        fun u64(): Long {
            val start = take(8) ?: return 0
            var value = 0L
            repeat(8) { index -> value = value or ((bytes[start + index].toLong() and 0xFF) shl (8 * index)) }
            return value
        }

        fun float(): Float = Float.fromBits(u32())

        fun bytes(count: Int): ByteArray {
            val start = take(count) ?: return ByteArray(count)
            return bytes.copyOfRange(start, start + count)
        }

        fun cstring(count: Int): String =
            bytes(count).takeWhile { it != 0.toByte() }.toByteArray().decodeToString().trim()

        private fun take(count: Int): Int? {
            if (offset + count > bytes.size) {
                // Jump to the end so a later, smaller read cannot succeed on leftover bytes and return a value
                // from the wrong offset.
                truncated = true
                offset = bytes.size
                return null
            }
            val start = offset
            offset += count
            return start
        }
    }

    private const val MAGIC = "JenT"
    private const val MIN_SIZE = 12
    private const val HEX_RADIX = 16
    private const val HEX64_DIGITS = 16
}
