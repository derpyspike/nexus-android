# Jentastic feature guide

[← Back to the README](../README.md)

Each section below opens for the details. The short overview is in the [README](../README.md#features).

<details>
<summary><b>💬 Chat and packet diagnostics</b></summary>

#### Signal metrics

- **RSSI and SNR** are shown for every received non-MQTT message, not only zero-hop/direct ones.
- The signal-quality screen's chart stacks a **frequency error / coding rate** panel under the RSSI/SNR/noise
  panel whenever the radio reported those Nexus diagnostics.
- **Direct messages** (zero-hop, non-MQTT) render their RSSI/SNR line in pastel pink so they stand out from
  relayed messages. Relayed messages keep the modem-preset-aware quality colours.
- **Relay node**: shown as `relay Name 0xAB` (short name + uppercase low byte), falling back to `0xAB` when the
  node is not known. Direct packets show the sender as the last relay, which is expected.
- **Hops**: shown as `used/start`, e.g. `2/5`, using the packet's `hop_start`. When the start value is unknown,
  the plain used count is shown.

#### Nexus diagnostics

Nexus firmware extends `MeshPacket` with receiver-side fields that upstream protobufs do not declare:

- `rx_frequency_error` (tag 63, fixed32 float, Hz)
- `rx_coding_rate` (tag 64, varint 1–7; display denominator is raw + 4)

The app parses these directly from the raw `FromRadio` bytes before Wire can discard them. Parsing is
bounds-checked and every failure path returns “absent”, so stock firmware, truncated packets and malformed
frames cannot break the receive pipeline.

- Chat shows `Δf -123 Hz` and `CR 7` only when present.
- With Nexus 2.8.301 or later, chat, the node list, traceroutes, the signal screen and the OxiCore packet log
  also show the **spreading factor and TIER detector** a packet arrived on: `SF7`, or `SF8 · tier 3` on a TIER
  side detector. A value outside SF5-12 or tier 0-3 is shown as its raw byte in red. Wardrive stores it too,
  exports it (`rx_sf_tier`, `sf`, `tier`) and adds an **SF/tier filter** to the session map.
- The same values are persisted on mesh logs for traceroute cards/details.

#### OK to MQTT

`Data.bitfield` bit 0 is exposed as an **OK-to-MQTT** flag:

- **✅** — sender marked the packet OK to forward over MQTT.
- **🚫** — sender marked it not OK.
- Nothing is shown on firmware that does not report the bitfield.

Shown in the chat diagnostics row and in the node list (from each node's latest packet).

#### ACK relays (`Relayed Nx by:`)

For sent messages the app stores every ACK it receives, including:

- the ACK's last relay byte (`relay_node`),
- the ACK's RSSI / SNR,
- Nexus frequency error / coding rate,
- hops used on the ACK's return path.

The bubble status and delivery dialog show:

```text
Relayed 2x by:
Node R2D2 0xAB · -127 dBm · +5.5 dB · Δf -120 Hz · CR 7 · 2 hops,
Node 0xCD · -101 dBm · +8.0 dB · Δf 34 Hz · CR 5 · 1 hop
```

The chat bubble includes the same detail inline; the delivery popup shows it over multiple lines.

> **Limitation:** these are ACK **return-path** relays and the ACK copy's signal metrics, not the relays that
> forwarded the original transmission. The mesh wire format only carries one `relay_node` byte per packet. Nexus
> firmware keeps a real forward-path list internally in `PacketHistory.relayed_by`, but does not expose it to
> the phone.

#### OxiCore metadata

When Nexus bridges an OxiCore/MeshCore frame, the chat diagnostics row adds an **MC** marker and the
OxiCore fields the firmware carries: route (`flood`/`direct`/`T-flood`/`T-direct`), hash width (`1B`/`2B`/`3B`),
path hops, region slot when known, relay (`0xAB12` or the last path hash), payload type, and the path tail
as whole public-key prefixes (marked with `…` when the firmware truncated it). RSSI, SNR, Δf and CR keep
showing alongside them.

#### Meshview packet lookup

- A **View on Meshview** action opens `https://meshview.meshtastic.es/packet/<packet id>` for a chat message
  (message actions sheet) and for every Meshtastic packet row in the debug log. Bridged OxiCore messages and
  raw tunnel frames do not get the action, because a Meshtastic Meshview has no entry for them.
- The instance is configurable in the debug panel's settings (gear icon): enter any `http`/`https` root, and the
  app appends `/packet/<id>`. A blank or invalid URL hides both actions.
- The default is the public community instance; run your own Meshview if you prefer.

</details>

<details>
<summary><b>📡 Node list and node details</b></summary>

- Shows **relay Name 0xAB**, **RSSI/SNR** for relayed nodes, and **FE/CR for direct nodes only** (those values
  are properties of a direct reception).
- Hops are rendered as `used/start` when the start limit is known.
- OK-to-MQTT is shown with the same ✅/🚫 marker.
- The infrastructure filter is **“Only infrastructure”** (replacing upstream's “Exclude infrastructure”).
- Unknown nodes use `No NodeInfo XXXX` names.
- Recent Wi-Fi/network devices keep **8** entries instead of 3.
- Filters include **Only OxiCore nodes** and a per-role filter (uncheck a role to hide it).
- Each node keeps a lifetime **packet count** and a **today** count (resets at UTC midnight), shown in the
  node row and available as **Total packets** / **Packets today** sort orders.
- **Settings → Node list → Reset packet counters** zeroes those counts for every node (the OxiCore flag is kept).
- Node rows and node details show a **`2.8+` / `2.7` firmware badge** beside the `!nodeid` from firmware
  metadata, or `2.8+` when the node number matches the `crc32(public_key)` canonical rule before metadata arrives.
- Node detail shows total/today packets plus **pie charts** for per-port and per-channel counts, and position
  history labels the source as manual, internal GPS or external GPS.

#### Requests on a chosen channel

In node details, the **Traceroute** and **Position** rows have two request buttons:

- the refresh button sends the request the default way, on the channel the node was last heard on;
- the channel button opens the radio's configured channels and sends the same request to that node **on the
  channel you pick**.

Both traceroute buttons share the 30-second traceroute cooldown.

</details>

<details>
<summary><b>📊 Traffic and relay statistics</b></summary>

**Traffic** (chart button in the Nodes app bar) has four tabs:

- **Channels** names decrypted channels 0–7 from the radio's channel set (e.g. `Madrid (Channel 1)`) and shows
  encrypted slots by hash.
- **Ports** groups decrypted packets by port number.
- **Nodes** ranks nodes by lifetime packet count.
- **Relays** groups every packet heard over the radio by its `relay_node` byte, the last byte of the node that
  last transmitted it.

Each relay card shows:

- packet count and share of all heard packets, split into direct and relayed;
- **RSSI**, **SNR** and **frequency error** as average, minimum and maximum (frequency error needs Nexus firmware);
- when that relay was last heard;
- the nodes the byte **could be**: every known node whose number ends in that byte, with nodes heard directly
  under that byte listed first.

Above the cards, **N relay bytes are shared by several nodes** opens the list of collisions: the bytes more than one
known node ends in, each with those nodes. For these a relay guess cannot tell the nodes apart. The list comes from
the node list alone, not from the time frame.

Pick 1 hour, 24 hours, 1 week or everything. Packets from MQTT and packets the phone sent itself are left out,
because they carry no radio reading. Rows are ordered by share and expand for more detail.

</details>

<details>
<summary><b>🧭 Traceroutes</b></summary>

- **Zero-hop broadcast traceroute** button in the Nodes app bar. It sends `hop_start = hop_limit = 0`,
  `want_ack = false` to the broadcast address, sharing the 30-second traceroute cooldown. Direct neighbours
  answer individually; the firmware ignores multi-hop broadcast traceroutes.
- The button opens a **grouped zero-hop results screen**: one card per broadcast with every direct neighbour
  that answered, its round-trip time, and the reception's RSSI/SNR/Δf/CR.
- Traceroute cards and the detail popup show **RSSI, SNR, Δf and CR** for the response packet, alongside the
  per-hop SNR, hops and round-trip duration. These are stored on the trace log itself.
- The result popup after a traceroute colours the **RSSI** by quality and names the **channel** the response
  arrived on (the channel number alone when the radio has no name for that slot).
- A traceroute to one node can be sent on a chosen channel from node details (see above).

#### Network graph

The hub button in the Traceroutes app bar. It draws the mesh **only from what the phone has already received**:
traceroutes that reached or passed it, and neighbour reports. It never requests anything.

- Nodes sit on rings around your radio: ring 1 are the nodes linked to it, ring 2 theirs, and so on; nodes with no
  chain of links to you go on an outer ring.
- A line means two nodes were seen to hear each other. Its colour is the weaker direction's average SNR (green from
  -5 dB, amber from -12 dB, red below); grey means no SNR was reported.
- Pinch to zoom, drag to move, tap a node to list only its links. Each link card gives both directions: newest SNR,
  average, and how often it was seen.
- The chips switch traceroutes and neighbour reports on and off as sources.

What is used: the forward path of every stored traceroute reply; the return path only of replies addressed to you
(an overheard reply's return path is unfinished); requests addressed to you; neighbour reports. A hop gets an SNR only
when the packet holds exactly one figure per hop. Hops next to a relay that did not name itself are not drawn. Links
disappear as the packet log is pruned.

#### Observed links on the node page

A node's detail page has an **Observed links** card when the same data shows links through it: for each other node,
the SNR this node measured and the SNR the other one measured, where known.

</details>

<details>
<summary><b>🛰️ OxiCore, files and vault</b></summary>

The **Nexus/Oxi/MeshCore** tab in the bottom navigation (called JenCore before 2.8.507) has these parts:

- **RAW mode** (top of Commands): **Check RAW mode** sends `/nexus-local FEATURES` and shows whether the radio
  passes raw frames to the app, with the time of the answer. If the radio says RAW is off, a dialog offers
  `/nexus-local FEATURES RAW ON`, and `/nexus-local SAVE` (ticked by default) so it survives a reboot. SAVE writes
  every current Nexus setting, not only RAW. Nothing is sent until you confirm. RAW also needs OxiCore on.
- When no raw frame has arrived for 15 minutes, or none ever, **Packets** and **Contacts** show a notice with
  the same check button.
- **Commands** runs local commands on the radio via `/nexus-local JC ...`: Status, Identity, Stats, Discover,
  Neighbors and Contacts. **Trace / Ping** takes a 1-, 2- or 4-byte trace and a typed hex hash/path. **Pick from
  contacts** opens a searchable list of the MeshCore contacts heard through the raw tunnel (newest first), plus
  any node of the node list marked OxiCore that has a key, and fills in the key prefix at the chosen size. Input
  that is not valid hex is rejected instead of being cleaned up. Replies arrive in the Nexus channel
  conversation.
- **Packets** merges converted-to-Meshtastic OxiCore packets with the firmware's raw `JRAW` tunnel frames
  (enable with **Check RAW mode**, or `/nexus FEATURES RAW_TUNNEL ON` on the radio). JRAW frames are only
  accepted from the connected radio itself. Each card shows:
  - the packet type as a coloured badge, where it came from (Converted, Raw MeshCore, Raw RNode) and the time;
  - **channel messages in clear text** when the app has the key: MeshCore's default **Public** channel and the
    `#test`, `#bot`, `#wardriving` and `#b0b0t` hashtag channels are decrypted in the app (AES-128, checked against the 2-byte MAC), with
    the sender's name and the time by the sender's clock. Other channels say that the app has no key;
  - the route type, the **path hash size** (1, 2 or 3 bytes) and the hop count, then the path as a row of
    hashes, each with the contact's name when exactly one known contact has that key prefix. A flood packet's
    path is the repeaters it already passed ("Travelled through"; an empty one means it was heard directly); a
    direct packet's path is what it still has ahead ("Still to visit");
  - RSSI, SNR, frequency error, coding rate, SF/tier, and the raw frame in copyable hex.
  Above the list: a search box (name, hash, message text, packet type), chips for **Readable messages**, the
  source and each packet type with its count (several can be on at once), and a bin that clears the stored raw
  frames after a confirmation.
- **Stats** (first chip in Packets) replaces the list with traffic figures for the packets currently shown, so
  they follow the search and filters: total, time span, packets per hour, average RSSI and SNR, how many channel
  messages were readable, a bar per hour for the last 24 hours, and breakdowns by packet type, repeaters passed,
  channel, last repeater before you, most active senders, route, hash size, SF/tier and source. The app keeps the newest
  500 raw frames and 5000 converted packets, so on a busy mesh the figures cover less than a day.
- **Contacts** lists MeshCore ADVERT contacts, grouped by type (repeaters, rooms, chat, sensors). Search by name
  or public key, filter by type or **Direct only**, and sort by last heard, name or signal. Each row shows a
  short key id, hop count and signal (RSSI coloured by quality), plus labels for the routing hash width
  (`1B`/`2B`/`3B`), the route type, the contact's **clock offset** and its advertised **position**. A clock more
  than five minutes off and coordinates that cannot be a place are shown in red. Tap a row for the advert time,
  the full public key (with a copy button), path and exact time.
- **OxiMesh nodes** answer the same commands with `OM` where Nexus writes `JT` (`OM UPTIME: ...`). The app reads
  both, so fleet rows, masks, RAW mode, lists, groups and reports work for OxiMesh nodes too, and each OxiMesh answer
  is labelled "OxiMesh". The reply text is shown exactly as it arrived.
- In the channel conversation, a bridged OxiCore message's path shows each hash with its name when exactly one known
  key fits it (`path 1a2b Hill → 3c4d`); the relay hash gets its name the same way.
- When the raw tunnel also heard a bridged channel message (same text, within 2 minutes), the chat row uses the raw
  copy: the **whole path** instead of the firmware's tail, its hash width, the **region name** when it is a known one,
  and `heard N× · longest path M hops` when several copies came in.
- **Manage a MeshCore repeater or room server** (expand a repeater or room contact, then **Manage**). The app signs
  in as its own MeshCore client, with a MeshCore identity of its own that is separate from the radio's. The identity
  is created on first use and kept in encrypted storage. The radio only carries the frames through the raw tunnel,
  so RAW mode must be on and the radio must listen on the MeshCore frequency (TIER MADRID does both on LR2021 boards).
  - **Check the key first:** the first time, the page shows the node's full public key and asks you to confirm it is
    the node you mean. Any node can copy a name, and your password is encrypted for that key.
  - **Sign in:** type the password (repeater default `password`, room server guest `hello`) or leave it empty if the
    node already knows this app as admin. A wrong password gets no reply at all, so after 45 seconds the page says
    there was no answer. Passwords are never stored.
  - **Status:** battery, uptime, send queue, noise floor, last RSSI/SNR, packet, flood and direct counters,
    duplicates, airtime, receive errors and the error flags (red when any is set). Guests may read it too.
  - **Console** (admin only): one-tap read-only commands (`ver`, `clock`, `neighbors`, `get …`), and a command box.
    Anything that is not known to be read-only asks first. Commands that can lock you out (`password`, `erase`,
    `set radio`, `set freq`, `set bw`/`sf`/`cr`, `set prv.key`, `set tx`, `region`, `start ota` …) ask with a red ⚠️
    warning. Answers arrive below, newest first, at most about 160 characters each.
  - **Route:** the first sign-in floods; the node's answer brings back the path to it, and later requests go direct
    along that path. A direct request that gets no answer drops the path, so the next one floods again.
  - **Node info** (anyone signed in, guests too): **Owner and version** (firmware version, name and owner text;
    firmware level 2 and newer, older nodes stay quiet), **Telemetry** (battery and sensors; guests get only the
    base readings) and **Neighbours** (the nodes it hears directly, newest first, with SNR and how long ago, up to 11
    per answer). Readings the app cannot decode are flagged in red, not hidden.
  - Not included yet: room server posts, and telling the node the way back (so its answers flood).
- **Trace** (expand a repeater or room contact, then **Trace**; or type a path in the Commands tab). The app builds the
  MeshCore TRACE itself and sends it through the raw tunnel, so it works like Manage: RAW mode on, MeshCore frequency.
  A contact trace goes out along the reversed advert path, through the node, and home the way the advert came; with no
  path it is a one-hop ping. Every repeater on the way adds the SNR it heard the frame with, and the page fills in each
  hop as copies are overheard, then shows how your radio heard the last copy and the round-trip time. Hashes wider than
  2 bytes are cut to 2, since a TRACE has no 3-byte width. If the last copy never comes back, the hops that answered
  keep their SNR and the page says so in red.
- **Regions:** a scoped flood carries a transport code made from its region's key. The app checks it against `#es`,
  `#es-centro`, `#de`, `#de-sued`, `#europe` and the regions you saved, and shows the name (`region #es`) in the
  packet list and in chat.
- **Discover repeaters** (Contacts tab). The app sends MeshCore's zero-hop discovery request through the raw tunnel and
  listens 30 seconds. Every repeater in direct range answers with its full key and the SNR it heard you with; the list
  shows that, how your radio heard the answer, and a **Trace** button for a one-hop trace. Only repeaters answer (not
  rooms or companions), each at most 4 requests every 2 minutes, and hidden repeaters or ones with forwarding off
  stay quiet.
- **Discover regions** (Contacts tab). A region's key comes from its name alone, so the app tries about 6 000 names
  (every country code, alone and with a compass part like `es-norte` or `de-sued`, Spanish and German regions and
  cities, continents) on the transport codes of the stored scoped floods, after the built-in and saved ones. Copies
  of one flood count once. A transport code is only 16 bits, so a guessed name fits a packet by chance about 9% of
  the time: a name that fits only one packet is marked in red and not saved. Type a name to try your own (a typed
  name is trusted with one packet). **Save** keeps the found regions, so packets and chat name them from then on; ✕
  forgets one. Only the first 40 packets no known name fits are tried against the whole list.
- **Channels decoded:** Public, `#test`, `#bot`, `#wardriving`, `#b0b0t`, `#meshcore`, `#hamradio`, `#madrid`,
  `#jokes` and `#testing`, plus every `JC:` (or old `MC:`) channel on the connected radio, hashtag or private, with its
  16- or 32-byte key.
- **Files** lists the radio's file manifest, downloads files over XModem, and uploads a phone file to a remote
  path. The **Vault** card downloads or opens `/nexus.bin` and shows the decoded Nexus vault: version, CRC,
  feature and filter masks, rate limits, aliases, macros, split/multi-SF, RNode/OxiCore settings, regions and
  flood limits. Secrets are shown only as set/not set, never printed.

#### Wardrive: walk test

On the wardrive screen. While a session records, the walk test traces **one node you pick** every so many seconds
(30 to 3600; the firmware answers one traceroute per 30 seconds). It runs only after you press Start, shows what it is
doing with a Stop button, and ends with the session.

- Every reply is stored in the session like any other packet, with your position.
- A reply that came **straight back** (no relay on the way out) also carries how that node heard you. It is stored as
  *remote SNR*, exported as `remote_snr_db`, and gets its own graph, so one walk measures the link both ways.
- The traceroute result dialog stays closed for the node being walked. A "no answer" notice can still appear.

#### Wardrive: import GeoJSON

**Import GeoJSON** on the wardrive screen reads a file this app exported and stores it as a new, finished session
named "Imported <date>". Estimate points in the file are not stored; they are worked out again from the packets.
Packets heard without a position were never in a GeoJSON file (they are only in the CSV), and the original session's
name is not in the file either.

#### Radio badges in the device list

The Connections screen shows each radio you have connected to with its short-name badge and long name, also while
you are disconnected. Every radio has its own node database, and the app looks the badges up in the active one, so
upstream loses them once it switches to the empty default database. Jentastic remembers each radio's own number,
short name and long name from the last time it saw them live, and fills them in when the live lookup has nothing.
The name reads as the long name with the radio's Bluetooth (or network) name in parentheses, like
`Jenny Base (Meshtastic_1a2b)`. A live name always wins, so a renamed radio updates the next time you connect. Serial ports are left out, since a
port is not one radio.

#### Settings backup

**Settings → Settings backup.** Saves the app's own settings as `jentastic-settings.json` and reads them back: look,
map and filter choices, the Nexus channel, starred commands, texts held for later. Restoring replaces each group of
settings the file contains and asks first, in red.

It is one half of a full backup. The other half is the existing database backup (messages, nodes, wardrive sessions,
the packet log), which is one file per radio. The paired radio itself is not in the settings file. The file can hold
private things such as map-tile addresses with keys in them.

</details>

<details>
<summary><b>🎛️ Nexus commands</b></summary>

Node detail has a **Nexus commands** overflow menu with:

| Label | Wire token |
| :--- | :--- |
| RSSI | `rssi` |
| TELEMETRY | `telemetry` |
| RT | `rt` |
| INFO | `info` |
| SETTINGS | `settings` |
| STATS | `stats` |

The app sends `/nexus-device !<8-hex-node-id> <token>` as a **broadcast text message** on the first configured
channel named **Jenny**, falling back to the first named **Nexus** (case-insensitive, trimmed). If neither
channel exists it shows a snackbar and sends nothing. The targeted command runs only on the node whose ID is in
the payload; the firmware's own security/authorisation rules still apply.

#### Reply cards

Commands and their replies always stay in the Nexus channel conversation. Node details and the OxiCore
**Commands** tab also show them as **Nexus replies** cards: the command, when it was sent, and what came back.

- A reply is matched to the command it quotes. A message that quotes nothing joins the newest command its sender
  could be answering if it arrives within 90 seconds.
- Reply text is never dropped or rewritten. A line with a short label before `: ` is laid out as a label/value
  row; every other line is shown as it is.
- Paged answers are put in order by their `P<n>:` number. A gap is shown in red as missing pages. The firmware does
  not say how many pages there are, so pages lost after the last one received cannot be detected.
- A command with no answer after 90 seconds shows **No reply** in red.

#### Nexus config (features and firewall)

Open it from the **Nexus** tab, or from **Nexus config** in a node's Nexus commands menu.

- **Target:** this radio (`/nexus-local`), one node (`/nexus-device`), a group (`/nexus-group <name>`) or
  broadcast (`/nexus`).
- **Tabs:** Features (`FEATURES`), Firewall in (`HEXDROPS` / `SETHEX`) and Firewall out (`HEXOUTDROPS` /
  `SETHEXOUT`).
- **Request mask** asks for the 64-bit mask. Each node that answers gets a card; **Edit** turns its mask into one
  switch per bit. **Start from empty** edits without reading first.
- A write always sends the whole mask as hex. The hex is a number with the lowest bits in the last digit, as the
  firmware prints it.
- Only a reply of the exact form `<label> 0x<1-16 hex digits>` is read as a mask. Anything else stays a plain reply.
- A set bit the app has no name for is listed as `bit N` and sent back unchanged unless you turn it off.
- Every write goes through a confirmation that shows the target, the exact command and the bits that change.
  Warnings are in red: bits that can stop a node from hearing further commands (`TEXT`, `ADMIN`, `PKI`,
  `PKI_LOCAL`, `RL_TEXT`), a group or broadcast target (every node replaces its whole mask), and a write made
  without reading the mask first.
- Changes stay in the node's memory until it runs `SAVE`. The app does not send `SAVE`.
- **Request drop counts** (one node only) asks for `FIREWALLSTATS`; each firewall switch then shows how many packets
  it dropped.
- When several nodes answer a group or broadcast request, **Differences between nodes** lists each switch that is not
  set the same everywhere, with who has it on and off.

#### Nexus tab

The last tab of the OxiCore screen gathers everything Nexus:

- **Channel in use.** Commands go out on the channel chosen under Settings → **Nexus channel**. "Automatic" is the
  first channel named Jenny, else Nexus. A chosen channel the radio does not have is reported, never replaced.
- **Command line** for the chosen target, with completion of command names and their arguments.
- **Tools:** Nexus config, the reports below, macros and cron.
- **Recent replies** as cards.

The same completion appears in the chat input for a line that starts with `/nexus` (or `/jt`, `/jent`,
`/jentastic`): first the dispatch word, then the command, then its arguments as a hint. The command list comes from
the firmware's `HELP` categories; a command that is not listed still works when typed.

#### Nexus reports

Each report screen has a target, a **Request** button and one card per node that answered.

| Report | Command | Laid out as |
| :--- | :--- | :--- |
| Firewall stats | `FIREWALLSTATS` | counters grouped as the firmware groups them |
| Hop matrix | `HOPMATRIX` | heat-map of hop start against hops used |
| Radio chip states | `LORACHIPSTATS` | bars |
| Channel stats | `CHANNELSTATS` | bars |
| Heap | `HEAP` | bar |
| Rate-limit buckets | `RL BUCKETS` | text only |
| Config dump | `FULLCONFIGDUMP` | text only |

- The **raw answer is always shown**, with the place of each lost page marked in red.
- Pages are put back in number order. The firmware cuts pages in the middle of lines, so only lines that arrived
  whole are read: a line next to a missing page, and the text after a page's last line break, are never read as data.
- A line is laid out only when it has exactly the shape the firmware prints. Anything else stays text.
- **Save to file** writes the answer as text. **Compare with the one before** shows the lines that changed since the
  same node's previous answer, as long as both are among the last 300 messages of the Nexus channel.
- A config dump can hold keys and passwords; the screen says so in red.

#### Macros and cron

- **Request** reads `MACRO LIST` or `CRON LIST` (one at a time: the firmware pages one answer at a time).
- Store a macro (name up to 11 characters, command up to 127), run it (`MR`), delete it (`MACRO DEL`).
- Add a job: every N seconds (60 or more), daily at HH:MM UTC, or once at a unix time; command up to 63 characters.
  Delete it with `CRON REM <slot>`.
- Every change goes through a confirmation with the exact command. Deleting a job warns in red that jobs are removed
  by slot number, so an out-of-date list can remove a different job.

#### ADS-B aircraft (OxiMesh)

Nexus tab → **ADS-B aircraft**. An OxiMesh node with an LR2021 radio can listen on 1090 MHz for aircraft
(`SETADSB ON`, firmware built with the `adsb` feature) and send their frames to the phone over the raw tunnel as JRAW
type 3: batches of up to 14 frames, at most a second old. RAW (`RAW_TUNNEL_TO_PHONE`) has to be on, or nothing reaches
the phone; the screen warns when the node says it is off and offers to turn it on.

- **Status / Turn on / Turn off** send `SETADSB`, `SETADSB ON` and `SETADSB OFF` to the connected node, each after a
  confirm dialog. Turning on shows a red warning: the node then hears and sends nothing on the mesh until ADS-B is off
  again, and only the phone (or USB) can turn it off, since a remote command can't reach it. It is RAM only, so a
  reboot also ends it. The last reply and the node's own frame counters are shown.
- The app decodes the Mode S frames itself (DF17, and DF18 with a real address): call sign, barometric altitude,
  airborne position, ground speed and track or airspeed and heading, and vertical rate. Frames that fail their parity
  are counted as rejected and shown in red.
- **Positions:** an even and an odd frame at most 10 s apart give a position with no outside help. Until then a
  single frame is placed near the aircraft's previous position, or near the receiving node's own position. The last
  one is only right within 180 NM of the node and is marked in red ("one frame, placed near the node") in the list and
  outlined on the map.
- **Map and list:** a chip per aircraft with call sign (or ICAO address) and flight level, its track and a line to
  where it will be in a minute. Aircraft quiet for a minute turn grey; after 5 minutes they drop out. Nothing is
  stored: the list is live and gone after an app restart; **Clear list** empties it.
- **Main map:** the layers sheet has an **Aircraft (ADS-B)** switch (on by default) that draws the same aircraft over
  the mesh map, on MapLibre and Google maps.
- The firmware side was not tested on hardware yet (OxiMesh `6778892`); the decoder was checked against the examples
  of "The 1090 Megahertz Riddle".

#### Virtual MeshCore companion

OxiCore tab → **Companion**. A MeshCore chat node that lives in the app, with the app's own MeshCore identity (the
same one remote admin uses). The connected radio is only its antenna through the raw tunnel, so RAW mode must be on;
while the phone is disconnected the companion is offline and DMs sent to it then are lost.

- **Me:** type the name other nodes see (nothing is sent until there is one), choose whether adverts carry the
  connected node's position, and whether every node with a correctly signed advert is added. **Advert nearby**
  (zero-hop) and **Advert to the mesh** (flood) send a signed advert. Your contact link and QR code
  (`meshcore://contact/add?…`) let others add you.
- **Path hash size and region:** the Me tab sets the bytes each repeater adds to our floods (1, 2 or 3) and the
  default region scope (none, a known or saved region, or a typed one such as `#es-norte`). A scoped flood is a
  transport flood carrying the region's code, so only repeaters in that region pass it on. Each channel has its own
  **Region** button: default, none, or a region of its own.
- **Chats:** DMs and channel conversations, newest first, favourites on top, with unread counts.
- **DMs:** the first message floods; the PATH answer that carries the ACK teaches the route, and later messages go
  direct. A DM without an ACK is retried up to 3 times; an unanswered direct try drops the route so the next one
  floods. Bubbles show sending (try n of 3), delivered with the round trip, or not delivered in red. DMs that arrive
  are answered with an ACK (a PATH when they were flooded), also when a retry of one already shown comes in.
- **Channels:** Public is there from the start; join a hashtag channel by `#name`, a private one by its 16-byte hex
  key, or make a new private one (empty key). Each channel has a copyable `meshcore://channel/add?…` link. Copies of
  your own channel message heard back from repeaters are counted ("Repeated 3×").
- **Message details:** tap a bubble for the route and region, hops and hash size, the path with repeater names,
  RSSI, SNR, frequency error, coding rate and SF/tier, how many copies were heard and along which other paths (for
  your own channel messages: each repeated copy's path).
- **Contacts:** the heard-contacts list with the discovery tools as before; chat nodes and room servers get a
  **Message** button. **Add from link** takes a contact or channel link, or `meshcore://` plus an exported advert
  (only with a valid signature).
- **Room servers:** sign in with the room password (empty for guest) in the room's chat; its posts then arrive there
  with each author's name, and what you type is posted to the room.
- Chats, contacts and channels are kept in one app-wide file (`meshcore_companion.json`), shared by all radios.
  System notifications for companion DMs are not done yet.
- Checked against an independent Python reference (pynacl, cryptography): Ed25519 signatures (RFC 8032 tests 1 and
  2), adverts, DMs and their ACK codes, PATH answers and channel messages, byte for byte.

#### Packets: protocols, views and details

OxiCore tab → **Packets**.

- **Protocol switch:** All, Meshtastic (ordinary packets from the packet log), MeshCore (converted and raw) or RNode.
  Type chips follow the protocol: MeshCore payload types, Reticulum packet types or Meshtastic ports.
- **Views:** **Cards** as before, **Compact** (one line a packet) and **Table** (time, protocol, type, from, to, hops,
  RSSI, SNR, bytes; tap a header to sort, again to flip it; scrolls sideways).
- **Filters:** search, decoded only, last 10 minutes / hour / 24 hours, RSSI ≥ −100 or ≥ −80 dBm.
- **Details:** tap any packet for every field the app can name, Wireshark style, and the bytes as a hex dump; tapping a
  field lights up its bytes. Failed checks are red.
- **Radio readings everywhere:** RSSI, SNR, frequency error, coding rate and SF/tier are in the cards, the compact
  line, the table (Freq err, CR, SF/tier and Hash columns, sortable) and the details.
- **RNode (Reticulum):** the Nexus raw tunnel forwards Reticulum packets without RNode's own header. The app reads
  the header (flags, hops, transport id, destination, context) and announces: public key, name hash with the known
  destination names (`lxmf.delivery`, `nomadnetwork.node`, …), the display name from the app data, when it was sent,
  and whether the signature and the destination hash check out. Other payloads are encrypted and stay as bytes.
  Checked against an announce built by Reticulum's own `RNS.Destination.announce`.

#### Interface polish (2.8.518)

- The bottom bar names its tabs, and the unread badge stops at 99+.
- Node list: a dot on the sort and filter icon while filters hide nodes, and "No nodes match these filters" where the
  list was blank. The node detail page is titled with the node's name.
- Messages: a hint on an empty conversation list, and "Not connected: connect a radio to send" over a greyed-out box.
- Nexus home groups its tools (Monitor, Configure, Automate, Other); a command's "waiting" turns into "no reply" by
  itself; reports with a table or chart hide the raw text behind **Show raw**.
- The OxiCore tab row scrolls. Companion: a card points to the Me tab until a name is set; failed DMs get
  **Send again**.

#### Interface polish (2.8.519)

- Radio settings: **Save** and **Discard** stay at the bottom of the screen while there are changes, however long the
  page; leaving with unsaved changes asks "Discard changes?" first.
- Map filters: **Reset** turns off every filter that hides nodes (display options stay as they are).
- Nexus console: a command typed for a group or the whole mesh is confirmed first, with the many-nodes warning.
- Fleet: health is a table (node, version, uptime, heap, drops); tap a header to sort; amber "!" to watch, red "!!" for
  older firmware, a heap of 85% or more, or 10% or more drops; **Export CSV**. The roll call shows "n of m answered"
  with a bar when earlier calls say who should answer.
- Companion: **Scan QR code** next to **Add from link**, and an info button in a DM showing the contact's type, route,
  path, last heard, position and key, with **Manage** and **Trace** for repeaters and room servers.

#### Companion chats (2.8.520)

- Messages from others sit on the left with a round avatar (the writer's initials) and their name above the first
  message of a run, both in a colour that belongs to that name; their bubbles are tinted with it. Our own sit on the
  right. A new run starts with another writer or after five quiet minutes.
- Each chat has a **Region** button under its title. A channel's region was already settable from the channel list;
  DMs now have their own too: floods to that contact (messages, retries, PATH answers and room sign-in) are scoped to
  it. "Default" follows the Me tab, "None" sends unscoped. Bubbles show the region in their footer.

#### Nexus config: tier table and new layout (2.8.521)

- **Nexus config** has a fourth tab, **Tier**, for the LR2021 multi-SF table (`/nexus TIER`):
  - **Read table** shows each answering node's table as rows (Main, Side 1 to 3) with spreading factor, protocol,
    syncword, a red **TX** mark on the Meshtastic transmit side, ON/OFF, and the firmware's own verdict ("Table valid",
    or its reason in red). A node without an LR2021 says so. **Read channel list** shows the per-channel TX sides.
  - **Presets:** Madrid, Catalonia, EU868, each with what it sets. They change the radio's frequency and SF after 5 s,
    which the confirmation says in red.
  - **Main detector** (protocol + syncword), **Side detectors** (side, SF, protocol, syncword; set or remove),
    **Meshtastic transmit side** (for everything, or for one channel by number or name), and **Apply / Save / Turn off /
    Clear table**. With one table read, the forms start from its values and say before sending why the firmware would
    refuse a side (not above the main SF, duplicate SF, more than 4 above the main SF, sides out of order).
  - Every command that changes the node shows the exact text first. The firmware has the last word on validity.
- The mask tabs (Features, Firewall in, Firewall out) were rearranged: a **Send to** card, a line saying what the
  mask is, reading cards with "n of m on" and the switches that are on, and an editor with a search box, one card per
  group with its own count, a "changed" mark per switch, and a **Review and send** bar that stays at the bottom.

#### Nexus home and tier screen, rearranged (2.8.522)

- **Nexus tab:** the target chips sit in a **Send to** card with the channel as a pill (in red text when the radio has
  no Nexus channel), the command line has its own card, and the tools are four cards, one per group and colour, each
  row with an icon, a name and one line: **Configure** (Features, Firewall, Tier table, Lists, Favourites and ignores,
  Groups), **Monitor** (Fleet and the reports), **Automate**, **Other**. Configure comes first.
- **Tier table** is its own entry and its own screen. The table is the editor: Main and Side 1 to 3 are rows, and
  tapping a row opens its form underneath (spreading factor, protocol, syncword, set or remove). An empty side shows
  "Empty" with a plus. With several nodes answering (a group, everyone) each node's table is shown to read and the
  editable one starts blank.
- **Meshtastic transmit side** now also lists the channels that have their own side (after **Read channel list**),
  each with a cross that gives it back to the table's side.
- **Apply** and **Save** stay in a bar at the bottom of the tier screen; **Turn off** and **Clear table** are the last
  card, in red.
- **Features** and **Firewall** open the mask screen (three tabs: Features, Firewall in, Firewall out) on their tab.

#### MeshCore settings, no Commands tab, new Files view (2.8.523)

- **OxiCore screen tabs** are now Companion, Packets, Files, Nexus. The Commands tab is gone:
  - What the app's own companion does (discovery, contacts, traces) stays in **Companion**. **Trace a path** (hashes
    typed by hand) moved there, next to the two discovery buttons.
  - The firmware's `JC PING`, `DISCOVER`, `NEIGHBORS` and `CONTACTS` buttons were dropped; the Nexus command line
    still sends them.
  - The RAW mode card was dropped. The "no raw frames lately" notice with its **Check** button is still shown above
    Companion and Packets, and RAW is a switch in **Nexus → Features**.
- **Nexus → Configure → MeshCore** reads and changes a node's OxiCore settings (`/nexus JENCORE …`), for the connected
  radio, one node, a group or everyone:
  - **Status:** on/off, counters (heard, duplicates, relayed, contacts), advert name, hybrid syncword.
  - **Switches:** MeshCore, Relay, Hybrid syncword, Trace alert, Block traces / pings / discovery. With one status
    read they are switches; without one they are **On** / **Off** buttons, so no state is shown that nobody reported.
  - **Paths and floods:** path hash size (1 to 3 bytes), flood hop limits.
  - **Adverts:** local and flood interval in minutes, advert now.
  - **Regions:** the list with the home region, make home, remove, add, accept unscoped floods, turn scoping off.
  - **Identity:** id, node type, public key; set the advert name or go back to the owner name.
  - **Channels:** add a `JC:` channel by name (a `#name` is a hashtag channel), or the three built-in ones.
  - A change to one node goes out at once; to a group or everyone, or one that is hard to take back (MeshCore off,
    scoping off), it is confirmed first. After a change to the connected radio the app reads the matching status
    again. **Save** at the bottom writes the vault.
- **Files:** the radio's files as rows with sizes in B/kB and a download button; a downloaded file comes first with
  **Save to phone**. The **Nexus vault** card shows version, size, field count and the CRC as a pill (red on a
  mismatch), a search box, and one card per group that opens on tap (all matching groups are open while searching).

#### Update check (2.8.524)

- **The app can ask GitHub whether a newer Jentastic exists.** It is off until you say yes: the first start after
  installing 2.8.524 asks once, **Turn on** or **No thanks**. Nothing is fetched before that answer.
- **When it is on**, the app asks `api.github.com` for the newest release of `derpyspike/nexus-android` at most once
  a day, when the app is opened. GitHub sees the IP address and the app version, as with any web request; nothing
  else is sent. A failed request is tried again at the next start.
- **When a newer version exists**, a popup offers **Open download page** (the release page in the browser), **Later**
  (asks again after the next daily check) and **Skip this version** (stays quiet until a release after that one).
  The app never downloads or installs an APK itself.
- **Settings → App settings** has **Check for updates automatically** (the same switch) and **Check for updates
  now**, which works with the switch off too and shows the result in its row; a newer version there opens the
  download page on tap, also when it was skipped.

#### Meshtastic and MeshCore sub tabs (2.8.525)

- **Messages** and **Nodes** each have two sub tabs under the app bar: **Meshtastic** (what the tab showed before)
  and **MeshCore** (the virtual companion).
- **Messages → MeshCore** lists the companion's chats, rooms and channels in one list: favourites first, then the
  newest; joined channels nobody has written in yet come last, by name. The tab shows the unread count. Tapping a
  row opens that conversation as a page of its own; back returns to the list.
- **Nodes → MeshCore** lists the MeshCore contacts the companion has heard, with the same search, filters and
  sorting as in the Companion. **Message** adds the contact to the companion and opens its chat.
- The Companion in **Nexus/Oxi/MeshCore** is unchanged and shows the same data. Channels are still added and removed
  there, the "Me" card is there, and **Manage** and **Trace** for repeaters and rooms are only there.

#### Daily telemetry (TELEDIA) and colour themes (2.8.526)

- **Nexus tab → Daily telemetry** configures the firmware's `TELEDIA` command (Nexus firmware 2.8.302 and later,
  ESP32 with PSRAM). The node samples up to 12 series, each at its own interval, keeps 8 days and once a day
  broadcasts yesterday on the Nexus channel as one compressed message. Nodes that hear it relay it and write it to
  their log as `TELEDIA part ...` lines for a PC.
- **Received days**: parts that do reach the phone (on the Text port, through a node that passes them on) are joined
  and decoded in the app, from the Nexus channel's last 3000 messages, the old ones included. Each message is a card:
  sender, when it arrived, message id, parts and bytes, then per day the date and UTC offset and per series a small
  line chart over the day with min, average and max. A message with parts missing says which, in red; one whose
  parts are all there but do not decode (CRC or format) says so in red. The decoder is a port of the firmware's
  `NexusTeleDiaCodec.cpp` (formats 4 to 6) and is checked against the firmware's own on-air test vector. Old `TD:`
  (basE91) parts are read too. Aimed at one node, the screen shows only that node's days.
- **In the chat** a TELEDIA part no longer shows as garbled characters: the bubble reads "📊 TELEDIA part 1/2 ·
  message 00a3". The conversation list and notifications still show the raw text.
- **Status** (`TELEDIA`): on/off, where the temperature comes from, whether the clock is set (red when not: nothing
  is sampled without the time), when this node sends and the time it was set to (each node goes 0-19 minutes later, by
  node number mod 20), the last send and the part counters. The firmware's status line is longer than the 200 bytes a
  Nexus reply can carry, so its end is often missing; the screen shows what arrived and says in red that the rest was
  cut off. A firmware without sampling answers "not in this firmware", shown in red.
- **Series**: temperature, INA current/voltage/energy on channels 1-3 (2 and 3 need an INA3221), channel use and own
  TX airtime. Tap a row to set the minutes between samples (1-1440) or turn it off: one `TELEDIA <SERIES> <min|OFF>`
  per change. The node saves every change by itself; there is no apply or save step.
- **Daily send**: the time (`TELEDIA TIME hh:mm`), **Also send the day before** (`REPEAT ON|OFF`) and the port
  (`PORT TEXT|PRIVATE`; text passes stock relays that only repeat core ports, private stays off phones).
- **Send now**: today so far and yesterday (`TELEDIA SEND`), or one day 0-7 days back (`TELEDIA SEND <n>`). **Stop
  and erase**: `TELEDIA OFF` (keeps the samples) and `TELEDIA CLEAR` (erases them). Every change is confirmed first,
  and a group or everyone gets the usual extra warning.
- **Settings → App settings → Colours**: Jentastic (the app's own colours, the default), Catppuccin (Latte/Mocha),
  Tokyo Night (Day/Night), Dracula (Alucard/Dracula), Nord, Gruvbox, Solarized, Rosé Pine (Dawn/Main) and Everforest
  (medium). **Theme** still picks light, dark or the system's choice, and each colour theme has both sides. Dynamic
  takes the wallpaper's colours instead, so choosing a colour theme while Dynamic is on switches it to the system
  setting. The values come from each project's published palette; Solarized and Rosé Pine Dawn needed one extra
  surface shade, which the app picks.

#### MQTT bridge, the Muxtastic way (2.8.527)

- **Settings → MQTT bridge (Muxtastic)** gives the phone its own MQTT connection, separate from the node's MQTT
  module and the client proxy, that publishes the same topics and payloads as Muxtastic's `[mqtt_bridge]`. A
  Muxtastic web UI (`[web.mqtt]`) or anything else reading those topics can take the phone as one more gateway. It
  only publishes: nothing is subscribed and nothing goes back to the radio.
- **Broker**: address (a host name, or a full `tcp://`, `ssl://`, `ws://` or `wss://` URL), port, TLS, username,
  password, client name and keepalive. The client id is `jen-v{version}-{name}-{node}` with a name, or
  `jen-v{version}-{node}-{random}` without (Muxtastic's are `mux-v…`). The bridge connects only once a radio has
  told the app its node number.
- **Topics**: root (`msh`), raw gateway root (`raw`), region (empty: the region in the node's proxy topics, then the
  node's LoRa region, then `EU_868`), and one root per JRAW feed (`jencore`, `jenrnode`, `adsb`).
- **What to publish**, each with Muxtastic's rules:
  - *Proxy relay*: the node's MQTT client proxy messages, topic and payload as they are (needs Proxy to client on
    the node). Held back when the channel's uplink is off.
  - *Raw gateway*: every packet heard over LoRa (transports 1-4, not via MQTT) as a `ServiceEnvelope` with the phone's
    node as `gateway_id`, on `raw/{region}/!{sender}`. Scope: everything, or only packets the node's proxy did not
    publish. Each packet id once per minute.
  - *Standard mirror*: known channels on `msh/{region}/2/e/{channel}/!{gateway}` with `channel_id` set. Auto mirrors
    only when the node's own broker is a different one.
  - *OK to MQTT*: the sender's bit is respected on every path (the node's own packets always pass, an encrypted
    proxy copy follows its decoded copy). **Ignore OK to MQTT** turns all of it off, for a private broker.
  - *Nexus raw feeds*: reassembled JRAW frames (MeshCore, Reticulum, ADS-B batches) as raw bytes on
    `{root}/{region}/!{gateway}`.
- **Status** shows the connection, the client id, the region used and Muxtastic's counters: published per path and
  held back (OK to MQTT off, uplink off, not connected, loop guard). A refused login shows in red and stops retrying.
- The password is stored apart from the other settings and is never part of a settings backup.
- Differences from Muxtastic: one broker (no `broker2`), no downlink, and the standard mirror names a channel with no
  name the way the firmware does (`LongFast` and so on) where Muxtastic skips it. Muxtastic's web UI recognises the
  JRAW feeds only under their default roots.

#### OxiCore and the new TIER options (2.8.528)

JenCore is called **OxiCore** on OxiMesh, so the app says OxiCore everywhere. Nexus nodes still answer as JenCore; the
app reads both names, and keeps sending `JENCORE`, which both firmwares understand.

- **Nexus → Configure → MeshCore**, OxiMesh only: **Meshtastic bridge** (`JC BRIDGE`), **Advertise as** (`JC ADVTYPE`)
  and **Firmware tag** (`JC ADVTAG`). The bridge is off by default, also on a node that updates from 0.2.1 or older:
  `JC:` channels and `(JC)` nodes then stop reaching the Meshtastic chats. The status card says so in red.
- **Nexus → TIER** reads both the one-line table of Nexus and the several lines of OxiMesh. On an OxiMesh node it adds:
  - Meshtastic sending on the main tier (`TIER TX MAIN`)
  - a coding rate and a power per tier, inside each row's form (`TIER CR`, `TIER PWR`)
  - the tier MeshCore goes out on (`TIER MCTX`)
  - relaying between two tiers, for Meshtastic and for MeshCore (`TIER SPLIT`, `TIER BRIDGE`)
  - the `MADTEST1` to `MADTEST4` presets
- The node cuts a table reply at 199 bytes without saying so. When a reply is that long the app says in red that its
  last lines may be missing; the relay lines are the last ones.
- **Save** on the TIER screen sends `SAVE`. OxiMesh answers `TIER SAVE` without saving anything.
- **Feature switches**: `BASEFILL` and `BASEEARLY`.
- **Typing help** knows `TIER`, `PRESETSCAN`, `PRESETSWEEP`, `SDS`, `BATSLEEP`, `WINTER`, `FAKEHW`, `OXIOTA`,
  `CONVOLUTIONAL` and the chat prefix `/sf <5-12> <text>`, which an OxiMesh radio sends on that spreading factor.

#### Remote login, room server, preset scans and sleep (2.8.529)

All of this is for OxiMesh nodes; Nexus does not have these commands.

- **Nexus → Configure → MeshCore → Remote login** (`JC ADMIN`, `JC GUEST`, `JC READONLY`): who may log in to the node
  from a MeshCore app. **Room server** (`JC ROOM`): a MeshCore room on the node, with its passwords, name, posts and
  adverts. The node saves each change by itself.
- **Passwords** go to the connected radio only:
  - The command is addressed to the radio's own node, so a radio that does not know it keeps it and never transmits it.
  - It is sent right away or not at all, and never waits in the send queue.
  - The chat, the debug log and the command history never hold the password. The chat shows
    `•••••••• (hidden by the app)` in its place.
  - The same holds for such a `/nexus-local` command typed in a chat or on the Nexus tab. For another node, the Nexus tab
    refuses it. A chat does not: a password typed there for another node goes over the mesh and stays in the chat.
    **Send later** in a chat stores the text as typed until it is sent.
  - The radio's answer to a password command is in the conversation with your own node, and under the raw replies.
- **Nexus → Preset scan** (`PRESETSCAN`, `PRESETSWEEP`): the node listens on another preset for 1 to 60 minutes and
  reports noise and packets by protocol. It is off its own mesh meanwhile.
- **Nexus → Deep sleep** (`WINTER`, `BATSLEEP`, `SDS`): a daily window, a flat battery, or now. The first two need
  **Save** to survive a reboot.

#### Fake position (hidden)

Shown in the Nexus tab only after the hidden-features unlock. It sends `FAKEPOS <lat> <lon> <alt> [C <channel>]`:
one position packet under the node's own id. Coordinates can be typed or copied from a node that has a position, and
are always written with a dot and six decimals. Only firmware that has the command answers.

#### Choosing a node

Every Nexus screen's **Node** target offers only the nodes that sent a message on the Nexus channel, most recent
first (from the channel's last 3000 messages), not the whole mesh. In **Favourites and ignores**, where any mesh node
can be added, typing two letters or more of a name or id searches the app's whole node list instead.

#### Fleet

**Nexus tab → Fleet.** Every Nexus node that answered, side by side. Nothing on this screen is asked automatically:
each button sends one request, and the cards read the answers out of the Nexus channel's log.

- **Roll call** sends `VERSION` to the chosen target. The card lists who answered and how many seconds after the call,
  and in red the nodes that answered an earlier call to the same target but not this one. "Earlier" only reaches as far
  back as the log (the last 300 messages of the Nexus channel).
- **Firmware versions** groups the nodes by version. A version with lower numbers than the newest is marked *older* in
  red; the same numbers with different build text, or a text whose numbers can't be read, is only marked *different
  build*.
- **Health** is one card per node with uptime, heap used and the share of packets the firewall dropped, older firmware
  first, then the fullest heap. Ask for each with its button. A dash means it was never asked or could not be read.
- Asking **drop counts** from a group or everyone asks for a confirmation first: every node answers with several pages.

#### Lists (allow, block, zero-hop)

**Nexus tab → Lists.** Three lists a node keeps, each requested on its own and changed through the confirmation dialog.

- **Allowed private channels** (`PRALLOW`): while this list has any entry, the node drops every packet on a channel it
  cannot read that is not listed. The confirmation says so when you add an entry, and when you remove the last one.
- **Blocked private channels** (`PRBLOCK`): the node drops packets on these channels when it cannot read them.
- **Zero-hop relays** (`ZH`, the manual list): packets relayed by these relay bytes keep their hop count. One byte covers
  every node whose number ends in it, so each entry shows the known nodes behind it, and adding a byte several nodes
  share names them in the warning. If the answer announces more entries than it holds, the list is marked as cut short.

Channel hashes are 8 to 255 (decimal or `0x..`); relay bytes are two hex digits.

#### Favourites and ignores

**Nexus tab → Favourites and ignores.**

- **On this radio** (top card) lists the connected radio's favourites and ignored nodes straight from the app's own
  node list. Nothing is asked for it.
- **Favourites** (`FAVS`), **Ignored nodes** (`IGNORED`) and the **Nexus ignore list** (`NIGN LIST`) are each requested
  from the chosen node with their own button. Ask for one at a time: a node pages one answer at once.
- Entries are named from the app's node list where it knows the node, otherwise by the short name the node printed.
- The first two lists come back as one long run of entries that pages cut anywhere, so an id is only read when all
  of it arrived. If the first page is missing the card says so instead of showing "Empty"; if pages are missing or
  the announced count does not match, it says the list may be longer.
- **Remove** and **Add** (by typed id or a picked node) go through the confirmation. Telling a node to ignore someone
  is flagged in red, and telling it to ignore this phone's own radio in stronger words: after that it no longer hears
  your commands.

#### Groups

**Nexus tab → Groups.** Which node answers to which group name (4 names of up to 8 characters per node). "Who is in
which group" reads every group answer in the log. Removing the group you are addressing the command to is flagged in
red: it works once, then nobody answers to that name.

#### Starred and recent commands

Under the Nexus tab's command line: **Star** keeps the typed command, **Recent** holds the last 20 you sent from there.
Tapping one puts it in the field so you can look at it before sending.

#### Send later

A message or a Nexus command the app holds and sends at a set time: so many minutes from now, or the next time the
phone's clock shows a given time.

- In a chat: the clock button at the left of the input.
- In the Nexus tab: **Send later** beside Send. The command goes out on whatever the Nexus channel is at that moment.
- **Nexus tab → Send later** lists what is waiting (with Cancel) and what became of the rest.

It only works while the app is running. A text whose time passed while the app was closed is marked **missed** in red
and is not sent late; one up to five minutes late is still sent.

</details>

<details>
<summary><b>🗺️ Map</b></summary>

- **OxiCore nodes** draw with a green halo on both map engines so they stand apart from Meshtastic nodes.
- The map filter sheet's node section has **All nodes / Meshtastic / OxiCore** chips; choosing one hides the other
  mesh from the map (and the camera mesh view).

</details>

<details>
<summary><b>🎲 Games (hidden while they are reworked)</b></summary>

The game actions, invitation dialogs and background game processing only exist after the hidden-features easter
egg: tap the app version row in **Settings** five times quickly. The unlock lasts until the app is closed. While
locked, incoming game messages are shown as plain text and never answered.


#### Chess

Open **Play chess** from a direct message's actions sheet. The invite screen lets you choose:

- **Protocol** — `Jentastic (JCHESS/1)` (compact, human-readable, batched moves) or `Legacy (CHESS/1)` for
  mvisions' games build. Both dialects are always decoded; the invite selects which one this game sends.
- **Transport** — a direct message, or a channel named **Games** (case-insensitive). Channel invites carry
  the target node id, so only that node accepts. Channel commands are visible to every channel member;
  the board stays on the two players' devices. The legacy protocol is direct-message only.

The board supports legal-move validation, castling, en passant, promotion (queen by default), draw offers,
threefold/fifty-move claims, resignation and a five-minute per-turn clock. Chat is the durable log, so a
restart replays the game from the conversation.

#### Mines duel

Open **Play mines** from a direct message's actions sheet. Same protocol and transport choices as chess:
`Jentastic (JMINES/1)` or legacy `MINES/1`, over a direct message or the **Games** channel. The host holds
the secret 6×6 board (8 mines) and sends only revealed values; the guest asks for reveals. Safe cells score,
mines cost one of three lives; highest score wins when a player runs out of lives or all 28 safe cells are
revealed. A `sync` command recovers a guest that missed messages, and the session is persisted so a restart
keeps the board.

#### Battleship

Open **Play battleship** from a direct message's actions sheet. Choose `Jentastic (JFLEET/1)` or
legacy `FLEET/1`, over a direct message or the **Games** channel. Standard 10×10 fleets (5, 4, 3, 3, 2);
each turn reports the previous shot (`none`/`miss`/`hit`/`sunk<len>`/`win`) and fires the next cell.
30-second shot cooldown and a reaction bar. Boards are seeded per game and rebuilt from DataStore.

</details>

<details>
<summary><b>🎨 Branding and identity</b></summary>

- Every user-visible app-identity string says **Jentastic**, including permissions, onboarding, notifications,
  desktop tray text, share subjects, the widget label and the in-app About screen.
- App-identity strings were updated in all bundled locales; ecosystem references to Meshtastic devices, firmware,
  networks and the community are intentionally kept, because they describe compatible hardware/protocols rather
  than this app's name.
- The launcher, splash, notification, widget and desktop icons use a new lavender **J** mark. Vector, PNG, ICO,
  ICNS and tray assets are all replaced.
- The About footer carries the GPL attribution, the Meshtastic® trademark statement and a clear non-affiliation
  statement. The copyright notice is `translatable="false"` so every locale shows the same legal text.
- Generated placeholder node names are **`No NodeInfo XXXX`**. Legacy `Meshtastic XXXX` / `Jentastic XXXX` names
  are normalised on read.
- Export filenames, discovery reports and the HUD image title use the Jentastic name.
- The launcher label in debug builds is still the upstream per-flavor `Fdroid Debug` / `Google Debug` overlay;
  release builds show **Jentastic**.

</details>

#### Voice notes

Android only, and only in builds that include the voice models. Hold the microphone button, which is there while the
text box is empty, talk for up to 4.8 s and let go: the note goes out as one message. Private channels and direct
messages have it. How it works, the packet format and how to make the models: [voice notes](voice.md).
