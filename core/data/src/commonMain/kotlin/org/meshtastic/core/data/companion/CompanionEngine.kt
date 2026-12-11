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
package org.meshtastic.core.data.companion

import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.model.COMPANION_MAX_ATTEMPTS
import org.meshtastic.core.model.CompanionChannel
import org.meshtastic.core.model.CompanionContact
import org.meshtastic.core.model.CompanionConversation
import org.meshtastic.core.model.CompanionData
import org.meshtastic.core.model.CompanionDelivery
import org.meshtastic.core.model.CompanionMessage
import org.meshtastic.core.model.MESHCORE_KNOWN_REGIONS
import org.meshtastic.core.model.MESHCORE_MAX_NAME_BYTES
import org.meshtastic.core.model.MESHCORE_MAX_TEXT_BYTES
import org.meshtastic.core.model.MeshCoreAdminFrames
import org.meshtastic.core.model.MeshCoreAdminMessage
import org.meshtastic.core.model.MeshCoreChannel
import org.meshtastic.core.model.MeshCoreCompanionFrames
import org.meshtastic.core.model.MeshCoreCompanionMessage
import org.meshtastic.core.model.MeshCoreCompanionPayload
import org.meshtastic.core.model.MeshCoreFrameInfo
import org.meshtastic.core.model.MeshCoreFrameParser
import org.meshtastic.core.model.MeshCoreIdentity
import org.meshtastic.core.model.MeshCoreNodeType
import org.meshtastic.core.model.MeshCoreRegion
import org.meshtastic.core.model.MeshCoreRoute
import org.meshtastic.core.model.MeshCoreShare
import org.meshtastic.core.model.MeshCoreTextType
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.RawTunnelPacket
import org.meshtastic.core.model.decodeMeshCoreGroupText
import org.meshtastic.core.model.detectRegion
import org.meshtastic.core.model.isMeshCoreAdvertSigned
import org.meshtastic.core.model.readMeshCoreAdminFrame
import org.meshtastic.core.model.readMeshCoreCompanionFrame
import org.meshtastic.core.model.readMeshCoreLoginReply
import org.meshtastic.core.repository.CompanionSendResult
import org.meshtastic.core.repository.RoomLogin

/** A frame the engine wants on air, and for a DM attempt the wait that ends in a retry. */
data class CompanionSend(val frame: ByteString, val retry: CompanionRetry? = null)

/** Retry [messageId] unless its ACK came within [afterMillis]. */
data class CompanionRetry(val messageId: String, val attempt: Int, val afterMillis: Long)

/**
 * The virtual companion's MeshCore chat logic, without coroutines or storage: it reads heard frames into [data], and
 * builds the frames to send (adverts, DMs with retries, ACKs and PATH answers, channel messages, room sign-ins).
 */
@Suppress("TooManyFunctions")
class CompanionEngine(
    private val me: MeshCoreIdentity,
    initial: CompanionData,
    private val nowMillis: () -> Long,
    private val newId: () -> String,
    /** Regions the user saved, checked with the known ones when naming a heard transport code. */
    private val savedRegions: () -> List<MeshCoreRegion> = { emptyList() },
) {
    var data: CompanionData = initial
        private set

    /** Room servers we asked to sign in to, by public key hex. */
    var rooms: Map<String, RoomLogin> = emptyMap()
        private set

    private val secrets = mutableMapOf<String, ByteString>()
    private val attemptSentAt = mutableMapOf<String, Long>()
    private var lastTimestamp = 0L

    val publicKeyHex: String = me.publicKey.hex()

    /** Seconds that rise on every call, so no two sends share a timestamp. */
    private fun nextTimestamp(): Long {
        lastTimestamp = maxOf(nowMillis() / MILLIS, lastTimestamp + 1)
        return lastTimestamp
    }

    private fun secretFor(keyHex: String): ByteString? =
        secrets[keyHex] ?: keyHex.decodeHexOrNull()?.let(me::sharedSecret)?.also { secrets[keyHex] = it }

    private fun contact(keyHex: String) = data.contacts.firstOrNull { it.publicKeyHex == keyHex }

    private fun editContact(keyHex: String, change: (CompanionContact) -> CompanionContact) {
        data = data.copy(contacts = data.contacts.map { if (it.publicKeyHex == keyHex) change(it) else it })
    }

    private fun editMessage(id: String, change: (CompanionMessage) -> CompanionMessage) {
        data = data.copy(messages = data.messages.map { if (it.id == id) change(it) else it })
    }

    private fun addMessage(message: CompanionMessage) {
        data = data.copy(messages = (data.messages + message).takeLast(MAX_MESSAGES))
    }

    private fun CompanionContact.route(): MeshCoreRoute {
        val length = outPathLength
        val path = outPathHex?.decodeHexOrNull()
        return if (length != null && path != null) {
            MeshCoreRoute.Direct(length, path)
        } else {
            floodRoute(scopeOf(regionScope))
        }
    }

    /** A flood with our path hash size, scoped to [scope] (the default region unless told otherwise). */
    private fun floodRoute(scope: String? = data.profile.regionScope): MeshCoreRoute.Flood = MeshCoreRoute.Flood(
        hashSize = data.profile.pathHashSize.coerceIn(1, MAX_HASH_SIZE),
        region = scope?.takeIf { it.isNotBlank() }?.let(MeshCoreRegion::hashtag),
    )

    /** The region a channel's messages go to: its own, none, or the default. */
    private fun scopeOf(channel: CompanionChannel): String? = scopeOf(channel.regionScope)

    /** A channel's or contact's own scope: unset means the default, [CompanionChannel.NO_REGION] none. */
    private fun scopeOf(own: String?): String? = when (own) {
        null -> data.profile.regionScope
        CompanionChannel.NO_REGION -> null
        else -> own
    }

    private fun regions(): List<MeshCoreRegion> {
        val ours =
            listOfNotNull(data.profile.regionScope) +
                data.channels.mapNotNull { it.regionScope } +
                data.contacts.mapNotNull { it.regionScope }
        return (MESHCORE_KNOWN_REGIONS + savedRegions() + ours.filter { it.isNotBlank() }.map(MeshCoreRegion::hashtag))
            .distinctBy { it.key }
    }

    /** [this] with what the radio measured and the frame says about its way here. */
    private fun CompanionMessage.heardAs(info: MeshCoreFrameInfo, packet: RawTunnelPacket) = copy(
        rssi = packet.rssi,
        snr = packet.snr,
        frequencyError = packet.frequencyError,
        codingRate = packet.codingRate,
        sfTier = packet.sfTier,
        routeType = info.routeType,
        path = info.pathHashes.map { it.hex() },
        hashSize = info.pathHashSize,
        region = info.detectRegion(regions())?.name,
    )

    private fun CompanionMessage.withPath(info: MeshCoreFrameInfo): List<String> {
        val path = info.pathHashes.joinToString(">") { it.hex() }
        return if (path in otherPaths) otherPaths else (otherPaths + path).take(MAX_PATHS)
    }

    fun setData(change: (CompanionData) -> CompanionData) {
        data = change(data)
    }

    // ---- receiving ----

    /** Reads one heard frame; returns the frames to send back (ACKs, PATH answers). */
    @Suppress("ReturnCount")
    fun receive(packet: RawTunnelPacket): List<CompanionSend> {
        if (packet.kind != RawTunnelKind.MESHCORE) return emptyList()
        val info = packet.meshCore ?: MeshCoreFrameParser.parse(packet.frame) ?: return emptyList()
        return when (info.payloadType) {
            MeshCoreCompanionPayload.ADVERT -> {
                receiveAdvert(info)
                emptyList()
            }

            MeshCoreCompanionPayload.GRP_TXT -> {
                receiveGroupText(info, packet)
                emptyList()
            }

            else -> receiveDirect(packet, info)
        }
    }

    @Suppress("ReturnCount")
    private fun receiveAdvert(info: MeshCoreFrameInfo) {
        val key = info.publicKey ?: return
        val keyHex = key.hex()
        if (keyHex == publicKeyHex || !isMeshCoreAdvertSigned(info.payload)) return
        val timestamp = info.advertTimestamp ?: 0
        val existing = contact(keyHex)
        if (existing != null) {
            if (timestamp <= existing.advertTimestamp) return
            editContact(keyHex) {
                it.copy(
                    name = info.nodeName ?: it.name,
                    nodeType = info.nodeType ?: it.nodeType,
                    lastHeard = nowMillis(),
                    advertTimestamp = timestamp,
                    latitudeI = info.latitudeI,
                    longitudeI = info.longitudeI,
                )
            }
            return
        }
        if (!data.profile.autoAdd) return
        addContact(
            CompanionContact(
                publicKeyHex = keyHex,
                name = info.nodeName ?: keyHex.take(PREFIX_CHARS),
                nodeType = info.nodeType ?: MeshCoreNodeType.CHAT,
                lastHeard = nowMillis(),
                advertTimestamp = timestamp,
                latitudeI = info.latitudeI,
                longitudeI = info.longitudeI,
            ),
        )
    }

    private fun addContact(contact: CompanionContact) {
        var contacts = data.contacts + contact
        if (contacts.size > MAX_CONTACTS) {
            val oldest = contacts.filter { !it.favourite }.minByOrNull { it.lastHeard }
            contacts = contacts - setOfNotNull(oldest)
        }
        data = data.copy(contacts = contacts)
    }

    @Suppress("ReturnCount")
    private fun receiveGroupText(info: MeshCoreFrameInfo, packet: RawTunnelPacket) {
        val (channel, text) =
            data.channels.firstNotNullOfOrNull { channel ->
                val key = channel.keyHex.decodeHexOrNull() ?: return@firstNotNullOfOrNull null
                decodeMeshCoreGroupText(info.payload, listOf(MeshCoreChannel(channel.name, key)))?.let { channel to it }
            } ?: return
        val conversation = CompanionConversation.channel(channel.keyHex)
        val own =
            data.messages.firstOrNull {
                it.outgoing && it.conversation == conversation && it.timestamp == text.timestamp && it.text == text.text
            }
        if (own != null && text.sender == data.profile.name) {
            editMessage(own.id) { it.copy(echoes = it.echoes + 1, otherPaths = it.withPath(info)) }
            return
        }
        val seen =
            data.messages.firstOrNull {
                !it.outgoing &&
                    it.conversation == conversation &&
                    it.timestamp == text.timestamp &&
                    it.sender == text.sender &&
                    it.text == text.text
            }
        if (seen != null) {
            editMessage(seen.id) { it.copy(copies = it.copies + 1, otherPaths = it.withPath(info)) }
            return
        }
        addMessage(
            CompanionMessage(
                id = newId(),
                conversation = conversation,
                outgoing = false,
                sender = text.sender,
                text = text.text,
                timestamp = text.timestamp,
                at = nowMillis(),
                delivery = CompanionDelivery.RECEIVED,
                hops = info.pathHashes.size,
            )
                .heardAs(info, packet),
        )
    }

    private fun receiveDirect(packet: RawTunnelPacket, info: MeshCoreFrameInfo): List<CompanionSend> {
        val peers = data.contacts.mapNotNull { c -> secretFor(c.publicKeyHex)?.let { c.publicKeyHex to it } }
        val byKey = peers.associate { (hex, secret) -> hex.decodeHex() to secret }
        receiveRoomLogin(packet.frame, byKey)
        return when (val message = readMeshCoreCompanionFrame(packet.frame, me, byKey)) {
            is MeshCoreCompanionMessage.Ack -> {
                acknowledge(message.ack)
                emptyList()
            }

            is MeshCoreCompanionMessage.Path -> {
                val keyHex = message.peer.hex()
                editContact(keyHex) {
                    it.copy(
                        outPathLength = message.route.pathLength,
                        outPathHex = message.route.path.hex(),
                        lastHeard = nowMillis(),
                    )
                }
                message.ack?.let(::acknowledge)
                emptyList()
            }

            is MeshCoreCompanionMessage.Text -> receiveText(message, packet, info, byKey)

            null -> emptyList()
        }
    }

    private fun receiveRoomLogin(frame: ByteString, peers: Map<ByteString, ByteString>) {
        if (rooms.values.none { it == RoomLogin.WAITING }) return
        val response = readMeshCoreAdminFrame(frame, me, peers) as? MeshCoreAdminMessage.Response ?: return
        val keyHex = response.peer.hex()
        if (rooms[keyHex] == RoomLogin.WAITING && readMeshCoreLoginReply(response.data) != null) {
            rooms = rooms + (keyHex to RoomLogin.SIGNED_IN)
        }
    }

    private fun acknowledge(ack: ByteString) {
        val hex = ack.hex()
        val message =
            data.messages.firstOrNull { it.delivery == CompanionDelivery.SENDING && it.ackHex == hex } ?: return
        val sentAt = attemptSentAt.remove(message.id)
        editMessage(message.id) {
            it.copy(
                delivery = CompanionDelivery.DELIVERED,
                roundTripMillis = sentAt?.let { start -> nowMillis() - start },
            )
        }
    }

    @Suppress("ReturnCount")
    private fun receiveText(
        message: MeshCoreCompanionMessage.Text,
        packet: RawTunnelPacket,
        info: MeshCoreFrameInfo,
        peers: Map<ByteString, ByteString>,
    ): List<CompanionSend> {
        // CLI text belongs to the repeater admin screen.
        if (message.textType == MeshCoreTextType.CLI) return emptyList()
        val keyHex = message.peer.hex()
        val secret = peers[message.peer] ?: return emptyList()
        val sender = contact(keyHex) ?: return emptyList()
        editContact(keyHex) { it.copy(lastHeard = nowMillis()) }
        val answer =
            message.floodPath?.let { path ->
                MeshCoreCompanionFrames.pathReturn(
                    me,
                    message.peer,
                    secret,
                    path,
                    message.ack,
                    floodRoute(scopeOf(sender.regionScope)),
                )
            } ?: MeshCoreCompanionFrames.ack(message.ack, sender.route())
        val conversation = CompanionConversation.dm(keyHex)
        val author =
            message.authorPrefix?.let { prefix ->
                data.contacts.firstOrNull { it.publicKeyHex.startsWith(prefix.hex()) }?.name ?: prefix.hex()
            } ?: sender.name
        val seen =
            data.messages.any {
                !it.outgoing &&
                    it.conversation == conversation &&
                    it.timestamp == message.timestamp &&
                    it.text == message.text
            }
        if (!seen) {
            addMessage(
                CompanionMessage(
                    id = newId(),
                    conversation = conversation,
                    outgoing = false,
                    sender = author,
                    text = message.text,
                    timestamp = message.timestamp,
                    at = nowMillis(),
                    delivery = CompanionDelivery.RECEIVED,
                    hops = info.pathHashes.size.takeIf { message.floodPath != null },
                )
                    .heardAs(info, packet),
            )
        }
        // A retry of a message we already have still gets its ACK: ours may have been lost.
        return listOf(CompanionSend(answer))
    }

    // ---- sending ----

    sealed interface Built {
        data class Ok(val send: CompanionSend, val messageId: String? = null) : Built

        data class Refused(val reason: CompanionSendResult) : Built
    }

    @Suppress("ReturnCount")
    fun advert(flood: Boolean, latitudeI: Int?, longitudeI: Int?): Built {
        val name = data.profile.name.trim()
        if (name.isEmpty()) return Built.Refused(CompanionSendResult.NO_NAME)
        val withLocation = data.profile.shareLocation && latitudeI != null && longitudeI != null
        val frame =
            MeshCoreCompanionFrames.advert(
                me,
                nextTimestamp(),
                name,
                latitudeI.takeIf { withLocation },
                longitudeI.takeIf { withLocation },
                zeroHop = !flood,
                flood = floodRoute(),
            )
        return Built.Ok(CompanionSend(frame))
    }

    @Suppress("ReturnCount")
    fun text(contactKeyHex: String, text: String): Built {
        val body = text.trim()
        if (body.isEmpty() || body.encodeToByteArray().size > MESHCORE_MAX_TEXT_BYTES) {
            return Built.Refused(CompanionSendResult.TOO_LONG)
        }
        val contact = contact(contactKeyHex) ?: return Built.Refused(CompanionSendResult.UNKNOWN_TARGET)
        val secret = secretFor(contactKeyHex) ?: return Built.Refused(CompanionSendResult.UNKNOWN_TARGET)
        val timestamp = nextTimestamp()
        val route = contact.route()
        val out = MeshCoreCompanionFrames.text(me, contactKeyHex.decodeHex(), secret, timestamp, 0, body, route)
        val id = newId()
        addMessage(
            CompanionMessage(
                id = id,
                conversation = CompanionConversation.dm(contactKeyHex),
                outgoing = true,
                text = body,
                timestamp = timestamp,
                at = nowMillis(),
                delivery = CompanionDelivery.SENDING,
                attempts = 1,
                ackHex = out.ack.hex(),
            )
                .sentAlong(route),
        )
        attemptSentAt[id] = nowMillis()
        return Built.Ok(CompanionSend(out.frame, CompanionRetry(id, 1, timeoutFor(route))), id)
    }

    /**
     * The next attempt of [retry] when its ACK has not come: a direct attempt that went unanswered drops the route, so
     * the next one floods. After [COMPANION_MAX_ATTEMPTS] the message is marked failed and null comes back.
     */
    @Suppress("ReturnCount")
    fun retry(retry: CompanionRetry): CompanionSend? {
        val message = data.messages.firstOrNull { it.id == retry.messageId } ?: return null
        if (message.delivery != CompanionDelivery.SENDING || message.attempts != retry.attempt) return null
        val keyHex = CompanionConversation.contactKey(message.conversation) ?: return null
        val contact = contact(keyHex)
        if (contact?.outPathLength != null) editContact(keyHex) { it.copy(outPathLength = null, outPathHex = null) }
        val secret = secretFor(keyHex)
        if (message.attempts >= COMPANION_MAX_ATTEMPTS || contact == null || secret == null) {
            attemptSentAt.remove(message.id)
            editMessage(message.id) { it.copy(delivery = CompanionDelivery.FAILED, ackHex = null) }
            return null
        }
        val route = floodRoute(scopeOf(contact.regionScope))
        val out =
            MeshCoreCompanionFrames.text(
                me,
                keyHex.decodeHex(),
                secret,
                message.timestamp,
                message.attempts,
                message.text,
                route,
            )
        val attempt = message.attempts + 1
        editMessage(message.id) { it.copy(attempts = attempt, ackHex = out.ack.hex()).sentAlong(route) }
        attemptSentAt[message.id] = nowMillis()
        return CompanionSend(out.frame, CompanionRetry(message.id, attempt, timeoutFor(route)))
    }

    /** Marks a DM whose frame the radio refused as failed. */
    fun notSent(messageId: String) {
        attemptSentAt.remove(messageId)
        editMessage(messageId) { it.copy(delivery = CompanionDelivery.FAILED, ackHex = null) }
    }

    @Suppress("ReturnCount")
    fun channelText(channelKeyHex: String, text: String): Built {
        val name = data.profile.name.trim()
        if (name.isEmpty()) return Built.Refused(CompanionSendResult.NO_NAME)
        val body = text.trim()
        if (body.isEmpty() || body.encodeToByteArray().size > MESHCORE_MAX_TEXT_BYTES) {
            return Built.Refused(CompanionSendResult.TOO_LONG)
        }
        val channel = data.channels.firstOrNull { it.keyHex == channelKeyHex }
        val key = channel?.keyHex?.decodeHexOrNull() ?: return Built.Refused(CompanionSendResult.UNKNOWN_TARGET)
        val timestamp = nextTimestamp()
        val route = floodRoute(scopeOf(channel))
        val frame = MeshCoreCompanionFrames.groupText(MeshCoreChannel(channel.name, key), timestamp, name, body, route)
        val id = newId()
        addMessage(
            CompanionMessage(
                id = id,
                conversation = CompanionConversation.channel(channelKeyHex),
                outgoing = true,
                sender = name,
                text = body,
                timestamp = timestamp,
                at = nowMillis(),
                delivery = CompanionDelivery.SENT,
            )
                .sentAlong(route),
        )
        return Built.Ok(CompanionSend(frame), id)
    }

    @Suppress("ReturnCount")
    fun roomLogin(contactKeyHex: String, password: String): Built {
        val contact = contact(contactKeyHex) ?: return Built.Refused(CompanionSendResult.UNKNOWN_TARGET)
        val secret = secretFor(contactKeyHex) ?: return Built.Refused(CompanionSendResult.UNKNOWN_TARGET)
        val frame =
            MeshCoreAdminFrames.login(
                me = me,
                peer = contactKeyHex.decodeHex(),
                secret = secret,
                timestamp = nextTimestamp(),
                password = password,
                roomServer = contact.nodeType == MeshCoreNodeType.ROOM,
                route = floodRoute(scopeOf(contact.regionScope)),
            )
        rooms = rooms + (contactKeyHex to RoomLogin.WAITING)
        return Built.Ok(CompanionSend(frame))
    }

    fun roomTimedOut(contactKeyHex: String) {
        if (rooms[contactKeyHex] == RoomLogin.WAITING) rooms = rooms + (contactKeyHex to RoomLogin.NO_ANSWER)
    }

    /** Records how we sent it: route type, hash size and region for a flood, the path for a direct send. */
    private fun CompanionMessage.sentAlong(route: MeshCoreRoute): CompanionMessage = when (route) {
        is MeshCoreRoute.Flood ->
            copy(
                routeType = if (route.region != null) ROUTE_TRANSPORT_FLOOD else ROUTE_FLOOD,
                hashSize = route.hashSize,
                region = route.region?.name,
                path = emptyList(),
            )

        is MeshCoreRoute.Direct ->
            copy(
                routeType = ROUTE_DIRECT,
                hashSize = route.hashSize,
                region = null,
                path =
                route.path.toByteArray().toList().chunked(route.hashSize) { bytes ->
                    bytes.joinToString("") { (it.toInt() and BYTE_MASK).toString(HEX_RADIX).padStart(2, '0') }
                },
            )
    }

    // ---- contacts and channels ----

    @Suppress("ReturnCount")
    fun addShared(share: MeshCoreShare): Boolean {
        when (share) {
            is MeshCoreShare.Contact -> {
                val keyHex = share.publicKey.hex()
                if (keyHex == publicKeyHex || contact(keyHex) != null) return false
                if (secretFor(keyHex) == null) return false
                addContact(
                    CompanionContact(
                        publicKeyHex = keyHex,
                        name = share.name.ifBlank { keyHex.take(PREFIX_CHARS) }.take(MESHCORE_MAX_NAME_BYTES),
                        nodeType = share.nodeType,
                        manual = true,
                    ),
                )
                return true
            }

            is MeshCoreShare.Channel -> return addChannel(share.name, share.secret.hex())
        }
    }

    fun addChannel(name: String, keyHex: String): Boolean {
        val key = keyHex.lowercase()
        val valid = key.decodeHexOrNull()?.size.let { it == CHANNEL_KEY_SIZE || it == 2 * CHANNEL_KEY_SIZE }
        if (!valid || name.isBlank() || data.channels.any { it.keyHex == key }) return false
        data = data.copy(channels = data.channels + CompanionChannel(name.trim(), key))
        return true
    }

    companion object {
        const val MAX_MESSAGES = 3000
        const val MAX_CONTACTS = 300
        private const val MAX_HASH_SIZE = 3
        private const val MAX_PATHS = 8
        private const val ROUTE_TRANSPORT_FLOOD = 0
        private const val ROUTE_FLOOD = 1
        private const val ROUTE_DIRECT = 2
        private const val BYTE_MASK = 0xFF
        private const val HEX_RADIX = 16
        private const val MILLIS = 1000L
        private const val PREFIX_CHARS = 8
        private const val CHANNEL_KEY_SIZE = 16
        private const val FLOOD_TIMEOUT_MS = 20_000L
        private const val DIRECT_TIMEOUT_MS = 8_000L
        private const val DIRECT_PER_HOP_MS = 3_000L

        fun timeoutFor(route: MeshCoreRoute): Long = when (route) {
            is MeshCoreRoute.Flood -> FLOOD_TIMEOUT_MS
            is MeshCoreRoute.Direct -> DIRECT_TIMEOUT_MS + DIRECT_PER_HOP_MS * route.hops
        }
    }
}

private val HEX = Regex("^([0-9a-fA-F]{2})*$")

internal fun String.decodeHexOrNull(): ByteString? = if (HEX.matches(this)) lowercase().decodeHex() else null
