# Architecture

## Goals and hard constraints

1. **Optimizer first.** The primary flow is `Optimize now`: assess → validate → act → verify → roll
   back. Diagnostics are secondary screens that feed it.
2. **No VPN involvement.** No `VpnService`, no `NetworkAgent`, no tunnel, no proxy, no packet capture.
   The app must keep working while another app owns Android's single VPN slot.
3. **Rootless.** Only public SDK APIs, and no `WRITE_SECURE_SETTINGS`.
4. **Honest.** A value is either measured or `—`. A change is either applied and verified, or presented
   as something only the user can do. "Impossible" is a first-class state, not hidden.
5. **Local-first.** DataStore only; the network traffic is the probe you start.
6. **Small.** One Gradle module, layered without framework ceremony.

## Layers

```mermaid
flowchart TB
    subgraph UI["ui/ — Compose"]
        screens[Screens: Optimize, Network, Signal, Tests, Speed, Insights, History, Settings]
        comps[Components: GlassCard, StatusPill, MetricTile, SignalGauge, ...]
        theme[Theme: Aurora palette, dark/light]
        nav[AuroraRoot: bottom bar + NavHost + resume hook]
        vm[AuroraViewModel: UiState + commands]
    end
    subgraph CORE["core/ — pure Kotlin, unit-tested"]
        models[model: snapshots, reports, settings]
        metrics[metrics: Statistics, Latency/DNS calculators]
        rules[rules: InsightEngine]
        optimizer[optimizer: OptimizerEngine, PrivateDnsPlanner, OutcomeEvaluator, ResolverCatalog, DnsWireQuery, capability model]
        validation[validation: EndpointValidator]
    end
    subgraph DATA["data/ — Android adapters"]
        conn[ConnectivityRepository]
        sig[SignalRepository]
        lat[LatencyProbe]
        dns[DnsBenchmark]
        speed[SpeedTestRunner]
        assess[NetworkAssessor]
        probe[ResolverProbeClient]
        sys[SystemNetworkSettings]
        intents[SettingIntents]
        local[SettingsStore / HistoryStore + codec]
    end
    screens --> vm
    vm --> CORE
    vm --> assess
    vm --> intents
    assess --> lat
    assess --> dns
    assess --> probe
    assess --> sys
    conn -->|ConnectivityManager| android[(Android)]
    sig -->|TelephonyManager| android
    probe -->|TLS 853| net[(Network)]
    lat -->|TCP / HTTPS| net
    sys -->|Settings.Global read| android
```

Dependency rule: `ui → data → core`. `core` never imports `android.*`, which is why every decision rule
is testable on the JVM.

## The optimizer

### Domain model (`core/optimizer`)

| Type | Meaning |
| --- | --- |
| `Capability` | `AUTOMATIC` (app does it, no system change), `USER_CONFIRMED` (only the user can), `DIAGNOSTIC_ONLY`, `UNAVAILABLE` |
| `ActionId` / `ActionReason` / `SettingTarget` | What to do, why, and which Android screen it needs |
| `LimitNote` | Honest statements about controls the app cannot reach, rendered as their own card |
| `ResolverProbe` | Result of one DoT reachability check (host, provider, reachable, rtt, error code, is-current) |
| `OptimizerContext` | Everything the rules may look at: network, signal, permission, Private DNS state, Data Saver state, airplane mode, baseline, probe results |
| `RecommendedAction` / `OptimizerPlan` | Output: ordered actions plus the limit list |
| `MetricComparison` / `OutcomeVerdict` | Before/after evaluation with an explicit noise floor |

### Decision rules (`OptimizerEngine` + `PrivateDnsPlanner`)

The engine is a pure function of `OptimizerContext`:

1. **No connection** → one action: refresh the radio (`AIRPLANE_MODE`), reason `OFFLINE` or
   `AIRPLANE_MODE_ON`.
2. **Telephony without `READ_PHONE_STATE`** → offer the permission, so signal advice becomes possible.
3. **Resolver validation** → when at least one candidate answered, an `AUTOMATIC` action records what
   the app did (which provider answered, in how many ms). It never targets a setting.
4. **Private DNS** (`PrivateDnsPlanner`):
   - no probe data at all → keep, `NOTHING_TO_CHANGE`;
   - nothing answered and the device is pinned to a hostname → suggest going back to Automatic;
   - nothing answered otherwise → keep, and the plan carries `PORT_853_BLOCKED`;
   - pinned to the fastest validated host → keep, `ALREADY_BEST_RESOLVER`;
   - pinned to a host that did not answer → switch, `CURRENT_RESOLVER_BROKEN`;
   - another candidate is ≥25 % **and** ≥20 ms faster → switch, `FASTER_RESOLVER_AVAILABLE`;
   - lookups failed ≥10 % → switch, `DNS_FAILURES`; median ≥120 ms → switch, `DNS_SLOW`.
5. **Connection refresh** → not validated, probe failure rate ≥30 %, or every DNS query failed.
6. **Data Saver** → metered, Data Saver off, and latency ≥200 ms or failures ≥10 %.
7. **Preferred network mode** → cellular, signal fair or worse, and not already on 5G.
8. If no user action exists → a `DIAGNOSTIC_ONLY` "nothing to change" card, so the result is never an
   empty screen.

Ordering is by reason weight: connectivity problems first, then the automatic validation receipt, then
DNS, then data/mode advice, then the informational card.

### Execution state machine (`AuroraViewModel`)

```
IDLE → ASSESSING → READY ─┬→ (user opens a setting) → ON_RESUME reads it back
                          │        ├ detected  → VERIFYING → VERIFIED
                          │        └ not yet   → stays READY, status "not seen yet"
                          └→ VERIFYING (manual) → VERIFIED
```

- `runOptimizer()` builds the context through `NetworkAssessor`, plans, and stores the previous Private
  DNS value for rollback.
- `onSettingActionOpened(action, opened)` records whether the screen actually opened. `opened == false`
  becomes a `FAILED` status plus a snackbar, never a silent success.
- `onOptimizerResumed()` (driven by `LifecycleResumeEffect` in `AuroraRoot`) re-reads the system state
  and compares it with what the action expected. A change is reported only when Android reports the new
  value. Airplane-mode re-registration cannot be read back, so it is labelled *confirmed by measurement
  only*.
- `verifyOptimizer()` re-runs the identical measurement pass and classifies the delta with
  `OutcomeEvaluator` (10 % / 5 ms noise floor; a failure-rate floor of 2 points).
- `beginPrivateDnsRollback(opened)` reopens the same screen with the captured value.

Rollback is a small pure type, `RollbackPlan(previous, applied)`, recomputed at the start of every run by
`RollbackCapture.next`:

- the first run captures the value Android reports *before* anything is applied;
- re-running keeps that original target while the setting still differs from it, so "restore previous"
  cannot silently become "re-apply what the app just helped you set";
- if the setting already matches the capture again (you reverted it), the pending undo is dropped;
- `applied` is set only when Android reports the new value, and `canRestore` additionally requires a
  readable captured value, so the undo card never offers to restore something the app never read.

### Measurement budget

| Step | Cost |
| --- | --- |
| Baseline DNS | 2 hosts × 1 lookup, cache bypassed |
| Baseline latency | 3 TCP/TLS round trips, 150 ms apart |
| DoT validation | up to 4 hosts in parallel, 2.5 s timeout each, one `A` query for `example.com` |
| Verification | the same as baseline |

Everything is user-initiated, cancellable, and bounded by bytes and time.

## Components and responsibilities

| File | Responsibility |
| --- | --- |
| `core/model/Models.kt` | Snapshots, reports, insight types, `SignalQualityMapper`, `NetworkStatusMapper` |
| `core/model/AuroraSettings.kt` | Persisted preferences + `sanitized()` clamps |
| `core/metrics/Statistics.kt` | median, percentile, jitter, failure rate, bit rate; latency/DNS calculators |
| `core/rules/InsightEngine.kt` | Deterministic diagnostic rules + thresholds (secondary screen) |
| `core/optimizer/*` | Capability model, decision rules, DNS wire query, outcome evaluation |
| `core/validation/EndpointValidator.kt` | HTTPS-only URL validation, host validation/normalisation |
| `data/connectivity/ConnectivityRepository.kt` | Active network snapshot, VPN detection, 10 s polling |
| `data/telephony/SignalRepository.kt` | Signal/SIM/network type, `TelephonyCallback` or `PhoneStateListener` |
| `data/diagnostics/LatencyProbe.kt` | TCP connect / HTTPS HEAD probes with timeout and cancellation |
| `data/diagnostics/DnsBenchmark.kt` | `DnsResolver` (29+) or `InetAddress` fallback |
| `data/diagnostics/SpeedTestRunner.kt` | Bounded download/upload with byte and time caps |
| `data/optimizer/SystemNetworkSettings.kt` | Read-only Private DNS / airplane / Data Saver access |
| `data/optimizer/ResolverProbeClient.kt` | Repeated DoT probes (up to 3 sessions, warm + measured query) with certificate/hostname checks, adaptive timeout, capped concurrency, byte accounting and the DNS cache |
| `core/optimizer/ResolverMeasurement.kt` | `ResolverRanker`: aggregates attempts into median/P95/handshake/success rate, assigns `VALIDATED`/`SLOW`/`UNSTABLE`/`HOSTNAME_MISMATCH`/`UNREACHABLE`, ranks candidates |
| `core/optimizer/DnsCache.kt` | Bounded LRU + TTL cache for the app's own hostname lookups (never used by the benchmark) |
| `core/optimizer/ProbePolicy.kt` | `ProbeReusePolicy` (same fingerprint + 3 min, opt-out with "Probe again") and `ProbeTimeoutPolicy` (adaptive 1.5–6 s) |
| `core/optimizer/ProbeBudget.kt` | Daily probe-data ceiling; `ProbeUsageRepository` persists the measured byte count |
| `core/rules/StabilityClassifier.kt` | Rolling window → stable/degraded/unstable + trend, with measured evidence per threshold |
| `core/rules/StabilityAdvisor.kt` | Suggestions justified by that window only |
| `core/rules/ConnectionAdvisor.kt` | Honest link description; offers a manual comparison, never a switch |
| `data/diagnostics/StabilityMonitorRunner.kt` | Foreground-only sampling loop, bounded sample count, cancellable |
| `data/optimizer/NetworkAssessor.kt` | Composes the measurement pass and the probe set into `OptimizerContext` |
| `data/optimizer/SettingIntents.kt` | Opens the exact Android screen, with documented fallbacks |
| `data/local/Stores.kt` | DataStore settings + history (JSON array, cap 200) |
| `ui/AuroraViewModel.kt` | UI state, test commands, optimizer state machine, history persistence |
| `ui/OptimizerUiState.kt` | Optimizer phases, action records, pending setting, verification |
| `ui/UiText.kt` | Localised labels and pure formatters |
| `ui/navigation/AuroraRoot.kt` | Scaffold, bottom bar (Optimize first), routes, permission launcher, resume hook |
| `ui/screens/OptimizeScreen.kt` | The primary flow, action cards, before/after block, limits card |

### Stability monitor

```mermaid
flowchart LR
    SCREEN[StabilityScreen] -- resume --> VM[startStabilityMonitor]
    VM --> RUN[StabilityMonitorRunner]
    RUN -- 1 TCP handshake / 3 s --> TARGET[1.1.1.1:443]
    RUN --> VM
    VM --> CLS[StabilityClassifier]
    CLS --> ADV[StabilityAdvisor]
    ADV --> SCREEN
    SCREEN -- pause --> VM[stopStabilityMonitor]
```

The window is capped at 20 samples. The classification needs 4 samples; below that it reports
`COLLECTING` and says so, which is the difference between "stable" and "no data yet".

## Data flows

### 1. Optimize now

```mermaid
sequenceDiagram
    participant U as User
    participant S as OptimizeScreen
    participant VM as AuroraViewModel
    participant A as NetworkAssessor
    participant P as ResolverProbeClient
    participant E as OptimizerEngine
    U->>S: Optimize now
    S->>VM: runOptimizer()
    VM->>A: assess(network, signal, settings)
    A->>A: DNS baseline + latency baseline
    A->>P: probe catalog + current hostname (parallel)
    P-->>A: reachable / blocked / timeout per host
    A-->>VM: OptimizerContext
    VM->>E: plan(context)
    E-->>VM: OptimizerPlan(actions, limits)
    VM-->>S: READY + plan
    U->>S: Open Android settings
    S->>VM: onSettingActionOpened(action, opened)
    U->>S: (returns to app)
    S->>VM: onOptimizerResumed()
    VM->>VM: read setting back → DETECTED / NOT_DETECTED
    VM->>A: remeasure()
    VM-->>S: VERIFIED + MetricComparison[]
```

### 2. Network state

`ConnectivityRepository.observe()` registers a default-network callback and polls every 10 s while the UI
is alive; `SignalRepository.observe()` does the same at 5 s. Both emit snapshots consumed by the
ViewModel, which recomputes diagnostics.

### 3. Diagnostics (secondary)

Latency and DNS tests are unchanged in behaviour: sequential bounded probes, summaries from pure
calculators, optional history records storing numbers and tags only.

## VPN coexistence model

- Detection: `TRANSPORT_VPN` on the active network, plus a best-effort `getAllNetworks()` scan for a
  non-default VPN.
- Reporting: badges on the Optimize and Network screens; `LimitNote.VPN_OWNS_ROUTING` in every plan.
- Non-interference: no socket binding away from the default route, no VPN network request, no attempt to
  disable the VPN, no claim about which route traffic takes.
- Consequence: with a VPN active, the measurements describe the tunnel path and Private DNS may be
  overridden by the VPN's resolver. The UI states this next to the numbers.

## Threading

- I/O on `Dispatchers.IO`; probes are sequential inside a measurement pass, resolver probes run in
  parallel with per-host timeouts.
- The optimizer and the manual tests own separate `Job`s so cancelling one does not cancel the other.
- UI state is a single `MutableStateFlow<AuroraUiState>`; Compose collects it with
  `collectAsStateWithLifecycle`.

## Trade-offs

- **Guided changes instead of silent ones.** The platform forbids the silent version; a fake "Optimized"
  toast would be the only alternative, and it is a lie.
- **DoT probing before advising.** Costs a few hundred milliseconds and up to 4 connections, and is the
  difference between a helpful suggestion and breaking DNS on a network that filters port 853.
- **No throughput in the optimizer.** Without a bundled server there is no honest throughput number, so
  the optimizer uses DNS and round-trip latency, which it can measure against neutral endpoints.
- **DataStore instead of Room**; **polling instead of WorkManager**; **manual service locator instead of
  Hilt** — same reasoning as before: small scope, foreground-only, one module.
