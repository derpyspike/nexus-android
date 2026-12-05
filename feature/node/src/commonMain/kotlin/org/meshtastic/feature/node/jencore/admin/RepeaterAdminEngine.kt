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

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.model.MESHCORE_MAX_CLI_BYTES
import org.meshtastic.core.model.MeshCoreAdminFrames
import org.meshtastic.core.model.MeshCoreAdminMessage
import org.meshtastic.core.model.MeshCoreIdentity
import org.meshtastic.core.model.MeshCoreNeighbourRequest
import org.meshtastic.core.model.MeshCoreRepeaterStatus
import org.meshtastic.core.model.MeshCoreRequest
import org.meshtastic.core.model.MeshCoreRoute
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.readMeshCoreAdminFrame
import org.meshtastic.core.model.readMeshCoreLoginReply

/** What the engine wants sent: a frame for the radio, and the wait that should end in an answer. */
data class AdminSend(val keyHex: String, val frame: ByteString, val wait: AdminWait)

/** A request that times out unless its answer arrives; [tag] tells this wait from a later one of the same kind. */
data class AdminWait(val kind: Kind, val tag: Long, val direct: Boolean) {
    enum class Kind {
        LOGIN,
        STATUS,
        CLI,
        GUEST,
    }
}

/**
 * The app's side of MeshCore remote admin, as the app's own MeshCore client: it builds login, status and CLI frames for
 * the repeaters the user opened, reads the answers, and keeps one [RepeaterSession] per repeater.
 *
 * It only builds frames and reads them; sending, waiting and storage are the caller's. Shared secrets live here, in
 * memory, for as long as the engine does.
 */
class RepeaterAdminEngine(
    private val me: MeshCoreIdentity,
    private val clock: RisingClock,
    private val nowMillis: () -> Long,
) {
    private val secrets = mutableMapOf<String, ByteString>()
    private val _sessions = MutableStateFlow<Map<String, RepeaterSession>>(emptyMap())

    val sessions: StateFlow<Map<String, RepeaterSession>> = _sessions.asStateFlow()

    val publicKeyHex: String
        get() = me.publicKey.hex()

    /** Starts (or keeps) the session for [contact]. False when no secret can be made with its key. */
    fun open(contact: RawTunnelContact): Boolean {
        val keyHex = contact.publicKey.hex()
        if (keyHex !in secrets) secrets[keyHex] = me.sharedSecret(contact.publicKey) ?: return false
        _sessions.update { all ->
            val existing = all[keyHex]
            all +
                (
                    keyHex to
                        (
                            existing?.copy(name = contact.name, nodeType = contact.nodeType)
                                ?: RepeaterSession(
                                    publicKeyHex = keyHex,
                                    name = contact.name,
                                    nodeType = contact.nodeType,
                                    hashSize = contact.hashSize ?: 1,
                                )
                            )
                    )
        }
        return true
    }

    private fun session(keyHex: String): RepeaterSession? = _sessions.value[keyHex]

    private fun edit(keyHex: String, change: (RepeaterSession) -> RepeaterSession) = _sessions.update { all ->
        all[keyHex]?.let { all + (keyHex to change(it)) } ?: all
    }

    private fun routeFor(session: RepeaterSession): MeshCoreRoute =
        session.route ?: MeshCoreRoute.Flood(session.hashSize)

    /**
     * A login. It always floods, so the answer comes back inside a PATH with a fresh route. An empty [password] asks a
     * repeater that already knows this identity as admin to let it back in.
     */
    @Suppress("ReturnCount")
    fun login(keyHex: String, password: String): AdminSend? {
        val session = session(keyHex) ?: return null
        val secret = secrets[keyHex] ?: return null
        val timestamp = clock.next()
        val frame =
            MeshCoreAdminFrames.login(
                me = me,
                peer = keyHex.decodeHex(),
                secret = secret,
                timestamp = timestamp,
                password = password,
                roomServer = session.nodeType == MESHCORE_ROOM,
                route = MeshCoreRoute.Flood(session.hashSize),
            )
        edit(keyHex) { it.copy(login = RequestState.WAITING) }
        return AdminSend(keyHex, frame, AdminWait(AdminWait.Kind.LOGIN, timestamp, direct = false))
    }

    @Suppress("ReturnCount")
    fun requestStatus(keyHex: String): AdminSend? {
        val session = session(keyHex) ?: return null
        val secret = secrets[keyHex] ?: return null
        val timestamp = clock.next()
        val route = routeFor(session)
        val frame =
            MeshCoreAdminFrames.request(me, keyHex.decodeHex(), secret, timestamp, MeshCoreRequest.GET_STATUS, route)
        edit(keyHex) { it.copy(statusState = RequestState.WAITING, statusTag = timestamp) }
        return AdminSend(keyHex, frame, AdminWait(AdminWait.Kind.STATUS, timestamp, route is MeshCoreRoute.Direct))
    }

    /** A [query] any signed-in client may make; null before a login was answered. */
    @Suppress("ReturnCount")
    fun query(keyHex: String, query: GuestQuery): AdminSend? {
        val session = session(keyHex)?.takeIf { it.signedIn } ?: return null
        val secret = secrets[keyHex] ?: return null
        val timestamp = clock.next()
        val route = routeFor(session)
        val extra = if (query == GuestQuery.NEIGHBOURS) MeshCoreNeighbourRequest.extra() else ByteArray(RESERVED_BYTES)
        val frame =
            MeshCoreAdminFrames.request(me, keyHex.decodeHex(), secret, timestamp, query.requestType, route, extra)
        edit(keyHex) { it.copy(guest = it.guest + (query to GuestAnswer(RequestState.WAITING, tag = timestamp))) }
        return AdminSend(keyHex, frame, AdminWait(AdminWait.Kind.GUEST, timestamp, route is MeshCoreRoute.Direct))
    }

    /** A CLI command; null when the session is not admin or the command is empty or too long. */
    @Suppress("ReturnCount")
    fun cli(keyHex: String, command: String): AdminSend? {
        val session = session(keyHex)?.takeIf { it.isAdmin } ?: return null
        val secret = secrets[keyHex] ?: return null
        val text = command.trim()
        if (text.isEmpty() || text.encodeToByteArray().size > MESHCORE_MAX_CLI_BYTES) return null
        val timestamp = clock.next()
        val route = routeFor(session)
        val frame = MeshCoreAdminFrames.cli(me, keyHex.decodeHex(), secret, timestamp, text, route)
        edit(keyHex) { it.copy(console = it.console + ConsoleLine(nowMillis(), outgoing = true, text = text)) }
        return AdminSend(keyHex, frame, AdminWait(AdminWait.Kind.CLI, timestamp, route is MeshCoreRoute.Direct))
    }

    /**
     * Ends [wait] if its answer never came. A direct send that went unanswered drops the route, so the next request
     * floods and learns a new one. True when the session changed.
     */
    fun timeOut(keyHex: String, wait: AdminWait): Boolean {
        val before = session(keyHex) ?: return false
        edit(keyHex) { session ->
            val dropped = if (wait.direct) session.copy(route = null) else session
            when (wait.kind) {
                AdminWait.Kind.LOGIN ->
                    if (session.login == RequestState.WAITING) dropped.copy(login = RequestState.NO_ANSWER) else session

                AdminWait.Kind.STATUS ->
                    if (session.statusTag == wait.tag) {
                        dropped.copy(statusState = RequestState.NO_ANSWER, statusTag = null)
                    } else {
                        session
                    }

                // A CLI answer is not tied to its command, so only the route is forgotten.
                AdminWait.Kind.CLI -> dropped

                AdminWait.Kind.GUEST -> {
                    val query = session.guest.entries.firstOrNull { it.value.tag == wait.tag }?.key
                    if (query == null) {
                        session
                    } else {
                        dropped.copy(guest = session.guest + (query to GuestAnswer(RequestState.NO_ANSWER)))
                    }
                }
            }
        }
        return session(keyHex) != before
    }

    /** Reads a raw MeshCore [frame]; true when it was an answer for one of our sessions. */
    fun receive(frame: ByteString): Boolean {
        val peers = secrets.mapKeys { (keyHex, _) -> keyHex.decodeHex() }
        val message = readMeshCoreAdminFrame(frame, me, peers) ?: return false
        val keyHex = message.peer.hex()
        when (message) {
            is MeshCoreAdminMessage.Response -> onResponse(keyHex, message)

            is MeshCoreAdminMessage.Text ->
                edit(keyHex) {
                    it.copy(console = it.console + ConsoleLine(nowMillis(), outgoing = false, text = message.text))
                }

            is MeshCoreAdminMessage.PathOnly -> edit(keyHex) { it.copy(route = message.learnedRoute) }
        }
        return true
    }

    private fun onResponse(keyHex: String, message: MeshCoreAdminMessage.Response) {
        edit(keyHex) { session ->
            val routed = message.learnedRoute?.let { session.copy(route = it) } ?: session
            val status = MeshCoreRepeaterStatus.read(message.data)
            val login = readMeshCoreLoginReply(message.data)
            val query = session.guest.entries.firstOrNull { it.value.tag == message.tag }?.key
            when {
                query != null ->
                    routed.copy(
                        guest =
                        session.guest +
                            (query to GuestAnswer(RequestState.ANSWERED, data = message.data, at = nowMillis())),
                    )

                session.statusTag != null && message.tag == session.statusTag && status != null ->
                    routed.copy(
                        statusState = RequestState.ANSWERED,
                        status = status,
                        statusAt = nowMillis(),
                        statusTag = null,
                    )

                session.login == RequestState.WAITING && login != null ->
                    routed.copy(login = RequestState.ANSWERED, loginReply = login, loggedInAt = nowMillis())

                else -> routed
            }
        }
    }

    companion object {
        const val MESHCORE_REPEATER = 2
        const val MESHCORE_ROOM = 3

        /** Zeros after the request type; for telemetry the first is an inverse permission mask, so 0 asks for all. */
        private const val RESERVED_BYTES = 4
    }
}
