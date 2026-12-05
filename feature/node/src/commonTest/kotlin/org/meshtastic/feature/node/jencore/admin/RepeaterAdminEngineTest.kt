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
package org.meshtastic.feature.node.jencore.admin

import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.model.MeshCoreIdentity
import org.meshtastic.core.model.MeshCoreRoute
import org.meshtastic.core.model.RawTunnelContact
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The frames are the ones core/model's MeshCoreAdminTest checks against OpenSSL, replayed through a whole session. */
class RepeaterAdminEngineTest {
    private val me =
        MeshCoreIdentity.fromSeed(
            "0102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f20".decodeHex().toByteArray(),
        )
    private val repeaterKey = "da29e95b02e00ffa15645775fb1d2ba222a1943395eea06b94e2c057b7be69d0"
    private val ts = 1_796_150_000L
    private var now = 5_000L

    private fun contact(type: Int = RepeaterAdminEngine.MESHCORE_REPEATER) = RawTunnelContact(
        publicKey = repeaterKey.decodeHex(),
        name = "Hill",
        nodeType = type,
        lastHeard = 0,
        senderHash = null,
        pathHashes = emptyList(),
        rssi = null,
        snr = null,
        hashSize = 1,
    )

    private fun engine() = RepeaterAdminEngine(me, RisingClock { ts }, nowMillis = { now })

    private val loginOk = "2101cc79da22b4ccf854e3505101415dae3fbd6fe50aa1ab00ceab81efa5fd405a49a2e80a2d99"
    private val statusAnswer =
        "050079da24568d436e7ff7e45cabf35ee19aab03cd77016e61f9f51e8b7562113e89d019391b95270fbae32e9d2c66b4c353fe" +
            "733b61125fe3bb49dc00e8b20e8e0ae27dbaad"
    private val cliAnswer =
        "094079da9e5cdd55c27101dc4f6fce9d228d8be07b7d03485185d24366126a00e11be03b6fd2d608f2fed7bbe74b5b37f67a4e12b7ee"

    @Test
    fun `sign in then read the status and run a command`() {
        val engine = engine()
        assertTrue(engine.open(contact()))

        val login = assertNotNull(engine.login(repeaterKey, "password"))
        assertEquals(
            LOGIN_FRAME,
            login.frame.hex(),
        )
        assertEquals(RequestState.WAITING, engine.sessions.value.getValue(repeaterKey).login)

        now = 9_000L
        assertTrue(engine.receive(loginOk.decodeHex()))
        val signedIn = engine.sessions.value.getValue(repeaterKey)
        assertEquals(RequestState.ANSWERED, signedIn.login)
        assertEquals(AdminRole.ADMIN, signedIn.role)
        assertEquals(9_000L, signedIn.loggedInAt)
        assertEquals(MeshCoreRoute.Direct(0x02, "aabb".decodeHex()), signedIn.route)

        val status = assertNotNull(engine.requestStatus(repeaterKey))
        assertEquals(
            "0202aabbda793d534dd3ac1a3544dc9b4b2f102f4a44ae76",
            status.frame.hex(),
            "goes direct on the learned route",
        )
        assertTrue(status.wait.direct)
        assertTrue(engine.receive(statusAnswer.decodeHex()))
        val withStatus = engine.sessions.value.getValue(repeaterKey)
        assertEquals(RequestState.ANSWERED, withStatus.statusState)
        assertEquals(4012, withStatus.status?.batteryMillivolts)
        assertNull(withStatus.statusTag)

        // A direct send that is never answered drops the route, so the command after it floods.
        assertTrue(engine.timeOut(repeaterKey, AdminWait(AdminWait.Kind.CLI, ts + 9, direct = true)))
        assertNull(engine.sessions.value.getValue(repeaterKey).route)
        val cli = assertNotNull(engine.cli(repeaterKey, "  ver "))
        assertEquals("0900da79216d51966aad824fcd9f4dac52c853469971", cli.frame.hex())
        assertTrue(engine.receive(cliAnswer.decodeHex()))
        assertEquals(
            listOf(true to "ver", false to "v1.18.0-test (Build: 15-Oct-2026)"),
            engine.sessions.value.getValue(repeaterKey).console.map { it.outgoing to it.text },
        )
    }

    @Test
    fun `an unanswered login ends as no answer and a late status wait does not touch a newer one`() {
        val engine = engine()
        engine.open(contact())
        val login = assertNotNull(engine.login(repeaterKey, "wrong"))

        assertTrue(engine.timeOut(repeaterKey, login.wait))
        assertEquals(RequestState.NO_ANSWER, engine.sessions.value.getValue(repeaterKey).login)

        val first = assertNotNull(engine.requestStatus(repeaterKey))
        val second = assertNotNull(engine.requestStatus(repeaterKey))
        assertFalse(engine.timeOut(repeaterKey, first.wait), "the first request was replaced by the second")
        assertEquals(RequestState.WAITING, engine.sessions.value.getValue(repeaterKey).statusState)
        assertTrue(engine.timeOut(repeaterKey, second.wait))
        assertEquals(RequestState.NO_ANSWER, engine.sessions.value.getValue(repeaterKey).statusState)
    }

    @Test
    fun `the console stays closed until an admin sign-in`() {
        val engine = engine()
        engine.open(contact())

        assertNull(engine.cli(repeaterKey, "ver"))
        assertNull(engine.cli("00".repeat(32), "ver"))
    }

    @Test
    fun `frames for nobody we opened are not ours`() {
        val engine = engine()

        assertFalse(engine.receive(cliAnswer.decodeHex()))
        assertFalse(engine.open(contact().copy(publicKey = ("01" + "00".repeat(31)).decodeHex())))
    }

    @Test
    fun `a room server login carries the posts-since time and a longer plaintext`() {
        val engine = engine()
        engine.open(contact(type = RepeaterAdminEngine.MESHCORE_ROOM))

        val repeaterLogin = assertNotNull(engine().also { it.open(contact()) }.login(repeaterKey, "hello"))
        val roomLogin = assertNotNull(engine.login(repeaterKey, "hello"))

        // 4 + 5 bytes fit one AES block; 4 + 4 + 5 still do, so both are the same size but differ in content.
        assertEquals(repeaterLogin.frame.size, roomLogin.frame.size)
        assertTrue(repeaterLogin.frame != roomLogin.frame)
    }

    @Test
    fun `command risk sorts reads then changes and lock-outs`() {
        assertEquals(CliRisk.READ_ONLY, cliRisk("ver"))
        assertEquals(CliRisk.READ_ONLY, cliRisk(" Get  radio "))
        assertEquals(CliRisk.READ_ONLY, cliRisk("neighbors"))
        assertEquals(CliRisk.CHANGE, cliRisk("set name Hill"))
        assertEquals(CliRisk.CHANGE, cliRisk("reboot"))
        assertEquals(CliRisk.CHANGE, cliRisk("clock sync"))
        assertEquals(CliRisk.CHANGE, cliRisk("something new"))
        assertEquals(CliRisk.LOCKOUT, cliRisk("password hunter2"))
        assertEquals(CliRisk.LOCKOUT, cliRisk("set radio 869.618,62.5,8,5"))
        assertEquals(CliRisk.LOCKOUT, cliRisk("SET FREQ 869.5"))
        assertEquals(CliRisk.LOCKOUT, cliRisk("erase"))
        assertEquals(CliRisk.LOCKOUT, cliRisk("region home madrid"))
        assertEquals(CliRisk.CHANGE, cliRisk("set txdelay 1"), "only the word tx itself counts")
    }

    @Test
    fun `the rising clock never repeats and follows a later clock`() {
        var seconds = 100L
        val clock = RisingClock { seconds }

        assertEquals(listOf(100L, 101L, 102L), List(3) { clock.next() })
        seconds = 500L
        assertEquals(500L, clock.next())
        seconds = 50L
        assertEquals(501L, clock.next(), "a clock that jumps back still rises")
    }

    @Test
    fun `durations read as days then hours and minutes`() {
        assertEquals("45s", formatDuration(45))
        assertEquals("2m", formatDuration(150))
        assertEquals("1h 1m", formatDuration(3_660))
        assertEquals("1d 0h 0m", formatDuration(86_400))
        assertEquals("da29e95b…b7be69d0", shortKey(repeaterKey))
    }
}

private const val LOGIN_FRAME =
    "1d00da79b5562e8fe654f94078b112e8a98ba7901f853ae695bed7e0e3910bad04966475ca4966c4" + "689ebf85d34cf7bdb73643d0b7"
