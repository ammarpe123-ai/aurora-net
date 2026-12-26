# Aurora Net

![Android CI](https://github.com/ammarpe123-ai/aurora-net/actions/workflows/android.yml/badge.svg)

A rootless, local-first **mobile-data (4G/5G) optimizer and diagnostics** app for Android. It does
not stop at measuring: it finds the concrete network settings that are actually wrong on *your*
network, proves a fix works before you apply it, takes you to the exact Android screen, verifies the
change, and measures before and after.

It never opens a general-purpose VPN, never asks for root, and never claims a speed-up it did not
measure. Its optional **Smart DNS Connect** is a DNS-only `VpnService`: it captures DNS to two virtual
resolver addresses, forwards it over DNS-over-TLS, and routes nothing else.

- Kotlin 2.0, Jetpack Compose, Material 3, minSdk 26, target/compileSdk 35 (Android 12+ tuned)
- English + Persian (RTL)
- 321 JVM tests (including Robolectric composition tests) plus a Compose instrumentation test
- No analytics, no accounts, no backend, no bundled speed-test server

## Start here: what "optimize" means on Android

A normal app **cannot** write system network settings: `Settings.Global` writes need
`WRITE_SECURE_SETTINGS`, which only system apps hold. So an honest optimizer cannot be a button that
silently "tunes" your phone. Aurora Net is built around what is genuinely possible:

| Step | What Aurora Net does | Automatic? |
| --- | --- | --- |
| 1. Assess | Reads the active network, transport, validation, metering, VPN presence, Private DNS state, Data Saver state | yes |
| 2. Baseline | Measures name-lookup latency and round-trip latency with bounded probes | yes |
| 3. Validate | Opens several DNS-over-TLS (TCP 853) sessions per candidate, with hostname verification, and ranks them by reliability and query latency distribution | yes |
| 4. Decide | Deterministic rules turn those measurements into at most a few concrete actions | yes |
| 5. Apply | Opens the exact Android settings screen for the one change that is justified | needs your confirmation |
| 6. Verify | Reads the setting back, then re-runs the same measurement pass | yes |
| 7. Roll back | Reopens Private DNS with the value captured before the change; the card appears only after Android confirmed the change and only if that value was readable | needs your confirmation |

The validation step is the reason this is an optimizer and not a tip list: many carriers and captive
networks block port 853, so blindly recommending "set Private DNS to a public resolver" is how apps
break people's internet. Aurora Net probes first, repeatedly, and refuses to suggest a resolver that
did not answer *reliably* here — one lucky answer out of three attempts is reported as unreliable, not
as a recommendation.

## What is new in 3.0

- **Network health report** (new screen): one bounded pass (8 TCP/TLS round trips + 2 DNS lookups)
  feeds an explainable bottleneck diagnosis, probe-loss estimate, transparent 0–100 stability score
  with published weights and confidence, and gaming/streaming suitability estimates. Every missing
  metric is `—`, never zero.
- **Probe-loss methodology made explicit.** The app reports *probe loss* over TCP/HTTPS and says why it
  cannot be called packet loss: no ICMP, no packet capture, and a failed probe can be a filtered port or
  a captive portal.
- **Smart DNS Connect** (new screen): a multi-provider catalog (Google Public DNS, Cloudflare,
  Quad9, AdGuard DNS, OpenDNS) is measured over DNS-over-TLS, then either picked automatically from
  the measurements or chosen manually. Tap Connect and Android shows its VPN consent dialog; Aurora
  Net then runs a DNS-only tunnel with **no default route** and forwards UDP/TCP DNS over TLS.
  Automatic mode uses a success/attempt floor, a latency hysteresis margin and a cooldown so a noisy
  link cannot make the selection flap, and it falls back to the best measured provider if the chosen
  one stops answering. Disconnect at any time from the screen or the ongoing notification. It never
  disables another VPN; if one is active, Connect is blocked with an explanation.
- **Connection-drop counter** while the app is open, shown on the Stability screen; no background
  service, no wake lock.
- **Local diagnostic history** now includes score, probe loss, bottleneck and confidence, all stored as
  numbers/tags and exportable as plain text through Android's share sheet.

## What is new in 2.0

- **Resolver intelligence instead of a single ping.** Each candidate gets up to three TLS sessions,
  a warm query plus a measured query per session, a certificate/hostname check, success rate, timeout
  count, median/P95 query latency and handshake cost. The ranking only recommends `VALIDATED`
  providers; `SLOW`, `UNSTABLE`, `HOSTNAME_MISMATCH` and `UNREACHABLE` are shown with their evidence and
  never turned into a Private DNS suggestion. The system lookup median sits next to it as the baseline.
- **Stability monitor** (new screen): one TCP handshake every three seconds for at most twenty samples,
  only while the screen is open. It classifies the window as stable / degraded / unstable from measured
  median, jitter, failure rate and network changes, shows the measured value against the threshold, and
  suggests only actions justified by that window (refresh the connection, use the validated Private DNS,
  restrict background data, check the network mode).
- **Connection advisor** (new screen): states cellular/Wi-Fi/VPN, metered, validation, Android's link
  estimate and signal reading, and whether a Wi-Fi/mobile comparison is even possible. It never
  switches networks; when a comparison is possible it offers the speed test and discloses the data cost
  first.
- **Probe data budget**: a daily ceiling for the app's own probes on metered links, counted from the
  bytes the probes actually measured, enforced before a speed test starts.
- **Cheaper passes**: resolver hostnames are resolved through a bounded in-memory cache, probe timeouts
  follow the measured round trip, and a re-run within three minutes on the same network reuses the
  resolver results instead of spending data again (the UI says so and offers "Probe again").
- **Honest outcome wording**: verification now says *measured improvement*, *no measurable improvement*,
  *measured regression*, *mixed result* or *not enough data* — it never upgrades a noisy delta to a win.

## Capability matrix (non-root, Android 12+, third-party VPN allowed to stay connected)

**(A) Applied automatically by the app**

- Bounded measurement pass (2 DNS lookups, 3 TCP/TLS round trips, up to 4 DoT probes).
- DNS-over-TLS reachability validation of each candidate resolver, including the one currently set.
- Detection of the readable system state: Private DNS mode/hostname, airplane mode, Data Saver.
- Capture of the previous Private DNS value so the change can be undone, kept stable across later runs
  (re-measuring never moves the undo target onto the value the app just helped you set).
- Reading the setting back after you change it, and the before/after comparison.

None of these change your phone's network configuration. That is a platform limit, not a shortcut.

**(B) Real changes you confirm in Android Settings (the app opens the exact screen and verifies it)**

- **Private DNS (DNS over TLS)** — the strongest system-wide lever a normal app can lead you to.
  Affects name resolution for all apps. Reversible in the same screen.
- **Airplane-mode re-registration** — forces the phone to re-attach to the network when Android has
  not validated the connection or probes are failing.
- **Data Saver / background-data restriction** — reduces background traffic competing with the app in
  the foreground on a metered, congested link.
- **Preferred network mode / operator selection** — guidance when the signal is weak and the phone is
  not on 5G; Android exposes no API to read or set this.
- **Phone-state permission** — lets the app read signal strength; every other feature works without it.

**(C) Diagnostics only (measurement, no control)**

Latency, jitter, probe failure rate, DNS latency, throughput against a URL you configure, signal
metrics, VPN presence and underlying transports, link estimates, the direct-vs-tunnel question.

**(D) Impossible without root/privileged access (documented in-app, never faked)**

Writing system DNS/network settings from the app, forcing LTE/5G bands or radio mode, APN editing,
per-app routing or QoS, TCP/MTU tuning, ICMP packet-loss measurement, changing how other apps are
routed, or guaranteeing a faster connection.

## Screens

| Screen | Role |
| --- | --- |
| **Optimize** (start) | The product: assess → validate → act → verify → roll back |
| Network | Transport, validation, metering, roaming, VPN, link estimate, insights preview |
| Signal | RSRP/RSRQ/SINR only when Android exposes them; explicit unavailable states |
| Tests | Latency, DNS benchmark, speed test (opt-in, byte- and time-capped) |
| Stability | Live foreground-only stability window with measured evidence and suggestions |
| Advisor | What the current link is, and whether comparing links is even possible |
| Network health | Bottleneck diagnosis, score, probe loss, gaming/streaming estimates, export |
| Smart DNS Connect | DNS-only encrypted forwarding to one validated resolver, with system consent |
| Settings | Theme, permission, probe budget, history, privacy, honest limitations |

## What it deliberately never does

- **No general-purpose VPN, proxy, packet capture or route manipulation.** The single exception is
  `SmartDnsVpnService`: an opt-in, DNS-only service with host routes for two virtual resolver
  addresses, no default route, and no access to non-DNS traffic. It is labelled *DNS only* in the UI.
  The app never disables another VPN; if one is active, Smart DNS Connect is blocked. It also never
  claims to know which route your traffic takes.
- **No system-setting writes, no hidden settings mutation, no root, no privileged APIs.**
- **No location permission**, so cell identity (CID/PCI/TAC) is intentionally unavailable.
- **No promised speed-up.** Every number shown is measured or `—`.
- **No bundled speed-test server.** You point the speed test at a URL you control.

## Install

Grab the debug APK from CI:

1. Open **Actions** → newest green `Android CI` run → **Artifacts** → `aurora-net-debug-apk`.
2. Install it, or use adb:

```bash
adb install -r app-debug.apk
```

The debug build installs as `com.auroranet.app.debug` and is signed with the standard Android debug
key — fine for personal sideloading, not for distribution.

## Build locally

```bash
export JAVA_HOME=/path/to/jdk-21        # JDK 17+ works
export ANDROID_HOME=/path/to/android-sdk # platform 35, build-tools 35.0.0
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug             # app/build/outputs/apk/debug/app-debug.apk
```

`local.properties` with `sdk.dir=...` is git-ignored.

## Permissions

| Permission | Why | Required? |
| --- | --- | --- |
| `INTERNET` | Latency, DNS, DoT validation and speed probes | Yes, for any measurement |
| `ACCESS_NETWORK_STATE` | Transport, validation, metering, VPN detection | Yes (normal permission) |
| `READ_PHONE_STATE` | Signal strength, radio type, SIM state | **Optional** — asked from Signal or the optimizer, denial is a normal state |
| `FOREGROUND_SERVICE` | Required to keep the DNS-only service alive while Smart DNS is connected | Only for Smart DNS |
| `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | Android 14+ foreground type for VPN apps | Only for Smart DNS |

No `ACCESS_FINE_LOCATION`/`ACCESS_COARSE_LOCATION`, no `QUERY_ALL_PACKAGES`. Smart DNS is the only
foreground service, and only while you have connected it.

## Privacy

- Everything stays on the device (DataStore). No account, sync, analytics or ads.
- History keeps numbers and machine-readable tags only: no hostnames from your browsing, no identifiers.
- Cleartext traffic is disabled; every probe is HTTPS or TLS.
- The only outbound traffic is what you start: bounded probes and one DoT query per candidate resolver.

## Architecture at a glance

```mermaid
flowchart LR
    UI[Compose screens] --> VM[AuroraViewModel]
    VM --> CORE[core: model, metrics, rules, optimizer, validation]
    VM --> CONN[ConnectivityRepository]
    VM --> SIG[SignalRepository]
    VM --> ASSESS[NetworkAssessor]
    ASSESS --> DIAG[LatencyProbe / DnsBenchmark / ResolverProbeClient]
    VM --> STAB[StabilityMonitorRunner]
    VM --> HEALTH[DiagnosticRunner]
    VM --> SMART[SmartDnsController]
    SMART --> VPN[SmartDnsVpnService]
    VPN --> DOT[DotResolverClient]
    ASSESS --> SYS[SystemNetworkSettings]
    VM --> STORE[Settings + History]
    CONN --> CM[ConnectivityManager]
    SIG --> TM[TelephonyManager]
    DIAG --> NET[TLS / TCP sockets]
```

Details: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) ·
API limits: [docs/ANDROID_LIMITATIONS.md](docs/ANDROID_LIMITATIONS.md) ·
Tests: [docs/TESTING.md](docs/TESTING.md) · Release: [docs/RELEASE.md](docs/RELEASE.md).

## Honest limitations (short version)

Android decides what an app may change, and on a non-root device that is almost nothing. The
optimizer's value is that it only suggests changes it has validated on your current network, it proves
the setting actually changed, and it shows the measured difference — including when there is none.
Signal detail depends on the vendor, Private DNS may be overridden by an active VPN, and a single
comparison on a mobile network is not proof of a permanent gain. Smart DNS affects name resolution
only; it cannot raise raw throughput, cannot coexist reliably with another VPN (Android has one VPN
slot), and TCP DNS only works for clients that fall back from UDP.
