# Aurora Net

![Android CI](https://github.com/ammarpe123-ai/aurora-net/actions/workflows/android.yml/badge.svg)

A rootless, local-first **mobile-data (4G/5G) optimizer and diagnostics** app for Android. It does
not stop at measuring: it finds the concrete network settings that are actually wrong on *your*
network, proves a fix works before you apply it, takes you to the exact Android screen, verifies the
change, and measures before and after.

It never opens a VPN, never asks for root, and never claims a speed-up it did not measure.

- Kotlin 2.0, Jetpack Compose, Material 3, minSdk 26, target/compileSdk 35 (Android 12+ tuned)
- English + Persian (RTL)
- 156 JVM tests (including Robolectric composition tests) plus a Compose instrumentation test
- No analytics, no accounts, no backend, no bundled speed-test server

## Start here: what "optimize" means on Android

A normal app **cannot** write system network settings: `Settings.Global` writes need
`WRITE_SECURE_SETTINGS`, which only system apps hold. So an honest optimizer cannot be a button that
silently "tunes" your phone. Aurora Net is built around what is genuinely possible:

| Step | What Aurora Net does | Automatic? |
| --- | --- | --- |
| 1. Assess | Reads the active network, transport, validation, metering, VPN presence, Private DNS state, Data Saver state | yes |
| 2. Baseline | Measures name-lookup latency and round-trip latency with bounded probes | yes |
| 3. Validate | Opens a DNS-over-TLS (TCP 853) session to each public resolver and checks it really answers **on this network** | yes |
| 4. Decide | Deterministic rules turn those measurements into at most a few concrete actions | yes |
| 5. Apply | Opens the exact Android settings screen for the one change that is justified | needs your confirmation |
| 6. Verify | Reads the setting back, then re-runs the same measurement pass | yes |
| 7. Roll back | Reopens Private DNS with the value captured before the change; the card appears only after Android confirmed the change and only if that value was readable | needs your confirmation |

The validation step is the reason this is an optimizer and not a tip list: many carriers and captive
networks block port 853, so blindly recommending "set Private DNS to a public resolver" is how apps
break people's internet. Aurora Net probes first and refuses to suggest a resolver that does not answer
here.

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
| Settings | Theme, permission, history, privacy, honest limitations |

## What it deliberately never does

- **No `VpnService`, tunnel, local VPN, proxy or packet interception.** Android allows one VPN; Aurora
  Net stays out of that slot so a third-party VPN (JumpJump, WireGuard, …) keeps working. It reports
  that a VPN is present, never disables it, and never claims to know which route your traffic takes.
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

No `ACCESS_FINE_LOCATION`/`ACCESS_COARSE_LOCATION`, no `QUERY_ALL_PACKAGES`, no foreground service.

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
comparison on a mobile network is not proof of a permanent gain.
