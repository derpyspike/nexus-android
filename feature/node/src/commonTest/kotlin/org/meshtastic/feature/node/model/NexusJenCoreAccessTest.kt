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
package org.meshtastic.feature.node.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The replies are the ones OxiMesh's own tests expect (`crates/oximesh-nexus/src/commands/jencore.rs`). */
class NexusJenCoreAccessTest {

    @Test
    fun theLoginSettingsAreRead() {
        val none =
            "🔴 OM OXICORE: remote admin: ADMIN OFF (password none) | GUEST OFF (password none: open) | " +
                "READONLY (password none) | 2 client(s)"
        assertEquals(
            JenCoreRemoteAccess(false, false, false, false, false, 2),
            parseJenCoreAccess(none)?.valueOrNull,
        )
        val set =
            "OM OXICORE: remote admin: ADMIN ON (password set) | GUEST ON (password set) | " +
                "READONLY (password set) | 0 client(s)"
        assertEquals(JenCoreRemoteAccess(true, true, true, true, true, 0), parseJenCoreAccess(set)?.valueOrNull)
        assertEquals(
            JenCorePart.NotBuilt,
            parseJenCoreAccess("OM OXICORE: remote admin is not built into this firmware"),
        )
        assertNull(parseJenCoreAccess("OM OXICORE: remote ADMIN ON (saved)"))
    }

    @Test
    fun theRoomIsRead() {
        val off =
            "OM OXICORE: room OFF | no key yet | password none | admin password none | open no | 0 member(s) | 0 post(s)"
        assertEquals(JenCoreRoom(false, null, null, false, false, false, 0, 0), parseJenCoreRoom(off)?.valueOrNull)
        val on =
            "OM OXICORE: room ON | name \"Sala | de Jenny\" | key 01020304 | password set | admin password set | " +
                "open yes | 3 member(s) | 12 post(s)"
        assertEquals(
            JenCoreRoom(true, "Sala | de Jenny", "01020304", true, true, true, 3, 12),
            parseJenCoreRoom(on)?.valueOrNull,
        )
        assertEquals(
            JenCorePart.NotBuilt,
            parseJenCoreRoom("OM OXICORE: the room server is not built into this firmware"),
        )
        assertNull(parseJenCoreRoom("OM OXICORE: room ON (saved)"))
    }

    @Test
    fun aPasswordIsTakenOnlyAsTheFirmwareWouldStoreIt() {
        assertEquals("0123456789abcde", jenCorePasswordOrNull("0123456789abcde"))
        assertEquals("two words", jenCorePasswordOrNull("two words"))
        listOf("", "0123456789abcdef", "ñññññññññ", " lead", "trail ", "a\tb").forEach {
            assertNull(jenCorePasswordOrNull(it), it)
        }
    }

    @Test
    fun aChangeIsReadBackWithoutThePassword() {
        val set = JenCoreAccessCommands.password(JenCoreRole.ADMIN, "secreto")
        assertEquals("JENCORE ADMIN PW secreto", set)
        assertEquals(JenCoreAccessCommands.ACCESS, jenCoreRefreshFor(set))
        assertEquals("JENCORE READONLY PW", JenCoreAccessCommands.password(JenCoreRole.READONLY, null))
        assertEquals("JENCORE ROOM ADMIN PW", JenCoreAccessCommands.roomAdminPassword(null))
        assertEquals(JenCoreAccessCommands.ROOM, jenCoreRefreshFor(JenCoreAccessCommands.roomOpen(true)))
        assertNull(jenCoreRefreshFor(JenCoreAccessCommands.roomAdvert(flood = true)))
        assertNull(jenCoreRefreshFor(JenCoreAccessCommands.ACCESS))
        assertNull(jenCoreRefreshFor(JenCoreAccessCommands.ROOM))
        assertNotNull(jenCoreRoomNameOrNull("Sala de Jenny"))
    }
}
