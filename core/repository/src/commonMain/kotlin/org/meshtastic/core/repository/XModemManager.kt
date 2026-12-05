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
package org.meshtastic.core.repository

import kotlinx.coroutines.flow.Flow
import org.meshtastic.proto.XModem

/** Outcome of an XModem upload to the radio. */
enum class XModemUploadResult {
    SUCCESS,
    FAILED,
    TIMEOUT,
    BUSY,
}

/**
 * Handles the XModem-CRC receive protocol for file transfers from the connected device.
 *
 * The device (sender) initiates transfers in response to admin file-read requests. The Android client (receiver)
 * acknowledges each 128-byte block and signals end-of-transfer acceptance.
 *
 * Usage:
 * 1. Optionally call [setTransferName] with the filename being requested so the emitted [XModemFile] is labelled
 *    correctly.
 * 2. Route every [FromRadio.xmodemPacket] here via [handleIncomingXModem].
 * 3. Collect [fileTransferFlow] to receive completed files.
 */
interface XModemManager {
    /**
     * Hot flow that emits once per completed transfer. Backpressure is handled by a small buffer; older transfers are
     * dropped if the consumer is slow.
     */
    val fileTransferFlow: Flow<XModemFile>

    /**
     * Sets the name to attach to the next completed transfer.
     *
     * Call this immediately before (or after) sending the admin file-read request to the device so the emitted
     * [XModemFile] is labelled with the correct path.
     */
    fun setTransferName(name: String)

    /** Routes an incoming XModem packet from the device to the receive/upload state machine. */
    fun handleIncomingXModem(packet: XModem)

    /**
     * Requests [path] from the radio with an XModem STX init packet.
     *
     * XModem pads the last block to 128 bytes with CTRL-Z (0x1A) and carries no length, so the padding can only be told
     * apart from file content when the size is known. Pass [expectedSize] (for example from the file manifest) for
     * binary files: the result is then cut to exactly that many bytes. Without it, every trailing 0x1A is stripped,
     * which also eats real trailing 0x1A bytes.
     */
    fun requestFile(path: String, expectedSize: Int? = null)

    /** Uploads [data] to [path] on the radio with XModem-CRC. */
    suspend fun uploadFile(path: String, data: ByteArray): XModemUploadResult

    /** Cancels any in-progress transfer and sends a CAN control byte to the device. */
    fun cancel()
}
