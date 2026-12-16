# Architecture

## Goals and hard constraints

1. **No VPN involvement.** No `VpnService`, no `NetworkAgent`, no local tunnel, no proxy, no packet
   capture. The app must be able to run while another app owns Android's single VPN slot.
2. **Rootless.** Only public SDK APIs.
3. **Honest.** Every value is either measured, or shown as unavailable. No invented numbers, no
   "optimisation" that cannot be verified.
4. **Local-first.** DataStore on-device only; the only network traffic is the probe you start.
5. **Small.** One Gradle module, Clean-ish layering without framework ceremony.

## Layers

```mermaid
flowchart TB
    subgraph UI["ui/ — Compose"]
        screens[Screens: Dashboard, Signal, Tests, Speed, Insights, History, Settings]
        comps[Components: GlassCard, SignalGauge, Sparkline, MetricTile, ...]
        theme[Theme: Aurora palette, dark/light, typography]
        nav[AuroraRoot: bottom bar + NavHost]
        vm[AuroraViewModel: UiState + commands]
    end
    subgraph CORE["core/ — pure Kotlin, unit-tested"]
        models[model: NetworkSnapshot, SignalSnapshot, reports, settings]
        metrics[metrics: Statistics, LatencyCalculator, DnsCalculator]
        rules[rules: InsightEngine + thresholds]
        validation[validation: EndpointValidator]
    end
    subgraph DATA["data/ — Android adapters"]
        conn[ConnectivityRepository]
        sig[SignalRepository]
        lat[LatencyProbe]
        dns[DnsBenchmark]
        speed[SpeedTestRunner]
        local[SettingsStore / HistoryStore + HistoryCodec]
    end
    screens --> vm
    comps --> screens
    nav --> screens
    theme --> screens
    vm --> CORE
    vm --> DATA
    conn -->|ConnectivityManager| android1[(Android)]
    sig -->|TelephonyManager| android1
    lat -->|TCP / HTTPS| net[(Network)]
    dns -->|DnsResolver| android1
    speed -->|HTTPS| net
    local -->|DataStore| disk[(Disk)]
```

Dependency rule: `ui → data → core`, and `core` depends on nothing Android-specific. `data` may use
`core` types; `core` never imports `android.*` (the only exception is none — the model files are pure
Kotlin, which is why the metrics and rules tests run on the JVM).

## Components and responsibilities

| File | Responsibility |
| --- | --- |
| `AuroraApp.kt` | Application; builds a small manual `ServiceLocator` (no DI framework) |
| `MainActivity.kt` | Edge-to-edge host; applies theme from persisted settings |
| `core/model/Models.kt` | Snapshots (`NetworkSnapshot`, `SignalSnapshot`), reports, insight types, `SignalQualityMapper`, `NetworkStatusMapper`, `ProbeMethod`, `ProbeEndpoint` |
| `core/model/AuroraSettings.kt` | Persisted preferences + `sanitized()` clamps |
| `core/metrics/Statistics.kt` | median, percentile, jitter, failure rate, bit-rate conversion; `LatencyCalculator`, `DnsCalculator` |
| `core/rules/InsightEngine.kt` | Deterministic rules over snapshots/reports; `InsightThresholds` |
| `core/validation/EndpointValidator.kt` | HTTPS-only URL validation, host/IP validation, host normalization |
| `data/connectivity/ConnectivityRepository.kt` | Active/default network snapshot + 10 s polling flow |
| `data/telephony/SignalRepository.kt` | Signal/SIM/network-type snapshot, `TelephonyCallback` (API 31+) or `PhoneStateListener` (26–30), 5 s polling |
| `data/diagnostics/LatencyProbe.kt` | Sequential TCP connect or HTTPS HEAD probes with timeout, cancellation, VPN/transport context |
| `data/diagnostics/DnsBenchmark.kt` | `DnsResolver` (API 29+) or `LinkProperties` resolver fallback (26–28) |
| `data/diagnostics/SpeedTestRunner.kt` | Bounded download (GET + range) and upload (chunked POST) with byte/time caps |
| `data/diagnostics/ProbePresets.kt` | Built-in probe endpoints, `DnsTargets` parsing |
| `data/local/Stores.kt` | DataStore-backed settings and history (JSON array, cap 200) |
| `data/local/HistoryCodec.kt` | Pure JSON encode/decode with corrupt-input tolerance |
| `ui/AuroraViewModel.kt` | `AuroraUiState`, command handlers, history persistence, insight recomputation |
| `ui/UiText.kt` | Localized labels + pure formatters |
| `ui/navigation/AuroraRoot.kt` | Scaffold, bottom navigation, routes, permission launcher, snackbar |
| `ui/components/Components.kt` | Aurora design system primitives |
| `ui/theme/Theme.kt` | Aurora color schemes, typography, background |

## Data flows

### 1. Network state

```mermaid
sequenceDiagram
    participant VM as AuroraViewModel
    participant C as ConnectivityRepository
    participant S as SignalRepository
    participant CM as ConnectivityManager
    VM->>C: snapshot()
    C->>CM: activeNetwork + capabilities + link properties
    CM-->>C: transport, validated, metered, VPN, bandwidth
    C-->>VM: NetworkSnapshot
    VM->>S: snapshot()
    S-->>VM: SignalSnapshot (or explicit unavailable state)
    VM->>VM: InsightEngine.evaluate(...)
    VM-->>UI: AuroraUiState (StateFlow)
```

Polling (10 s network, 5 s signal) exists only while a collector is active, i.e. while the UI is on
screen. There is no background service and no WorkManager job.

### 2. Latency test

1. Resolve the endpoint from settings (`ProbePresets.resolve`) — custom hosts are validated first.
2. Capture one `NetworkSnapshot` so the report records transport and VPN context.
3. Run `sampleCount` probes sequentially with a 3.5 s timeout each; each sample records success,
   RTT, HTTP/TCP outcome and error text.
4. `LatencyCalculator.summarize` computes attempts/successes/failures, failure rate, min/median/p95/max
   and jitter (mean absolute successive difference).
5. The report is stored in `AuroraUiState`, optionally appended to history, and insights recompute.

### 3. DNS benchmark

Hosts are parsed (split on commas/spaces/newlines, normalized, de-duplicated, max 6). Each host is
resolved `samplesPerHost` times; on API 29+ through `DnsResolver` with the active network, otherwise
through `LinkProperties` DNS servers. Results include the resolver path label. **Nothing is changed
on the device.**

### 4. Speed test

Explicit consent switch + a valid HTTPS URL are required. Download: `GET` with `Range: bytes=0-…`,
read into a 32 KiB buffer until the byte cap, the time cap, or EOF. Upload: `POST` with
`setChunkedStreamingMode` writing a 32 KiB buffer until the caps. Both report bytes, duration,
bits/second, stop reason and error text. Results are labelled with timestamp, transport, metering and
VPN context.

### 5. Insights

`InsightEngine.evaluate(InsightInput)` returns a list sorted by severity (WARNING → CAUTION → INFO →
POSITIVE). Each insight carries `value` and `threshold` where a measurement exists, which the UI
renders as "Measured X · threshold Y".

| Rule | Trigger | Severity |
| --- | --- | --- |
| `OFFLINE` | no default network | warning |
| `NO_VALIDATED_INTERNET` | connected, not validated | caution |
| `WIFI_TRANSPORT_NOTICE` | active transport is Wi-Fi | info |
| `VPN_ACTIVE` | VPN transport detected | info |
| `METERED_CONNECTION` | metered capability | info |
| `ROAMING_ACTIVE` | roaming capability | warning |
| `NO_SIM` / `AIRPLANE_MODE` | reported by telephony | warning |
| `SIGNAL_PERMISSION_MISSING` | signal restricted by permission | info |
| `WEAK_SIGNAL` | quality weak/very weak (RSRP ≤ −106 dBm) | caution |
| `FAIR_SIGNAL` | quality fair (−105…−96 dBm) | info |
| `HIGH_LATENCY` | median ≥ 150 ms (caution) / ≥ 300 ms (warning) | caution / warning |
| `ELEVATED_JITTER` | jitter ≥ 50 ms | caution |
| `HIGH_FAILURE_RATE` | failures ≥ 10 % (caution) / ≥ 30 % (warning) | caution / warning |
| `DNS_SLOW` | median ≥ 120 ms | caution |
| `DNS_FAILURES` | failures ≥ 10 % | caution |
| `SPEED_ENDPOINT_NOT_CONFIGURED` | no speed result and no URL set | info |
| `LOW_THROUGHPUT` | download < 5 Mbps | caution |
| `GOOD_THROUGHPUT` | download ≥ 25 Mbps | positive |
| `STABLE_CONNECTION` | ≥ 3 successful probes, median < 150 ms, failures < 10 %, nothing else flagged | positive |

### 6. History

`HistoryStore` keeps a JSON array in DataStore (max 200 records, newest first). Records store numeric
metrics plus tags only:

```json
{"id":"…","timestampMillis":1700000000000,"kind":"LATENCY",
 "metrics":{"median_ms":42.0,"p95_ms":61.0,"failure_rate":0.0},
 "tags":{"transport":"CELLULAR","vpn":"false"}}
```

`HistoryCodec` ignores unknown keys and returns an empty list for corrupt payloads, so a bad write can
never crash the app. Clearing history is a single explicit action with confirmation.

## VPN coexistence model

- Detection: `NetworkCapabilities.TRANSPORT_VPN` on the active network, plus best-effort enumeration
  of underlying non-VPN transports via `NetworkCapabilities.underlyingNetworks` (API 29+).
- Reports record `vpnActive` so a slow result can be read in context ("this went through the tunnel").
- The app never binds sockets to a specific network, never calls `setUnderlyingNetworks`, and never
  asks for `BIND_VPN_SERVICE`. Probes simply follow the system default route, which is what a user
  actually experiences.

## Threading

- All I/O runs on `Dispatchers.IO` inside `viewModelScope`; probes are sequential and cancellable.
- `TelephonyCallback` is registered on a single-thread executor; snapshots are read under a lock.
- UI state is a single `MutableStateFlow<AuroraUiState>`; Compose collects it with
  `collectAsStateWithLifecycle`.

## Trade-offs

- **DataStore instead of Room**: history is a small append-only list with a cap, so a relational
  database would add build weight and migration burden for no query benefit.
- **Polling instead of WorkManager**: diagnostics are foreground-only by design; a background sampler
  would drain battery and imply monitoring the app cannot honestly provide.
- **Manual service locator instead of Hilt**: one module, one graph, no annotation processing cost.
- **No ICMP**: privileged; TCP/TLS handshake RTT is the closest rootless proxy for reachability.
