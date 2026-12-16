# Aurora Net

![Android CI](https://github.com/ammarpe123-ai/aurora-net/actions/workflows/android.yml/badge.svg)

A rootless, local-first diagnostics assistant for **mobile data (4G/5G)** on Android. It reads what
Android actually exposes, measures latency/DNS/throughput with bounded probes, and explains the
result with transparent rules. It never pretends to tune the radio, and it never opens a VPN.

- Kotlin 2.0, Jetpack Compose, Material 3, minSdk 26, target/compileSdk 35
- English + Persian (RTL), light/dark themes
- 72 JVM tests (including a Robolectric startup/composition smoke test) plus a Compose instrumentation test
- No analytics, no accounts, no network calls except the probes you start

## What it does

| Area | Behaviour |
| --- | --- |
| Dashboard | Transport, cellular generation, validated internet, metering, roaming, VPN presence, link estimate, refresh |
| Signal | RSRP/RSRQ/SINR/dBm and level **only when Android exposes them**; explicit "restricted / no SIM / airplane / unsupported" states |
| Latency | TCP or HTTPS round trips to configurable endpoints; median, P95, jitter, failure rate, per-sample chart |
| DNS | App-level resolution benchmark through `DnsResolver` (API 29+) or link properties; explicitly not a system DNS change |
| Speed | Opt-in, byte- and time-capped GET (download) and chunked POST (upload) against **your** HTTPS URL |
| Insights | Deterministic rules; each card shows the measured value and the threshold that fired |
| History | Local JSON in DataStore, capped at 200 records, one-tap clear |
| Settings | Theme, permission state, history, privacy, honest limitations |

## What it deliberately does not do

- **No `VpnService`, no tunnel, no local VPN, no proxy, no packet interception.** Android allows one
  active VPN; Aurora Net stays out of that slot so a third-party VPN (JumpJump, WireGuard, …) keeps
  working. The app only *reports* that a VPN is active.
- **No system DNS changes.** Android does not allow it from an app, and the UI says so.
- **No radio/band/mode forcing, no root, no hidden settings mutation.**
- **No promised speed improvement.** The app measures and explains; it does not tune anything.
- **No ICMP ping.** Raw ICMP needs root or a privileged socket, so reachability is measured over
  TCP/TLS instead. Failures are reported as failed probes, never as "packet loss".
- **No bundled speed-test server.** You point it at a URL you control, so no third party is hammered.

## Install

Grab the debug APK from the latest CI run:

1. Open the **Actions** tab → newest green `Android CI` run → **Artifacts** → `aurora-net-debug-apk`.
2. Unzip and install, or use adb:

```bash
adb install -r app-debug.apk
```

The debug build installs as `com.auroranet.app.debug` (separate from any release build) and is signed
with the standard Android debug key — suitable for personal sideloading, not for distribution.

## Build locally

Requirements: JDK 17+ (JDK 21 tested), Android SDK with platform 35 and build-tools 35.0.0.

```bash
export ANDROID_HOME=$HOME/Android/Sdk      # or wherever your SDK lives
./gradlew testDebugUnitTest               # 72 JVM tests
./gradlew assembleDebug                   # app/build/outputs/apk/debug/app-debug.apk
./gradlew connectedDebugAndroidTest       # optional: needs a device/emulator
```

The build needs `local.properties` with `sdk.dir=...` (git-ignored) or `ANDROID_HOME`/`ANDROID_SDK_ROOT`.

## Permissions

| Permission | Why | Required? |
| --- | --- | --- |
| `INTERNET` | Latency, DNS and speed probes | Yes, for tests |
| `ACCESS_NETWORK_STATE` | Transport, validation, metering, VPN detection | Yes (normal permission) |
| `READ_PHONE_STATE` | Signal strength, radio type, SIM state | **Optional** — requested from the Signal screen with rationale; every other feature works without it |

`ACCESS_FINE_LOCATION`/`ACCESS_COARSE_LOCATION` are **never** requested, so cell identity
(CID/PCI/TAC) is intentionally unavailable.

## Privacy

- Everything is stored on the device (DataStore). No account, no sync, no analytics, no ads.
- History keeps numbers and transport tags only: no hostnames from your browsing, no identifiers, no location.
- Cleartext traffic is disabled by `network_security_config.xml`; every probe is HTTPS.
- No secrets or API keys exist in the app or the repository.

## Architecture at a glance

```mermaid
flowchart LR
    UI[Compose screens] --> VM[AuroraViewModel]
    VM --> CORE[core: models, metrics, rules, validation]
    VM --> CONN[ConnectivityRepository]
    VM --> SIG[SignalRepository]
    VM --> DIAG[LatencyProbe / DnsBenchmark / SpeedTestRunner]
    VM --> STORE[Settings + History stores]
    CONN --> CM[ConnectivityManager]
    SIG --> TM[TelephonyManager / TelephonyCallback]
    DIAG --> NET[HTTPS / TCP sockets]
    STORE --> DS[DataStore]
```

Details, thresholds and data flows: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
Android API constraints: [docs/ANDROID_LIMITATIONS.md](docs/ANDROID_LIMITATIONS.md).
Test plan: [docs/TESTING.md](docs/TESTING.md). Build/release: [docs/RELEASE.md](docs/RELEASE.md).

## Project layout

```
app/src/main/kotlin/com/auroranet/app/
├── AuroraApp.kt              Application + manual service locator
├── MainActivity.kt           Edge-to-edge Compose host
├── core/model/               Pure data models, thresholds enums, settings
├── core/metrics/             Statistics + latency/DNS summarizers
├── core/rules/               InsightEngine (deterministic recommendations)
├── core/validation/          HTTPS/host validation, URL normalization
├── data/connectivity/        ConnectivityManager snapshots + polling
├── data/telephony/           Signal/SIM/network-type snapshots
├── data/diagnostics/         Latency, DNS and speed-test runners
├── data/local/               DataStore settings + history, JSON codec
└── ui/                       Theme, components, screens, ViewModel, navigation
```

## Known limitations (short version)

Signal detail depends on Android version, vendor and permissions; DNS results are app-level only;
the speed test is a bounded sample, not a certified benchmark; VPN routing is detected but not
controlled. The full list is in [docs/ANDROID_LIMITATIONS.md](docs/ANDROID_LIMITATIONS.md) and inside
the app under Settings → Honest limitations.
