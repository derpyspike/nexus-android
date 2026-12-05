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
package org.meshtastic.core.prefs.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.koin.core.annotation.Single
import org.meshtastic.core.prefs.di.AnalyticsDataStore
import org.meshtastic.core.prefs.di.AppDataStore
import org.meshtastic.core.prefs.di.CustomEmojiDataStore
import org.meshtastic.core.prefs.di.FilterDataStore
import org.meshtastic.core.prefs.di.HomoglyphEncodingDataStore
import org.meshtastic.core.prefs.di.MapConsentDataStore
import org.meshtastic.core.prefs.di.MapDataStore
import org.meshtastic.core.prefs.di.MapTileProviderDataStore
import org.meshtastic.core.prefs.di.MeshDataStore
import org.meshtastic.core.prefs.di.MeshLogDataStore
import org.meshtastic.core.prefs.di.UiDataStore
import org.meshtastic.core.prefs.store.PrefsKey
import org.meshtastic.core.prefs.store.PrefsStore
import org.meshtastic.core.prefs.store.prefsKeyFor
import org.meshtastic.core.repository.SettingsBackup
import org.meshtastic.core.repository.SettingsRestoreResult

/*
 * The file: {"format":"jentastic-settings","version":1,"stores":{"ui":{"some-key":{"t":"string","v":"..."}}}}.
 * Each value says its own type, because JSON alone cannot tell an Int from a Long or a Double, and a store keeps them
 * apart.
 */

internal const val SETTINGS_FORMAT = "jentastic-settings"
internal const val SETTINGS_VERSION = 1

private const val TYPE_BOOLEAN = "bool"
private const val TYPE_INT = "int"
private const val TYPE_LONG = "long"
private const val TYPE_DOUBLE = "double"
private const val TYPE_STRING = "string"
private const val TYPE_SET = "set"

private val json = Json { prettyPrint = true }

private fun encodeValue(value: Any): JsonObject? = when (value) {
    is Boolean ->
        buildJsonObject {
            put("t", TYPE_BOOLEAN)
            put("v", value)
        }

    is Int ->
        buildJsonObject {
            put("t", TYPE_INT)
            put("v", value)
        }

    is Long ->
        buildJsonObject {
            put("t", TYPE_LONG)
            put("v", value)
        }

    is Double ->
        buildJsonObject {
            put("t", TYPE_DOUBLE)
            put("v", value)
        }

    is String ->
        buildJsonObject {
            put("t", TYPE_STRING)
            put("v", value)
        }

    is Set<*> ->
        buildJsonObject {
            put("t", TYPE_SET)
            put("v", JsonArray(value.filterIsInstance<String>().sorted().map(::JsonPrimitive)))
        }

    else -> null
}

private fun decodeValue(element: JsonElement): Any? {
    val entry = element as? JsonObject ?: return null
    val value = entry["v"]
    val primitive = value as? JsonPrimitive
    return when ((entry["t"] as? JsonPrimitive)?.content) {
        TYPE_BOOLEAN -> primitive?.takeIf { !it.isString }?.booleanOrNull

        TYPE_INT -> primitive?.takeIf { !it.isString }?.intOrNull

        TYPE_LONG -> primitive?.takeIf { !it.isString }?.longOrNull

        TYPE_DOUBLE -> primitive?.takeIf { !it.isString }?.doubleOrNull

        TYPE_STRING -> primitive?.takeIf { it.isString }?.content

        TYPE_SET ->
            (value as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }?.toSet()

        else -> null
    }
}

/**
 * The backup text for [stores]: store name to its values by key name. Values of a shape no store holds are left out.
 */
internal fun encodeSettings(stores: Map<String, Map<String, Any>>): String {
    val root = buildJsonObject {
        put("format", SETTINGS_FORMAT)
        put("version", SETTINGS_VERSION)
        put(
            "stores",
            JsonObject(
                stores.mapValues { (_, values) ->
                    JsonObject(
                        values.entries
                            .sortedBy { it.key }
                            .mapNotNull { (key, value) -> encodeValue(value)?.let { key to it } }
                            .toMap(),
                    )
                },
            ),
        )
    }
    return json.encodeToString(JsonElement.serializer(), root)
}

/** What a backup text holds: the values per store, and how many entries could not be read. */
internal data class DecodedSettings(val stores: Map<String, Map<String, Any>>, val skipped: Int)

/** The stores in [text], or null when it is not a settings backup of a version this app knows. */
internal fun decodeSettings(text: String): DecodedSettings? {
    val root =
        try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
    val stores = root?.get("stores") as? JsonObject
    val known =
        (root?.get("format") as? JsonPrimitive)?.content == SETTINGS_FORMAT &&
            (root["version"] as? JsonPrimitive)?.intOrNull == SETTINGS_VERSION
    if (!known || stores == null) return null
    var skipped = 0
    val decoded = stores.mapValues { (_, values) ->
        (values as? JsonObject)
            .orEmpty()
            .mapNotNull { (key, element) ->
                val value = decodeValue(element)
                if (value == null) skipped++
                value?.let { key to it }
            }
            .toMap()
    }
    return DecodedSettings(decoded, skipped)
}

@Suppress("LongParameterList")
@Single
class SettingsBackupImpl(
    analytics: AnalyticsDataStore,
    app: AppDataStore,
    customEmoji: CustomEmojiDataStore,
    filter: FilterDataStore,
    homoglyph: HomoglyphEncodingDataStore,
    mapConsent: MapConsentDataStore,
    map: MapDataStore,
    mapTileProvider: MapTileProviderDataStore,
    mesh: MeshDataStore,
    meshLog: MeshLogDataStore,
    ui: UiDataStore,
) : SettingsBackup {
    // The radio store is left out on purpose: it names the device this phone is paired with, which means nothing on
    // another phone and would point the app at a radio that is not there.
    private val stores: Map<String, PrefsStore> =
        mapOf(
            "analytics" to analytics,
            "app" to app,
            "custom_emoji" to customEmoji,
            "filter" to filter,
            "homoglyph" to homoglyph,
            "map_consent" to mapConsent,
            "map" to map,
            "map_tile_provider" to mapTileProvider,
            "mesh" to mesh,
            "mesh_log" to meshLog,
            "ui" to ui,
        )

    override suspend fun export(): String =
        encodeSettings(stores.mapValues { (_, store) -> store.data.first().entries() })

    override suspend fun restore(text: String): SettingsRestoreResult {
        val decoded = decodeSettings(text) ?: return SettingsRestoreResult.NotABackup
        var written = 0
        var groups = 0
        decoded.stores.forEach { (name, values) ->
            val store = stores[name] ?: return@forEach
            groups++
            store.edit { editor ->
                editor.clear()
                values.forEach { (key, value) ->
                    prefsKeyFor(key, value)?.let {
                        @Suppress("UNCHECKED_CAST")
                        editor[it as PrefsKey<Any>] = value
                        written++
                    }
                }
            }
        }
        return SettingsRestoreResult.Restored(stores = groups, values = written, skipped = decoded.skipped)
    }
}
