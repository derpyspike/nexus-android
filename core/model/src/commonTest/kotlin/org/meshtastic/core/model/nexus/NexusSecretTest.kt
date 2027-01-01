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
package org.meshtastic.core.model.nexus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NexusSecretTest {

    @Test
    fun `every command that sets a password is masked`() {
        listOf(
            "/nexus-local JENCORE ADMIN PW hunter2",
            "/nexus-local jc guest password hunter2",
            "/jt-local OC READONLY PW hunter2",
            "  /nexus-local JC ROOM PW hunter2",
            "/nexus-local JC  ROOM  ADMIN  PW  hunter2 and more",
            "/nexus-local MACRO SET x JC ADMIN PW hunter2",
        )
            .forEach { text ->
                val secret = assertNotNull(nexusSecretCommand(text), text)
                assertTrue(secret.local, text)
                assertFalse("hunter2" in secret.masked, text)
            }
    }

    @Test
    fun `a password for another node is not local`() {
        listOf("/nexus JC ADMIN PW x", "/nexus-device !a1b2c3d4 JC ROOM PW x", "/nexus-group a JC GUEST PW x").forEach {
            assertEquals(false, nexusSecretCommand(it)?.local, it)
        }
    }

    @Test
    fun `other commands and clearing a password are left alone`() {
        listOf(
            "/nexus-local JC ADMIN",
            "/nexus-local JC ADMIN ON",
            "/nexus-local JC ADMIN PW",
            "/nexus-local JC ROOM POST PW is a word",
            "/nexus-local JC STATUS",
            "JC ADMIN PW hunter2",
            "my admin PW is late",
        )
            .forEach { assertNull(nexusSecretCommand(it), it) }
    }

    @Test
    fun `a password with a line break is masked whole`() {
        val command = assertNotNull(nexusSecretCommand("/nexus-local JC ADMIN PW first\nsecond"))
        assertEquals(false, "first" in command.masked || "second" in command.masked)
        assertEquals(true, command.local)
    }

    @Test
    fun `the mask is too long to be taken as a password`() {
        val masked = assertNotNull(nexusSecretCommand("/nexus-local JC ADMIN PW x")).masked
        assertTrue(masked.substringAfter("PW ").encodeToByteArray().size > 15)
        // Sent again it is still a secret, so it takes the same careful path.
        assertNotNull(nexusSecretCommand(masked))
    }
}
