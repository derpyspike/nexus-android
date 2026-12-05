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
package org.meshtastic.feature.node.component

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_commands
import org.meshtastic.core.resources.nexus_config
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.More
import org.meshtastic.feature.node.model.NexusCommand

@Composable
fun NexusCommandsMenu(onCommand: (NexusCommand) -> Unit, onConfigure: () -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(onClick = { expanded = true }) {
            Icon(imageVector = MeshtasticIcons.More, contentDescription = stringResource(Res.string.nexus_commands))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            NexusCommand.entries.forEach { command ->
                DropdownMenuItem(
                    text = { Text(stringResource(command.labelRes)) },
                    onClick = {
                        expanded = false
                        onCommand(command)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.nexus_config)) },
                onClick = {
                    expanded = false
                    onConfigure()
                },
            )
        }
    }
}
