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
package org.meshtastic.desktop.tray

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.TrayState
import org.meshtastic.desktop.notification.DesktopOS

/** Renders the platform tray: StatusNotifierItem on Linux, Compose's AWT tray elsewhere. */
@Composable
internal fun ApplicationScope.DesktopTray(
    title: String,
    trayState: TrayState,
    trayIcon: Painter,
    tooltip: String,
    items: List<TrayMenuItem>,
    onActivate: () -> Unit,
    onRegistrationChange: (Boolean) -> Unit,
) {
    if (DesktopOS.current() == DesktopOS.Linux) {
        // AWT's tray is XEmbed, which GNOME and Plasma only proxy — and the proxy drops clicks. Speak
        // StatusNotifierItem directly instead; Compose's Tray would just plant an inert icon here.
        SniTrayEffect(
            isDarkTheme = isSystemInDarkTheme(),
            title = title,
            tooltip = tooltip,
            menuItems = items,
            onActivate = onActivate,
            onShow = onActivate,
            onRegistrationChange = onRegistrationChange,
        )
    } else {
        Tray(
            state = trayState,
            icon = trayIcon,
            tooltip = tooltip,
            onAction = onActivate,
            menu = {
                items.forEach { item ->
                    Item(item.label, onClick = item.onClick, enabled = item.enabled)
                }
            },
        )
    }
}
