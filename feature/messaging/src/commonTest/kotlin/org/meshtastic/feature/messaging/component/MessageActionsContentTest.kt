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
package org.meshtastic.feature.messaging.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.action_view_on_meshview
import org.meshtastic.core.resources.getString
import org.meshtastic.core.ui.theme.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MessageActionsContentTest {

    @Test
    fun `meshview row is hidden when no callback is supplied`() = runComposeUiTest {
        setContent { AppTheme { TestMessageActionsContent() } }

        onNodeWithText(getString(Res.string.action_view_on_meshview)).assertDoesNotExist()
    }

    @Test
    fun `meshview row invokes the callback`() = runComposeUiTest {
        var opened = 0
        setContent { AppTheme { TestMessageActionsContent(onViewOnMeshview = { opened++ }) } }

        onNodeWithText(getString(Res.string.action_view_on_meshview)).assertIsDisplayed().performClick()

        assertEquals(1, opened)
    }
}

@Composable
private fun TestMessageActionsContent(onViewOnMeshview: (() -> Unit)? = null) = MessageActionsContent(
    quickEmojis = emptyList(),
    onReply = {},
    onReact = {},
    onMoreReactions = {},
    onCopy = {},
    onViewOnMeshview = onViewOnMeshview,
    onSelect = {},
    onDelete = {},
    onStatus = {},
)
