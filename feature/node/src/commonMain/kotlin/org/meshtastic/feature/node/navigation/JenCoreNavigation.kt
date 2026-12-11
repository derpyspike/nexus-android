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
package org.meshtastic.feature.node.navigation

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.meshtastic.core.common.state.HiddenFeaturesUnlock
import org.meshtastic.core.navigation.JenCoreRoute
import org.meshtastic.feature.node.adsb.AdsbScreen
import org.meshtastic.feature.node.adsb.AdsbViewModel
import org.meshtastic.feature.node.component.NexusRepliesViewModel
import org.meshtastic.feature.node.jencore.JenCoreScreen
import org.meshtastic.feature.node.jencore.JenCoreViewModel
import org.meshtastic.feature.node.jencore.companion.CompanionChatScreen
import org.meshtastic.feature.node.model.NexusReportKind
import org.meshtastic.feature.node.nexus.NexusAutomationScreen
import org.meshtastic.feature.node.nexus.NexusConfigScreen
import org.meshtastic.feature.node.nexus.NexusConfigViewModel
import org.meshtastic.feature.node.nexus.NexusFakePositionScreen
import org.meshtastic.feature.node.nexus.NexusFleetScreen
import org.meshtastic.feature.node.nexus.NexusGroupsScreen
import org.meshtastic.feature.node.nexus.NexusHomeTab
import org.meshtastic.feature.node.nexus.NexusJenCoreScreen
import org.meshtastic.feature.node.nexus.NexusJenCoreViewModel
import org.meshtastic.feature.node.nexus.NexusListsScreen
import org.meshtastic.feature.node.nexus.NexusNodeListsScreen
import org.meshtastic.feature.node.nexus.NexusReportScreen
import org.meshtastic.feature.node.nexus.NexusScheduledScreen
import org.meshtastic.feature.node.nexus.NexusViewModel
import org.meshtastic.feature.node.wardrive.WardriveScreen
import org.meshtastic.feature.node.wardrive.WardriveSessionScreen
import org.meshtastic.feature.node.wardrive.WardriveSessionViewModel
import org.meshtastic.feature.node.wardrive.WardriveViewModel

/** Top-level JenCore command console, plus the hidden wardrive screens it links to once unlocked. */
fun EntryProviderScope<NavKey>.jenCoreGraph(backStack: NavBackStack<NavKey>) {
    entry<JenCoreRoute.JenCore> {
        val viewModel: JenCoreViewModel = koinViewModel()
        val unlocked by koinInject<HiddenFeaturesUnlock>().unlocked.collectAsStateWithLifecycle()
        val nexusExchanges by koinViewModel<NexusRepliesViewModel>().exchanges.collectAsStateWithLifecycle()
        val nexusViewModel: NexusViewModel = koinViewModel { parametersOf(0) }
        JenCoreScreen(
            viewModel = viewModel,
            nexusExchanges = nexusExchanges,
            nexusTab = {
                NexusHomeTab(viewModel = nexusViewModel, showFakePosition = unlocked, onOpen = { backStack.add(it) })
            },
            onOpenWardrive = if (unlocked) ({ backStack.add(JenCoreRoute.Wardrive) }) else null,
        )
    }
    entry<JenCoreRoute.NexusReport> { args ->
        val viewModel: NexusViewModel = koinViewModel { parametersOf(args.nodeNum) }
        NexusReportScreen(
            viewModel = viewModel,
            kind = NexusReportKind.fromName(args.kind),
            onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() },
        )
    }
    entry<JenCoreRoute.NexusAutomation> { args ->
        val viewModel: NexusViewModel = koinViewModel { parametersOf(args.nodeNum) }
        NexusAutomationScreen(viewModel = viewModel, onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() })
    }
    nexusFleetEntries(backStack)
    entry<JenCoreRoute.NexusFakePosition> { args ->
        val viewModel: NexusViewModel = koinViewModel { parametersOf(args.nodeNum) }
        NexusFakePositionScreen(
            viewModel = viewModel,
            onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() },
        )
    }
    entry<JenCoreRoute.NexusConfig> { args ->
        val viewModel: NexusConfigViewModel = koinViewModel { parametersOf(args.nodeNum, args.page) }
        NexusConfigScreen(viewModel = viewModel, onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() })
    }
    entry<JenCoreRoute.Wardrive> {
        val viewModel: WardriveViewModel = koinViewModel()
        WardriveScreen(
            viewModel = viewModel,
            onOpenSession = { id -> backStack.add(JenCoreRoute.WardriveSession(id)) },
            onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() },
        )
    }
    entry<JenCoreRoute.WardriveSession> { args ->
        val viewModel: WardriveSessionViewModel = koinViewModel { parametersOf(args.sessionId) }
        WardriveSessionScreen(
            viewModel = viewModel,
            sessionId = args.sessionId,
            onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() },
        )
    }
}

/** The fleet, list, group and send-later screens of the Nexus tab. */
private fun EntryProviderScope<NavKey>.nexusFleetEntries(backStack: NavBackStack<NavKey>) {
    entry<JenCoreRoute.CompanionChat> { args ->
        CompanionChatScreen(
            conversation = args.conversation,
            onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() },
        )
    }
    entry<JenCoreRoute.NexusJenCore> { args ->
        val viewModel: NexusJenCoreViewModel = koinViewModel { parametersOf(args.nodeNum) }
        NexusJenCoreScreen(viewModel = viewModel, onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() })
    }
    entry<JenCoreRoute.NexusFleet> { args ->
        val viewModel: NexusViewModel = koinViewModel { parametersOf(args.nodeNum) }
        NexusFleetScreen(viewModel = viewModel, onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() })
    }
    entry<JenCoreRoute.NexusLists> { args ->
        val viewModel: NexusViewModel = koinViewModel { parametersOf(args.nodeNum) }
        NexusListsScreen(viewModel = viewModel, onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() })
    }
    entry<JenCoreRoute.NexusNodeLists> { args ->
        val viewModel: NexusViewModel = koinViewModel { parametersOf(args.nodeNum) }
        NexusNodeListsScreen(viewModel = viewModel, onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() })
    }
    entry<JenCoreRoute.NexusGroups> { args ->
        val viewModel: NexusViewModel = koinViewModel { parametersOf(args.nodeNum) }
        NexusGroupsScreen(viewModel = viewModel, onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() })
    }
    entry<JenCoreRoute.NexusScheduled> {
        val viewModel: NexusViewModel = koinViewModel { parametersOf(0) }
        NexusScheduledScreen(viewModel = viewModel, onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() })
    }
    entry<JenCoreRoute.NexusAdsb> {
        val viewModel: AdsbViewModel = koinViewModel()
        AdsbScreen(viewModel = viewModel, onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() })
    }
}
