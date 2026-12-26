# Android limitations, and what Aurora Net actually does about them

Every claim in this file is enforced by code under `app/src/main/kotlin`. Where an API constant is
mentioned, it exists in the public SDK for platform 35 unless the text says otherwise — that
distinction matters, because "there is an intent for that" is the most common wrong assumption in
optimizer apps.

## 0. The one-sentence version

A non-root app on Android 12 **cannot change system network settings**. `Settings.Global` writes need
`WRITE_SECURE_SETTINGS`, held only by system apps, and radio/band control is not exposed at all. So an
optimizer can only (a) measure, (b) validate what would work, (c) open the exact settings screen,
(d) verify the change by reading it back, and (e) measure before and after. Aurora Net does exactly
that, and says so in the UI.

## 1. Capability matrix

### (A) Applied automatically by the app

| Capability | API used | What it changes |
| --- | --- | --- |
| Read Private DNS mode + hostname | `Settings.Global.getString("private_dns_mode" / "private_dns_specifier")` | nothing (read only) |
| Read airplane mode | `Settings.Global.getInt(Settings.Global.AIRPLANE_MODE_ON)` | nothing (read only) |
| Read Data Saver state | `ConnectivityManager.getRestrictBackgroundStatus()` (API 24+) | nothing (read only) |
| Baseline DNS latency | `DnsResolver` (API 29+) with `FLAG_NO_CACHE_LOOKUP`, else `InetAddress` | nothing |
| Baseline round-trip latency | TCP connect / HTTPS HEAD via `LatencyProbe` | nothing |
| DoT reachability of each resolver | `SSLSocket` to `host:853`, SNI, certificate + hostname check, one `A` query | nothing |
| Capture previous Private DNS value | the read above, stored in `OptimizeUiState` | nothing |
| Read the setting back after the user acts | the reads above, on `ON_RESUME` | nothing |
| Before/after comparison | `OutcomeEvaluator` over two identical measurement passes | nothing |

The `private_dns_*` keys are AOSP settings names, not public SDK constants. They are read defensively:
any `SecurityException` or vendor-specific value degrades to `PrivateDnsMode.UNKNOWN`, and the UI then
says the current value is unavailable instead of guessing.

### (B) Changes only the user can make — the app opens the screen and verifies the result

| Change | How the app opens it | Verification |
| --- | --- | --- |
| Private DNS hostname (system-wide DNS over TLS) | `Settings.ACTION_WIRELESS_SETTINGS` → Network & internet (there is **no** public intent for the Private DNS screen itself, and none in AOSP's Settings manifest) | re-reads `private_dns_mode` / `private_dns_specifier`; a change is only reported when Android reports the new hostname |
| Airplane-mode re-registration | `Settings.ACTION_AIRPLANE_MODE_SETTINGS` | cannot be read back meaningfully (the final state is "off"), so it is labelled *confirmed by measurement only* and the user re-measures |
| Data Saver | `android.settings.DATA_SAVER_SETTINGS` (present in AOSP's Settings manifest, absent from the public SDK, tried by string) → fallback `Settings.ACTION_DATA_USAGE_SETTINGS` → fallback `Settings.ACTION_SETTINGS` | re-reads `getRestrictBackgroundStatus()` |
| Preferred network mode / operator | `Settings.ACTION_NETWORK_OPERATOR_SETTINGS` | none; Android exposes no API to read the preferred network type, so the card says so |
| Phone-state permission | runtime permission dialog | `checkSelfPermission` |
| Smart DNS Connect | `VpnService.prepare()` system consent, then the app's DNS-only foreground service | service state + forwarded/failed query counters; never claims another app's traffic changed |

Every launch catches `ActivityNotFoundException` and falls through to the next candidate. If all of them
fail on a vendor build, the action is marked "could not open settings" instead of pretending.

### (C) Diagnostics only

Latency, jitter, probe failure rate, DNS latency, throughput (against a URL you provide), signal
metrics, VPN presence and underlying transports, link bandwidth estimates, and the question of whether
traffic is going through a VPN.

### (D) Impossible or restricted

- Writing DNS, Private DNS, airplane mode, Data Saver or APN from the app.
- Forcing bands, EARFCN/PCI, 5G/LTE mode, or radio power.
- Per-app routing/priority, QoS, traffic shaping, TCP stack or MTU tuning.
- ICMP echo based "packet loss".
- Bypassing a third-party VPN for other apps, or knowing its route with certainty.
- Guaranteeing a speed increase.

## 2. DNS over TLS (port 853) is the hinge of the whole feature

`Private DNS` only works if the network lets the device reach the provider on TCP 853 with a valid
certificate. Carriers, hotels and corporate networks block it often. Pointing Private DNS at a blocked
hostname breaks name resolution for every app — a real outage, not a slow page.

So `ResolverProbeClient` does a full check before any suggestion:

1. TCP connect to `host:853` (2.5 s timeout).
2. TLS handshake with SNI, default trust manager, and explicit hostname verification via
   `HttpsURLConnection.getDefaultHostnameVerifier()`.
3. One length-prefixed DNS `A` query for `example.com` (RFC 7858 framing).
4. The response must match the query id, be a response, have `rcode == 0` and at least one answer.

Only a resolver that passes all four is eligible. If nothing passes, the plan contains
`LimitNote.PORT_853_BLOCKED` and **no** Private DNS suggestion. The currently configured hostname is
probed too, so a broken setting is detected rather than assumed to work.

## 3. There is exactly one VPN slot

Android permits one active VPN at a time. Aurora Net declares exactly one service, and only for the
optional, user-initiated **Smart DNS Connect** feature. It is not a general VPN and does not take over
app traffic.

- Detection: `NetworkCapabilities.TRANSPORT_VPN` on the active network, plus a best-effort scan of
  `ConnectivityManager.getAllNetworks()` for a VPN transport when the VPN is not the default network.
- Reporting: the Optimize screen, the Network screen and every report carry a VPN badge, and the
  optimizer adds `LimitNote.VPN_OWNS_ROUTING`.
- No interference: the app never calls `setUnderlyingNetworks`, never requests a VPN network, never
  binds sockets away from the default route, and never disables or advises disabling a VPN.
- Smart DNS is blocked while another VPN owns the slot (`SmartDnsEligibility.OTHER_VPN`). The app does
  not call `VpnService.prepare` to replace that VPN.
- Honest consequence: while a third-party VPN is active, DNS and latency measurements describe the
  tunnel path, and Private DNS may be overridden by the VPN's own resolver. The UI says this instead of
  implying the measured gain applies to the raw cellular link.

A direct-vs-tunnel comparison is deliberately **not** implemented: it would require binding probes to
the underlying cellular network, which is a form of routing around the user's VPN. That is out of scope
by product rule, not by technical impossibility.

## 3a. Smart DNS Connect is DNS-only by construction

`SmartDnsVpnService` is the only `VpnService` in the app. It is opt-in, needs Android's VPN consent
dialog, and is built to carry DNS and nothing else:

| Property | Implementation |
| --- | --- |
| Routes | Host routes for `10.111.222.1/32` and `fd00:1111:2222::1/128` only. No default route. |
| Addresses | Virtual local addresses `10.111.222.2/32` and `fd00:1111:2222::2/128`; virtual DNS servers as above. |
| Accepted packets | UDP/TCP destination port 53 to those two virtual addresses. Everything else is dropped. |
| Upstream | DNS-over-TLS to the selected resolver on TCP 853, validated with the platform trust manager, SNI and hostname verification. Every upstream socket is `protect()`ed before connect. |
| Bounded work | 16 concurrent UDP queries, 8 TCP flows, 15 s TCP idle expiry, 5 s TLS connect, 5 s read, 1,400-byte UDP response cap with TCP fallback. |
| Lifecycle | Foreground service + mandatory notification with Disconnect. `onRevoke` stops immediately and never reconnects by itself. |
| Coexistence | Other VPN active → Connect blocked. This app never disables, bypasses or routes around another VPN. |

What it cannot do:

- It cannot change Android Private DNS. If Private DNS is pinned to a hostname, Android may use its own
  DoT path and bypass the virtual resolver; the UI tells the user to set it to Automatic themselves.
- It cannot carry IPv6 DNS from apps if the kernel or resolver chooses a path outside the two virtual
  addresses; it advertises both families, but the OS decides.
- It cannot proxy arbitrary TCP/UDP, inspect app payloads, or make a slow link faster.
- It cannot coexist with another VPN on stock Android: one slot, one owner. The app reports that limit
  rather than pretending otherwise. A VPN started by another app between the eligibility check and
  Android's consent dialog is outside the app's control; the service checks again before `establish()`
  and refuses if a VPN transport is then visible, but the system dialog remains authoritative.
- The app does not request `POST_NOTIFICATIONS`. If the user denied notifications on Android 13+, the
  ongoing notification may not appear in the shade; Disconnect remains available in the Smart DNS
  screen and Android's VPN settings. The service is still foreground and still revocable.
- It is not a speed or censorship-bypass tool, and it makes no claim to defeat ISP throttling.

## 4. Signal strength is partial and permission-gated

| Value | API | Requirement |
| --- | --- | --- |
| Signal level (0–4) | 28+ | `READ_PHONE_STATE` |
| Per-cell `CellSignalStrength` list | 29+ | `READ_PHONE_STATE` |
| RSRP/RSRQ/SINR (LTE) | 29+ via `CellSignalStrengthLte` | `READ_PHONE_STATE` |
| SS-RSRP/SS-RSRQ/SS-SINR (5G NR) | 29+ via `CellSignalStrengthNr` | `READ_PHONE_STATE` |
| Cell identity (CID/PCI/TAC), neighbours | any | **Location permission** — never requested |

- API 26–27: no detailed signal API is used; the Signal screen shows availability instead of numbers.
- Permission denied: the optimizer offers an explicit "allow signal reading" action; everything else
  still works.
- No SIM / airplane mode / no telephony radio: explicit states, no crash.
- Vendor skins (MIUI, One UI, EMUI) may return `Integer.MAX_VALUE` sentinels; all values are range
  checked and out-of-range values render as `—`.
- `TelephonyCallback` on API 31+, `PhoneStateListener` on 26–30.

## 5. ICMP is not available

Raw ICMP sockets need `CAP_NET_RAW`/root or a system app, and carriers often block echo requests. The
app uses HTTPS HEAD (full TLS + HTTP round trip) or TCP connect (handshake only). A failed probe is
reported as a failed probe; it is never converted into "packet loss", because one attempt cannot
distinguish loss from blocking, DNS failure or refusal.

## 6. Throughput measurement is approximate, and the optimizer does not use it

- Android exposes no radio-level throughput counter to apps.
- The speed test measures one HTTP transfer against a URL you provide; the number depends on the
  server, its distance, TCP behaviour, the VPN and current radio conditions.
- No speed-test server is bundled, so the optimizer deliberately does not measure throughput: a
  "speed" claim it cannot stand behind is worse than no claim. The Speed test screen stays available
  with your own URL, with byte and time caps enforced twice.

## 7. `ConnectivityManager` details that are easy to misread

- `NET_CAPABILITY_VALIDATED` means Android's captive-portal check succeeded; a network can be up and
  still not validated. Aurora Net maps that to **Limited**, and the optimizer treats it as a
  connectivity problem worth a re-registration.
- `NET_CAPABILITY_NOT_METERED` is the OS/network's own declaration; tethering and some carriers
  misreport it. It is shown as reported.
- Link bandwidth (`getLinkDownstreamBandwidthKbps`) is an estimate, labelled "Link estimate".
- `getAllNetworks()` is deprecated but is the only way to notice a non-default VPN; failures are caught
  and reported as "not available".

## 8. Permissions

- `READ_PHONE_STATE` is a runtime permission, requested only from the Signal screen or the optimizer's
  explicit action, always with in-app rationale.
- `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` are normal permissions used only by
  the DNS-only service while Smart DNS is connected. The VPN consent itself is a system dialog, not a
  manifest permission.
- Location permissions are never declared, so cell identity cannot leak.
- No `QUERY_ALL_PACKAGES`, no `POST_NOTIFICATIONS`, no exact alarms.
- No `WRITE_SECURE_SETTINGS`: it cannot be granted to a sideloaded app without `adb`, and asking for it
  would be a lie about what the app can do.

## 9. Background behaviour

There is no background monitoring. Network/signal polling lives in the ViewModel scope and stops with
the UI; the optimizer runs only when you tap it. WorkManager was deliberately not added: a periodic
sampler would drain battery and imply continuous monitoring the app cannot honestly provide.

The stability monitor is the closest thing to continuous measurement outside Smart DNS, and it is
deliberately not a service: it starts when the screen resumes, samples one TCP handshake every three
seconds for at most twenty samples, and the resume effect cancels it when the screen is paused.

The only foreground service is `SmartDnsVpnService`, and only while the user has connected Smart DNS.
It stops when disconnected, revoked, or when the tunnel fails. There is no wake lock, no alarm, no
WorkManager and no background polling of any kind.

## 9a. What the DNS intelligence can and cannot tell you

- A DoT probe proves the provider answers **from this device, on this network, right now**. It does not
  prove the provider will still answer in an hour, and it says nothing about a VPN that may later take
  over name resolution.
- The measured query round trip is the time between writing the second DNS query and reading its full
  response on an already-warm TLS session. Handshake cost is reported separately because it dominates
  the first lookup after the session is idle.
- Encrypted DNS changes lookup latency and reliability. It does not raise throughput; no DNS change
  makes a saturated radio faster, and the app never claims otherwise.
- Repeated probes are bounded: at most three sessions per candidate, a fixed candidate list, a cap on
  concurrency, and a hard stop on non-transient failures (blocked port, broken hostname).
- Smart DNS reuses those validated results; it does not re-probe while connected. Its own forwarded-query
  counters are measured, not estimated, but they count DNS messages, not bytes. The app's probe-data
  budget does not meter Smart DNS traffic because Android exposes no per-app byte counter.

## 9b. Probe data accounting

Android exposes no per-app data usage API to a normal app. The probe budget therefore counts only the
bytes the app's own probes measured and reported (`bytesTransferred` on each resolver probe, plus the
download/upload byte counts of a speed test). It is a guard rail for the user's plan, not a meter, and
it cannot limit other apps. On an unmetered link the budget is not applied at all.

The 3.0 health pass is a separate probe path: 8 HEAD/TCP round trips plus 2 `DnsResolver` lookups.
Android exposes no byte count for those APIs, so those few KB are not added to the counter. The pass
is bounded by probe count and timeout, is user-initiated, and never loops in the background; the
resolver benchmark and speed tests remain exactly counted.

## 10. Device notes (Redmi Note 9 Pro, MIUI 12 / Android 12)

- MIUI moves Private DNS to **Settings → Connection & sharing → Private DNS**. The optimizer's steps
  mention both the AOSP path and the MIUI path, because the app cannot know which skin it is running on
  from the network APIs.
- MIUI's "always-on VPN" can hold the VPN slot with its own tunnel; the app reports the VPN, blocks
  Smart DNS Connect, and does not interfere.
- Battery saver on MIUI restricts background data. The app does not claim to change it; Data Saver is
  the documented, user-confirmed lever.
- None of this has been verified on physical hardware in this repository's CI: the build is verified by
  unit tests, Robolectric composition tests and APK inspection only.
