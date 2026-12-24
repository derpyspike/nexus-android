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
package org.meshtastic.feature.node.nexus

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.navigation.JenCoreRoute
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.adsb_desc
import org.meshtastic.core.resources.adsb_title
import org.meshtastic.core.resources.nexus_automation
import org.meshtastic.core.resources.nexus_automation_desc
import org.meshtastic.core.resources.nexus_fake_position
import org.meshtastic.core.resources.nexus_fake_position_desc
import org.meshtastic.core.resources.nexus_fleet_desc
import org.meshtastic.core.resources.nexus_fleet_title
import org.meshtastic.core.resources.nexus_group_automate
import org.meshtastic.core.resources.nexus_group_configure
import org.meshtastic.core.resources.nexus_group_monitor
import org.meshtastic.core.resources.nexus_group_other
import org.meshtastic.core.resources.nexus_groups
import org.meshtastic.core.resources.nexus_groups_desc
import org.meshtastic.core.resources.nexus_jc_desc
import org.meshtastic.core.resources.nexus_jc_title
import org.meshtastic.core.resources.nexus_lists
import org.meshtastic.core.resources.nexus_lists_desc
import org.meshtastic.core.resources.nexus_node_lists
import org.meshtastic.core.resources.nexus_node_lists_desc
import org.meshtastic.core.resources.nexus_report_channel_stats_desc
import org.meshtastic.core.resources.nexus_report_chip_stats_desc
import org.meshtastic.core.resources.nexus_report_config_dump_desc
import org.meshtastic.core.resources.nexus_report_firewall_stats_desc
import org.meshtastic.core.resources.nexus_report_heap_desc
import org.meshtastic.core.resources.nexus_report_hop_matrix_desc
import org.meshtastic.core.resources.nexus_report_rl_buckets_desc
import org.meshtastic.core.resources.nexus_scan
import org.meshtastic.core.resources.nexus_scan_desc
import org.meshtastic.core.resources.nexus_sleep
import org.meshtastic.core.resources.nexus_sleep_desc
import org.meshtastic.core.resources.nexus_tool_features
import org.meshtastic.core.resources.nexus_tool_features_desc
import org.meshtastic.core.resources.nexus_tool_firewall
import org.meshtastic.core.resources.nexus_tool_firewall_desc
import org.meshtastic.core.resources.nexus_tool_teledia
import org.meshtastic.core.resources.nexus_tool_teledia_desc
import org.meshtastic.core.resources.nexus_tool_tier
import org.meshtastic.core.resources.nexus_tool_tier_desc
import org.meshtastic.core.resources.send_later
import org.meshtastic.core.resources.send_later_desc
import org.meshtastic.core.ui.icon.CalendarMonth
import org.meshtastic.core.ui.icon.ChannelUtilization
import org.meshtastic.core.ui.icon.Code
import org.meshtastic.core.ui.icon.ConfigChannels
import org.meshtastic.core.ui.icon.DataArray
import org.meshtastic.core.ui.icon.DeviceSleep
import org.meshtastic.core.ui.icon.Groups
import org.meshtastic.core.ui.icon.HopCount
import org.meshtastic.core.ui.icon.Layers
import org.meshtastic.core.ui.icon.Memory
import org.meshtastic.core.ui.icon.MeshHub
import org.meshtastic.core.ui.icon.MeshRadio
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.NearMe
import org.meshtastic.core.ui.icon.Nodes
import org.meshtastic.core.ui.icon.PinDrop
import org.meshtastic.core.ui.icon.Search
import org.meshtastic.core.ui.icon.SecurityShield
import org.meshtastic.core.ui.icon.ShieldCheck
import org.meshtastic.core.ui.icon.Speed
import org.meshtastic.core.ui.icon.Storage
import org.meshtastic.core.ui.icon.Tune
import org.meshtastic.feature.node.model.NexusReportKind

/** A screen the home tab links to; [route] gets the node the tab is aimed at, or 0. */
private class HomeTool(
    val key: String,
    val title: StringResource,
    val summary: StringResource,
    val icon: @Composable () -> ImageVector,
    val route: (Int) -> JenCoreRoute,
)

private val CONFIGURE_TOOLS =
    listOf(
        HomeTool(
            "features",
            Res.string.nexus_tool_features,
            Res.string.nexus_tool_features_desc,
            { MeshtasticIcons.Tune },
        ) {
            JenCoreRoute.NexusConfig(it, NexusConfigPage.FEATURES.name)
        },
        HomeTool(
            "firewall",
            Res.string.nexus_tool_firewall,
            Res.string.nexus_tool_firewall_desc,
            { MeshtasticIcons.SecurityShield },
        ) {
            JenCoreRoute.NexusConfig(it, NexusConfigPage.DROPS.name)
        },
        HomeTool("tier", Res.string.nexus_tool_tier, Res.string.nexus_tool_tier_desc, { MeshtasticIcons.Layers }) {
            JenCoreRoute.NexusConfig(it, NexusConfigPage.TIER.name)
        },
        HomeTool(
            "teledia",
            Res.string.nexus_tool_teledia,
            Res.string.nexus_tool_teledia_desc,
            { MeshtasticIcons.ChannelUtilization },
        ) {
            JenCoreRoute.NexusConfig(it, NexusConfigPage.TELEDIA.name)
        },
        HomeTool("sleep", Res.string.nexus_sleep, Res.string.nexus_sleep_desc, { MeshtasticIcons.DeviceSleep }) {
            JenCoreRoute.NexusConfig(it, NexusConfigPage.SLEEP.name)
        },
        HomeTool("jencore", Res.string.nexus_jc_title, Res.string.nexus_jc_desc, { MeshtasticIcons.MeshRadio }) {
            JenCoreRoute.NexusJenCore(it)
        },
        HomeTool("lists", Res.string.nexus_lists, Res.string.nexus_lists_desc, { MeshtasticIcons.ConfigChannels }) {
            JenCoreRoute.NexusLists(it)
        },
        HomeTool(
            "nodelists",
            Res.string.nexus_node_lists,
            Res.string.nexus_node_lists_desc,
            { MeshtasticIcons.Nodes },
        ) {
            JenCoreRoute.NexusNodeLists(it)
        },
        HomeTool("groups", Res.string.nexus_groups, Res.string.nexus_groups_desc, { MeshtasticIcons.Groups }) {
            JenCoreRoute.NexusGroups(it)
        },
    )

private fun reportTool(kind: NexusReportKind, summary: StringResource, icon: @Composable () -> ImageVector) =
    HomeTool(kind.name, kind.titleRes, summary, icon) { JenCoreRoute.NexusReport(kind.name, it) }

/** The fleet first, then the reports that get their own entry, in the order shown. */
private val MONITOR_TOOLS =
    listOf(
        HomeTool("fleet", Res.string.nexus_fleet_title, Res.string.nexus_fleet_desc, { MeshtasticIcons.MeshHub }) {
            JenCoreRoute.NexusFleet(it)
        },
        HomeTool("scan", Res.string.nexus_scan, Res.string.nexus_scan_desc, { MeshtasticIcons.Search }) {
            JenCoreRoute.NexusConfig(it, NexusConfigPage.SCAN.name)
        },
        reportTool(NexusReportKind.FIREWALL_STATS, Res.string.nexus_report_firewall_stats_desc) {
            MeshtasticIcons.ShieldCheck
        },
        reportTool(NexusReportKind.HOP_MATRIX, Res.string.nexus_report_hop_matrix_desc) { MeshtasticIcons.HopCount },
        reportTool(NexusReportKind.CHIP_STATS, Res.string.nexus_report_chip_stats_desc) { MeshtasticIcons.Memory },
        reportTool(NexusReportKind.CHANNEL_STATS, Res.string.nexus_report_channel_stats_desc) {
            MeshtasticIcons.ChannelUtilization
        },
        reportTool(NexusReportKind.HEAP, Res.string.nexus_report_heap_desc) { MeshtasticIcons.Storage },
        reportTool(NexusReportKind.RL_BUCKETS, Res.string.nexus_report_rl_buckets_desc) { MeshtasticIcons.Speed },
        reportTool(NexusReportKind.CONFIG_DUMP, Res.string.nexus_report_config_dump_desc) {
            MeshtasticIcons.DataArray
        },
    )

private val AUTOMATE_TOOLS =
    listOf(
        HomeTool(
            "automation",
            Res.string.nexus_automation,
            Res.string.nexus_automation_desc,
            { MeshtasticIcons.Code },
        ) {
            JenCoreRoute.NexusAutomation(it)
        },
        HomeTool("sendlater", Res.string.send_later, Res.string.send_later_desc, { MeshtasticIcons.CalendarMonth }) {
            JenCoreRoute.NexusScheduled
        },
    )

private val ADSB_TOOL =
    HomeTool("adsb", Res.string.adsb_title, Res.string.adsb_desc, { MeshtasticIcons.NearMe }) { JenCoreRoute.NexusAdsb }
private val FAKE_POSITION_TOOL =
    HomeTool(
        "fakepos",
        Res.string.nexus_fake_position,
        Res.string.nexus_fake_position_desc,
        { MeshtasticIcons.PinDrop },
    ) {
        JenCoreRoute.NexusFakePosition(it)
    }

@Composable
private fun ToolGroup(tint: NexusTint, tools: List<HomeTool>, nodeNum: Int, onOpen: (JenCoreRoute) -> Unit) {
    NexusToolCard(
        tint = tint,
        tools =
        tools.map { tool ->
            NexusToolEntry(
                key = tool.key,
                title = stringResource(tool.title),
                summary = stringResource(tool.summary),
                icon = tool.icon(),
                onClick = { onOpen(tool.route(nodeNum)) },
            )
        },
    )
}

/**
 * The tools in four groups, each one card in its own colour, so the list reads as "set up, watch, automate, other" and
 * not as eighteen equal rows. Setting up comes first: it is what the tab is opened for most.
 */
internal fun LazyListScope.nexusTools(nodeNum: Int, showFakePosition: Boolean, onOpen: (JenCoreRoute) -> Unit) {
    item(key = "configure-title") { NexusSectionLabel(stringResource(Res.string.nexus_group_configure)) }
    item(key = "configure") { ToolGroup(NexusTint.CONFIGURE, CONFIGURE_TOOLS, nodeNum, onOpen) }
    item(key = "monitor-title") { NexusSectionLabel(stringResource(Res.string.nexus_group_monitor)) }
    item(key = "monitor") { ToolGroup(NexusTint.MONITOR, MONITOR_TOOLS, nodeNum, onOpen) }
    item(key = "automate-title") { NexusSectionLabel(stringResource(Res.string.nexus_group_automate)) }
    item(key = "automate") { ToolGroup(NexusTint.AUTOMATE, AUTOMATE_TOOLS, nodeNum, onOpen) }
    item(key = "other-title") { NexusSectionLabel(stringResource(Res.string.nexus_group_other)) }
    item(key = "other") {
        ToolGroup(
            NexusTint.OTHER,
            listOfNotNull(ADSB_TOOL, FAKE_POSITION_TOOL.takeIf { showFakePosition }),
            nodeNum,
            onOpen,
        )
    }
}
