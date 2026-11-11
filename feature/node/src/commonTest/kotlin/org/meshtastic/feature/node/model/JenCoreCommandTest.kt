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
package org.meshtastic.feature.node.model

import kotlin.test.Test
import kotlin.test.assertEquals

class JenCoreCommandTest {

    @Test
    fun `simple commands run through the local Nexus interface`() {
        assertEquals("/nexus-local JC STATUS", JenCoreCommand.STATUS.format())
        assertEquals("/nexus-local JC NEIGHBORS", JenCoreCommand.NEIGHBORS.format())
    }

    @Test
    fun `trace and ping carry the selected hash size`() {
        assertEquals("/nexus-local JC TRACE 2 aabb", jenCoreTraceCommand(2, "aabb"))
        assertEquals("/nexus-local JC PING NEIGHBOR 3 4", jenCorePingCommand("NEIGHBOR 3", 4))
    }
}
