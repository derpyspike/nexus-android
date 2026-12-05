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
package org.meshtastic.core.data.manager

import kotlinx.coroutines.test.runTest
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.proto.MeshPacket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RawTunnelAssemblerTest {

    private fun chunk(
        seq: Int,
        index: Int,
        count: Int,
        payload: String,
        from: Int = MY_NODE_NUM,
        to: Int = NodeAddress.NODENUM_BROADCAST,
    ): MeshPacket = MeshPacket.Builder()
        .also { wb ->
            wb.from = from
            wb.to = to
            wb.encrypted =
                (
                    byteArrayOf('J'.code.toByte(), 'R'.code.toByte(), 'A'.code.toByte(), 'W'.code.toByte()) +
                        byteArrayOf(1, 1, seq.toByte(), index.toByte(), count.toByte()) +
                        payload.encodeToByteArray()
                    )
                    .toByteString()
        }
        .build()

    @Test
    fun `a single chunk is complete immediately`() = runTest {
        val result = RawTunnelAssembler().accept(chunk(1, 0, 1, "frame"), null, MY_NODE_NUM)

        val complete = assertIs<RawTunnelAssembler.Result.Complete>(result)
        assertEquals("frame", complete.frame.frame.utf8())
    }

    @Test
    fun `two chunks reassemble in index order`() = runTest {
        val assembler = RawTunnelAssembler()

        assertIs<RawTunnelAssembler.Result.Incomplete>(assembler.accept(chunk(7, 1, 2, "-second"), null, MY_NODE_NUM))
        val result = assembler.accept(chunk(7, 0, 2, "first"), null, MY_NODE_NUM)

        val complete = assertIs<RawTunnelAssembler.Result.Complete>(result)
        assertEquals("first-second", complete.frame.frame.utf8())
    }

    @Test
    fun `ordinary encrypted traffic is not raw`() = runTest {
        val packet =
            MeshPacket.Builder()
                .also { wb ->
                    wb.from = MY_NODE_NUM
                    wb.to = NodeAddress.NODENUM_BROADCAST
                    wb.encrypted = ByteString.of(1, 2, 3)
                }
                .build()

        assertEquals(RawTunnelAssembler.Result.NotRaw, RawTunnelAssembler().accept(packet, null, MY_NODE_NUM))
    }

    @Test
    fun `a JRAW payload from another node is ordinary traffic`() = runTest {
        // Heard over the air: the firmware only ever originates tunnel frames from its own node number.
        val forged = chunk(1, 0, 1, "frame", from = OTHER_NODE_NUM)

        assertEquals(RawTunnelAssembler.Result.NotRaw, RawTunnelAssembler().accept(forged, null, MY_NODE_NUM))
    }

    @Test
    fun `a JRAW payload addressed to one node is ordinary traffic`() = runTest {
        val directed = chunk(1, 0, 1, "frame", to = OTHER_NODE_NUM)

        assertEquals(RawTunnelAssembler.Result.NotRaw, RawTunnelAssembler().accept(directed, null, MY_NODE_NUM))
    }

    @Test
    fun `a foreign chunk cannot complete a frame the radio started`() = runTest {
        val assembler = RawTunnelAssembler()
        assertIs<RawTunnelAssembler.Result.Incomplete>(assembler.accept(chunk(7, 0, 2, "first"), null, MY_NODE_NUM))

        val forged = chunk(7, 1, 2, "-forged", from = OTHER_NODE_NUM)

        assertEquals(RawTunnelAssembler.Result.NotRaw, assembler.accept(forged, null, MY_NODE_NUM))
    }

    private companion object {
        const val MY_NODE_NUM = 0x1234
        const val OTHER_NODE_NUM = 0x5678
    }
}
