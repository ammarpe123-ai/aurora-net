# Android limitations and how Aurora Net handles them

This file documents what Android does **not** allow a normal, rootless app to do, and what the app
shows instead. Every claim here is enforced by code you can read in `app/src/main/kotlin`.

## 1. There is exactly one VPN slot

Android permits one active VPN at a time. Apps that provide a VPN must declare a `VpnService` and ask
for user consent through `VpnService.prepare()`. Aurora Net declares **no service at all**, so it
cannot and does not compete for that slot.

Consequences:

- If another VPN is connected, Aurora Net's probes travel through that tunnel (the system default
  route). Results therefore describe the *user's real experience*, not the raw cellular path.
- Aurora Net cannot see which server the VPN uses, cannot bypass it, and cannot report the underlying
  cellular latency separately.
- The Dashboard and each test report show a **VPN** badge and, where the platform exposes it
  (`NetworkCapabilities.getUnderlyingNetworks()`, API 29+), the underlying transports.

## 2. Signal strength is partial and permission-gated

| Value | API | Requirement |
| --- | --- | --- |
| Signal level (0–4) | 28+ | `READ_PHONE_STATE` |
| Per-cell `CellSignalStrength` list | 29+ | `READ_PHONE_STATE` |
| RSRP/RSRQ/SINR (LTE) | 29+ via `CellSignalStrengthLte` | `READ_PHONE_STATE` |
| SS-RSRP/SS-RSRQ/SS-SINR (5G NR) | 29+ via `CellSignalStrengthNr` | `READ_PHONE_STATE` |
| Legacy `SignalStrength.getDbm()` | 28 only in practice | `READ_PHONE_STATE` |
| Cell identity (CID/PCI/TAC) | any | **Location permission** — never requested |
| Neighbouring cells | any | **Location permission** — never requested |

Behaviour:

- API 26–27: no detailed signal API is used; the Signal screen shows the availability state instead
  of inventing numbers.
- Permission denied: the Signal screen shows a rationale card and a button; every other screen keeps
  working. The Insights screen adds an informational "signal values are restricted" card.
- No SIM / airplane mode / no telephony radio: explicit states, no crash, no empty gauge.
- Dual SIM: the app reads the default `TelephonyManager`. It reports the number of modems
  (`activeModemCount`, API 30+; `phoneCount` below that) but does not enumerate per-SIM subscriptions
  (that would need `READ_PHONE_STATE` plus subscription APIs and adds little for a personal tool).
- Vendor skins (MIUI, One UI, EMUI…) may return `Integer.MAX_VALUE` sentinels. All values are range
  checked (`valid()` in `SignalRepository`) and out-of-range values are shown as `—`.
- `TelephonyCallback` is used on API 31+; `PhoneStateListener` on 26–30. Both are unregistered in
  `onDispose`/`stop`.

## 3. DNS cannot be changed by an app

- There is no public API to set system DNS. `Private DNS` is a user setting; VPN apps can supply
  resolvers only inside their tunnel.
- Aurora Net measures **app-level** lookups: `DnsResolver` (API 29+) with the active network, or the
  resolver list from `LinkProperties` on 26–28.
- A fast or slow result may be caused by Private DNS, the carrier resolver, or the VPN's resolver. The
  UI states this and never claims to change anything.

## 4. ICMP is not available

Raw ICMP sockets need `CAP_NET_RAW`/root or a system app. Android also blocks ICMP to many hosts on
cellular. Aurora Net therefore uses:

- **HTTPS HEAD** (`ProbeMethod.HTTPS_HEAD`) — full TLS + HTTP round trip, closest to real app latency.
- **TCP connect** (`ProbeMethod.TCP_CONNECT`) — handshake RTT to port 443, no HTTP layer.

A failed probe is reported as a failed probe with its error text. It is **never** converted into a
"packet loss" percentage, because a single TCP/TLS attempt cannot distinguish loss from blocking,
DNS failure or server refusal.

## 5. Throughput measurement is inherently approximate

- Android exposes no radio-level throughput counter to apps.
- Aurora Net measures one HTTP transfer against a URL you provide. The number depends on the server,
  its distance, TCP behaviour, the VPN, and current radio conditions.
- The app bundles **no** speed-test server: pointing it at a public benchmark service without
  permission would be abusive and would misrepresent a third party's capacity as your link speed.
- Caps are enforced twice (bytes and wall-clock) and shown in the UI. The result card repeats that one
  transfer is a sample, not a certified measurement.

## 6. `ConnectivityManager` details that are easy to misread

- `NET_CAPABILITY_VALIDATED` means Android's captive-portal check succeeded; a network can be up and
  still not validated (hotel Wi-Fi, carrier outage). The app maps that to **Limited**, not "online".
- `NET_CAPABILITY_NOT_METERED` reflects the OS/network's own declaration; tethering and some carriers
  misreport it. It is shown as reported, never guessed.
- Link bandwidth (`LinkProperties.getLinkDownstreamBandwidthKbps`) is an estimate provided by the
  modem/network, not a measurement. The UI labels it "Link estimate".
- VPN underlying transports are best-effort and unavailable before API 29.

## 7. Permissions

- `READ_PHONE_STATE` is a runtime permission. It is requested **only** from the Signal screen or the
  Settings card, always after an in-app rationale, and denial is a normal state.
- Location permissions are never declared in the manifest, so cell identity cannot leak even by
  accident.
- No `QUERY_ALL_PACKAGES`, no `POST_NOTIFICATIONS`, no foreground service, no exact alarms.

## 8. Background behaviour

There is no background monitoring: network/signal polling lives in the ViewModel scope, so it stops
when the UI is gone. WorkManager was deliberately not added — a periodic sampler would consume battery
and would imply continuous monitoring the app cannot honestly provide without a foreground service.

## 9. What would require root or privileged access

For completeness, the following are **out of scope by design**: forcing LTE/5G bands, locking EARFCN/
PCI, toggling the radio, changing APN or DNS, reading raw modem diagnostics (`QMI`/`AT`), packet
capture, and any form of traffic shaping. None of these are attempted, simulated, or advertised.
