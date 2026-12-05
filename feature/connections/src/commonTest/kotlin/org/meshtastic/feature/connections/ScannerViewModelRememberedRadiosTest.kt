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
package org.meshtastic.feature.connections

import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.meshtastic.core.testing.TestDataFactory
import org.meshtastic.feature.connections.model.DeviceListEntry
import org.meshtastic.feature.connections.model.DiscoveredDevices
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ScannerViewModelRememberedRadiosTest {
    private lateinit var harness: ScannerViewModelHarness
    private lateinit var viewModel: ScannerViewModel

    @BeforeTest
    fun setUp() {
        harness = ScannerViewModelHarness()
        Dispatchers.setMain(harness.testDispatcher)
        viewModel = harness.buildBase()
    }

    @AfterTest
    fun tearDown() {
        harness.clearViewModel(viewModel)
        Dispatchers.resetMain()
    }

    @Test
    fun `a radio keeps its badge after its database is switched away`() = runTest {
        val node = TestDataFactory.createTestNode(num = 0x1234, longName = "Jenny Base", shortName = "JB")
        val radio = DeviceListEntry.Tcp(name = "Meshtastic", fullAddress = "t192.168.1.50")

        viewModel.recentTcpDevicesForUi.test {
            harness.baseDevicesFlow.value = DiscoveredDevices(recentTcpDevices = listOf(radio.copy(node = node)))
            assertEquals("T192.168.1.50\t4660\tJB\tJenny Base", harness.uiPrefs.rememberedRadios.value)

            // Disconnected: the default database knows no node for this radio.
            harness.baseDevicesFlow.value = DiscoveredDevices(recentTcpDevices = listOf(radio))
            val shown = expectMostRecentItem().single().node
            assertEquals("JB", shown?.user?.short_name)
            assertEquals("Jenny Base", shown?.user?.long_name)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
