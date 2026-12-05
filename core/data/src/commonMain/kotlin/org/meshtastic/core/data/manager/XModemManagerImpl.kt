/*
 * Copyright (c) 2026 Meshtastic LLC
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
/*
 * Modified by Jentastic contributors in 2026; the git history has the details.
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
package org.meshtastic.core.data.manager

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okio.ByteString.Companion.toByteString
import org.koin.core.annotation.Single
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.repository.PacketHandler
import org.meshtastic.core.repository.XModemFile
import org.meshtastic.core.repository.XModemManager
import org.meshtastic.core.repository.XModemUploadResult
import org.meshtastic.proto.ToRadio
import org.meshtastic.proto.XModem
import kotlin.concurrent.Volatile

/**
 * XModem-CRC receiver state machine.
 *
 * Protocol summary (device = sender, Android = receiver):
 * - SOH / STX → data block with seq, CRC-CCITT-16, payload; reply ACK or NAK
 * - EOT → end of transfer; reply ACK, emit assembled file
 * - CAN → sender cancelled; reset state
 *
 * CRC algorithm: CRC-CCITT (poly 0x1021, init 0x0000), same as the Meshtastic firmware.
 */
@Suppress("TooManyFunctions")
@Single
class XModemManagerImpl(private val packetHandler: PacketHandler) : XModemManager {

    private val _fileTransferFlow =
        MutableSharedFlow<XModemFile>(
            replay = 0,
            extraBufferCapacity = 4,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    override val fileTransferFlow = _fileTransferFlow.asFlow()

    // --- mutable state ---
    // Thread-safety contract: [handleIncomingXModem] is called sequentially from
    // [FromRadioPacketHandlerImpl.handleFromRadio] on a single IO coroutine. The
    // [setTransferName] and [cancel] calls originate from UI/ViewModel coroutines
    // and are guarded by @Volatile for visibility. Concurrent block processing is
    // not possible because the firmware sends one XModem packet at a time and waits
    // for ACK/NAK before sending the next.
    @Volatile private var transferName = ""

    @Volatile private var expectedSeq = INITIAL_SEQ

    @Volatile private var lastActivityMillis = 0L

    /** Size of the file being received when the caller knew it; null falls back to stripping CTRL-Z padding. */
    @Volatile private var expectedSize: Int? = null
    private val blocks = mutableListOf<ByteArray>()

    private val uploadMutex = Mutex()

    @Volatile private var uploading = false

    @Volatile private var uploadAck: CompletableDeferred<XModem.Control>? = null

    override fun setTransferName(name: String) {
        transferName = name
    }

    override fun requestFile(path: String, expectedSize: Int?) {
        reset()
        setTransferName(path)
        expectedSize?.takeIf { it >= 0 }?.let { this.expectedSize = it }
        sendXModem(
            XModem.Builder()
                .also { wb ->
                    wb.control = XModem.Control.STX
                    wb.seq = 0
                    wb.buffer = path.encodeToByteArray().toByteString()
                }
                .build(),
        )
    }

    override suspend fun uploadFile(path: String, data: ByteArray): XModemUploadResult = uploadMutex.withLock {
        if (uploading) return@withLock XModemUploadResult.BUSY
        if (path.encodeToByteArray().size >= XMODEM_BLOCK_SIZE) return@withLock XModemUploadResult.FAILED
        uploading = true
        try {
            if (sendAndAwait(initPacket(path, XModem.Control.SOH)) != XModem.Control.ACK) {
                return@withLock XModemUploadResult.FAILED
            }
            var seq = 1
            var offset = 0
            while (offset < data.size) {
                val end = minOf(offset + XMODEM_BLOCK_SIZE, data.size)
                val chunk = data.copyOfRange(offset, end)
                var sent = false
                var retries = 0
                while (!sent && retries <= MAX_RETRIES) {
                    val ack =
                        sendAndAwait(
                            XModem.Builder()
                                .also { wb ->
                                    wb.control = XModem.Control.SOH
                                    wb.seq = seq
                                    wb.buffer = chunk.toByteString()
                                    wb.crc16 = calculateCrc16(chunk)
                                }
                                .build(),
                        )
                    when (ack) {
                        XModem.Control.ACK -> sent = true
                        XModem.Control.NAK -> retries++
                        else -> return@withLock XModemUploadResult.FAILED
                    }
                }
                if (!sent) return@withLock XModemUploadResult.TIMEOUT
                seq = if (seq == MAX_SEQ) INITIAL_SEQ else seq + 1
                offset = end
            }
            if (
                sendAndAwait(XModem.Builder().also { wb -> wb.control = XModem.Control.EOT }.build()) ==
                XModem.Control.ACK
            ) {
                XModemUploadResult.SUCCESS
            } else {
                XModemUploadResult.FAILED
            }
        } finally {
            uploading = false
            uploadAck = null
            reset()
        }
    }

    private fun initPacket(path: String, control: XModem.Control): XModem = XModem.Builder()
        .also { wb ->
            wb.control = control
            wb.seq = 0
            wb.buffer = path.encodeToByteArray().toByteString()
        }
        .build()

    private suspend fun sendAndAwait(packet: XModem): XModem.Control {
        val deferred = CompletableDeferred<XModem.Control>()
        uploadAck = deferred
        if (!sendXModem(packet)) return XModem.Control.CAN
        return withTimeoutOrNull(UPLOAD_ACK_TIMEOUT_MS) { deferred.await() } ?: XModem.Control.CAN
    }

    private fun sendXModem(packet: XModem): Boolean {
        packetHandler.sendToRadio(ToRadio.Builder().also { wb -> wb.xmodemPacket = packet }.build())
        return true
    }

    override fun handleIncomingXModem(packet: XModem) {
        // If blocks have accumulated but no activity for INACTIVITY_TIMEOUT_MS,
        // the previous transfer is stale (firmware crash, BLE disconnect, etc.).
        if (blocks.isNotEmpty() && lastActivityMillis > 0L) {
            val elapsed = nowMillis - lastActivityMillis
            if (elapsed > INACTIVITY_TIMEOUT_MS) {
                Logger.w { "XModem: inactivity timeout (${elapsed}ms) — resetting stale transfer" }
                reset()
            }
        }
        lastActivityMillis = nowMillis

        when (packet.control) {
            XModem.Control.SOH,
            XModem.Control.STX,
            -> handleDataBlock(packet)

            XModem.Control.EOT -> {
                uploadAck?.complete(XModem.Control.EOT)
                if (!uploading) handleEot()
            }

            XModem.Control.ACK,
            XModem.Control.NAK,
            -> {
                val deferred = uploadAck
                if (deferred != null) {
                    deferred.complete(packet.control)
                } else {
                    Logger.d { "XModem: ${packet.control} ignored" }
                }
            }

            XModem.Control.CAN -> {
                Logger.w { "XModem: CAN received — transfer cancelled" }
                uploadAck?.complete(XModem.Control.CAN)
                reset()
            }

            else -> Logger.w { "XModem: unexpected control byte ${packet.control}, ignoring" }
        }
    }

    private fun handleDataBlock(packet: XModem) {
        val seq = packet.seq and 0xFF
        val data = packet.buffer.toByteArray()

        if (!validateCrc(data, packet.crc16)) {
            Logger.w { "XModem: CRC error on block $seq (expected seq=$expectedSeq) — NAK" }
            sendControl(XModem.Control.NAK)
            return
        }

        when (seq) {
            expectedSeq -> {
                blocks.add(data)
                expectedSeq = (expectedSeq % MAX_SEQ) + 1
                Logger.d { "XModem: block $seq OK, total=${blocks.size} blocks" }
                sendControl(XModem.Control.ACK)
            }

            // Duplicate: sender did not receive our previous ACK; re-ACK without buffering again.
            (expectedSeq - 1 + MAX_SEQ_PLUS_ONE) % MAX_SEQ_PLUS_ONE -> {
                Logger.d { "XModem: duplicate block $seq — re-ACK" }
                sendControl(XModem.Control.ACK)
            }

            else -> {
                Logger.w { "XModem: unexpected seq $seq (expected $expectedSeq) — NAK" }
                sendControl(XModem.Control.NAK)
            }
        }
    }

    private fun handleEot() {
        Logger.i { "XModem: EOT — transfer complete (${blocks.size} blocks, name='$transferName')" }
        sendControl(XModem.Control.ACK)

        val raw = blocks.fold(ByteArray(0)) { acc, block -> acc + block }
        val trimmed = stripPadding(raw, expectedSize)
        _fileTransferFlow.tryEmit(XModemFile(name = transferName, data = trimmed))
        reset()
    }

    override fun cancel() {
        Logger.i { "XModem: cancelling transfer" }
        sendControl(XModem.Control.CAN)
        reset()
    }

    private fun sendControl(control: XModem.Control) {
        packetHandler.sendToRadio(
            ToRadio.Builder()
                .also { wb -> wb.xmodemPacket = XModem.Builder().also { wb -> wb.control = control }.build() }
                .build(),
        )
    }

    private fun reset() {
        expectedSeq = INITIAL_SEQ
        blocks.clear()
        transferName = ""
        lastActivityMillis = 0L
        expectedSize = null
    }

    /**
     * Removes the CTRL-Z padding XModem senders add to fill the last block. With a known size that fits the received
     * blocks, the data is cut to exactly that size, so a binary file ending in real 0x1A bytes survives intact.
     * Otherwise (size unknown, or it disagrees with what arrived) every trailing CTRL-Z is stripped as before.
     */
    private fun stripPadding(raw: ByteArray, size: Int?): ByteArray {
        if (size != null && size <= raw.size && raw.size - size < XMODEM_BLOCK_SIZE) {
            return if (size == raw.size) raw else raw.copyOf(size)
        }
        if (size != null) Logger.w { "XModem: expected $size bytes but received ${raw.size}; stripping padding" }
        var end = raw.size
        while (end > 0 && raw[end - 1] == CTRLZ) end--
        return if (end == raw.size) raw else raw.copyOf(end)
    }

    // CRC-CCITT: polynomial 0x1021, initial value 0x0000 (XModem variant)
    private fun validateCrc(data: ByteArray, expectedCrc: Int): Boolean =
        calculateCrc16(data) == (expectedCrc and 0xFFFF)

    private fun calculateCrc16(data: ByteArray): Int {
        var crc = 0
        for (byte in data) {
            crc = crc xor ((byte.toInt() and 0xFF) shl 8)
            repeat(BITS_PER_BYTE) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor CRC_POLY else crc shl 1 }
        }
        return crc and 0xFFFF
    }

    companion object {
        private const val INITIAL_SEQ = 1
        private const val MAX_SEQ = 255
        private const val MAX_SEQ_PLUS_ONE = 256
        private const val CTRLZ = 0x1A.toByte()
        private const val CRC_POLY = 0x1021
        private const val BITS_PER_BYTE = 8
        private const val INACTIVITY_TIMEOUT_MS = 30_000L
        private const val UPLOAD_ACK_TIMEOUT_MS = 15_000L
        private const val XMODEM_BLOCK_SIZE = 128
        private const val MAX_RETRIES = 10
    }
}
