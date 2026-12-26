# AGENTS.md

Repository notes for future agent sessions. Read this before changing code.

## What this project is

Aurora Net: a rootless, local-first **mobile-data optimizer and diagnostics** app for Android.
Kotlin + Compose, one module (`:app`), package `com.auroranet.app`. The primary screen is the optimizer
(`Optimize now`); diagnostics are secondary screens that feed it.

## Hard rules

- **No general-purpose VPN, tunnel, proxy, packet capture or route change.** The one deliberate
  exception is `data/smartdns/SmartDnsVpnService`: an opt-in, DNS-only `VpnService`. It adds host
  routes for exactly two virtual resolver addresses, has **no default route**, forwards only UDP/TCP
  DNS to the selected resolver over TLS, and never proxies or inspects app traffic. The UI calls it
  "Smart DNS Connect" and states "DNS only". If another VPN is active, Connect is blocked; the app
  must never disable, bypass or route around that VPN. Any second `VpnService`, `NetworkAgent`, packet
  capture or route change is still forbidden.
- **Never write system settings.** `Settings.Global` reads are fine; writes need
  `WRITE_SECURE_SETTINGS`, which a sideloaded app does not have. Optimizations are *guided*: open the
  exact screen, read the value back, then verify by measurement.
- **Never claim** system DNS changes, radio/band tuning, packet-loss measurement from ICMP, or
  guaranteed speed improvements.
- **Never mark an action as applied unless it was.** `Capability.AUTOMATIC` is only for app-internal
  work (measurement, DoT validation, rollback capture) and must never target a `SettingTarget`.
- No root, no privileged APIs, no location permission (cell identity stays unavailable on purpose).
- No secrets, keystores, analytics SDKs, or cleartext traffic.
- Probe traffic must stay bounded (byte + time caps) and user-initiated.

## Build and test

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64   # JDK 17+ works
export ANDROID_HOME=/opt/android-sdk                  # platform 35, build-tools 35.0.0
./gradlew :app:testDebugUnitTest                      # 321 tests
./gradlew :app:assembleDebug      # -> app/build/outputs/apk/debug/app-debug.apk
```

`local.properties` is git-ignored; CI installs the SDK itself.

## Layout

```
core/model, core/metrics, core/rules, core/validation, core/optimizer,
core/diagnostics, core/smartdns                                        pure Kotlin, JVM-tested
data/connectivity, data/telephony, data/diagnostics, data/optimizer, data/local,
data/smartdns                                                          Android adapters
ui/theme, ui/components, ui/screens, ui/navigation, ui/AuroraViewModel.kt, ui/OptimizerUiState.kt,
ui/StabilityUiState.kt, ui/DiagnosticsUiState.kt, ui/SmartDnsUiState.kt, ui/UiText.kt
res/values/strings.xml + res/values-fa/strings.xml      keep both in sync (app_name untranslated)
```

2.0 additions worth knowing:

- `core/optimizer/ResolverMeasurement.kt` — `ResolverAttempt`, `ResolverProbe` extensions,
  `ResolverRanker` (aggregation, verdicts, ranking), `ResolverThresholds`.
- `core/optimizer/DnsCache.kt` — bounded LRU + TTL cache for the app's own hostname lookups.
- `core/optimizer/ProbePolicy.kt` — `ProbeReusePolicy` (same-network, 3 min, never after a transport or
  VPN change) and `ProbeTimeoutPolicy` (1.5–6 s from the measured median).
- `core/optimizer/ProbeBudget.kt` — daily probe-data ceiling decision + accumulation.
- `core/rules/StabilityClassifier.kt` / `StabilityAdvisor.kt` — rolling-window classification with
  explicit evidence, and the advice it justifies.
- `core/rules/ConnectionAdvisor.kt` — honest link description + manual comparison advice.
- `data/diagnostics/StabilityMonitorRunner.kt` — foreground-only sampling loop (1 TCP handshake/tick).
- `ui/screens/StabilityScreen.kt`, `ui/screens/AdvisorScreen.kt` — the two new 2.0 screens; both are in
  the dashboard, not the bottom bar.

3.0 additions:

- `core/diagnostics/DiagnosticEngine.kt` — pure bottleneck rules, probe-loss estimate, notes and limits.
- `core/diagnostics/CompositeScore.kt` — weighted 0–100 score with renormalised weights; null below the
  evidence floor.
- `core/diagnostics/DiagnosticProfiles.kt` — gaming/streaming estimates from the same measurements.
- `core/diagnostics/ConnectionDropTracker.kt` — connected→disconnected transitions in one app window.
- `core/diagnostics/ReportText.kt` — plain-text export with UI-supplied labels (no Android in core).
- `core/smartdns/*` — `DnsMessage`, `DnsPacketCodec`, `TcpDnsRelay`, eligibility and tunnel plan.
- `data/diagnostics/DiagnosticRunner.kt` — bounded health pass: 8 TCP/TLS probes + 2 DNS lookups.
- `data/smartdns/DotResolverClient.kt` — persistent DoT client, SNI + hostname verification, every
  upstream socket `protect()`ed before connect.
- `data/smartdns/SmartDnsVpnService.kt` — the only `VpnService`; foreground notification; no default
  route; owns UDP/TCP DNS relay. `SmartDnsBridge` is the one-process state bridge.
- `ui/screens/HealthScreen.kt`, `ui/screens/SmartDnsScreen.kt` — dashboard screens.

Multi-provider Smart DNS (added on `aurora-net-3-multiprovider-dns`):

- `core/optimizer/ResolverCatalog.kt` — five DoT providers (Google, Cloudflare, Quad9, AdGuard,
  OpenDNS) with two published IPv4 bootstrap endpoints each, the DoT hostname, any documented alias
  and a factual privacy/filtering profile. `candidates` is DoT-only; `bootstrapAddresses` on
  `ResolverCandidate` feeds both the probe and the tunnel. Never add a provider without a working DoT
  endpoint: the tunnel has no plaintext path.
- `core/smartdns/ResolverSelection.kt` — `AdaptiveResolverSelector` with `ResolverSelectionPolicy`
  (2 attempts, 0.66 success, 20 ms/15 % hysteresis, 2 min cooldown, 3 min staleness). Manual mode
  wins while the chosen provider answers; otherwise it falls back to the best measured provider.
  Persisted auto state lives in `AuroraSettings.smartDnsAuto*`.
- `core/smartdns/SmartDnsUpstream.kt` — maps provider→host/bootstrap and rejects a provider/host
  mismatch so the tunnel cannot be pointed at another provider's certificate.
- `core/validation/HostnameMatcher.kt` — SAN-based hostname verification (DNS + IP SANs, RFC 6125
  wildcards). Do **not** use `HttpsURLConnection.getDefaultHostnameVerifier()`: on the JVM it rejects
  every name, so probe and tunnel would disagree. The handshake still validates chain trust.
- **Pitfall (Android 12 "Smart DNS does not connect"):** `VpnService.protect(Socket)` reads the
  socket's file descriptor, and an unconnected `Socket`/`SSLSocket` has no valid descriptor. The
  client must `bind()` the raw socket first, then `protect()`, then `connect()`, then layer TLS with
  `SSLSocketFactory.createSocket(raw, host, 853, true)`. `DotResolverClientTest` pins this order.
- `SmartDnsVpnService` now calls `DotResolverClient.selfTest()` after the handshake and only publishes
  `CONNECTED` when a real query answers.

## The optimizer in one paragraph

`NetworkAssessor` runs a bounded pass (2 DNS lookups, 3 TCP/TLS round trips, up to 4 DoT probes) and
returns an `OptimizerContext`. `OptimizerEngine` + `PrivateDnsPlanner` turn it into an `OptimizerPlan`
of `RecommendedAction`s and `LimitNote`s. `AuroraViewModel` opens the matching Android screen, reads the
setting back on resume, re-measures, and classifies the delta with `OutcomeEvaluator`. Private DNS is
the strongest system-wide lever; a DoT probe must pass before it is ever suggested, because port 853 is
often blocked and a bad hostname breaks DNS for every app.

## Conventions

- New algorithms get a pure function plus a JVM test for every decision boundary (see
  `ResolverRankerTest`, `StabilityClassifierTest`, `ProbeBudgetTest`, `ProbeReusePolicy` cases in
  `ProbePolicyTest`). Do not add socket code without a pure core behind it.
- Anything that samples the network must be bounded and cancellable: sample count, interval, byte and
  time caps, and it must stop when the screen leaves the foreground.
- Persian strings may use `٪` instead of `%%`; `LocalizationParityTest` normalises it before comparing
  format arguments, so a real missing `%1$s` still fails the build.

- All user-visible text lives in string resources; add English and Persian together.
- Numbers shown to the user must come from a measurement or be `—`; never fabricate values.
- New diagnostic thresholds belong in `InsightThresholds` and need a case in `InsightEngineTest`.
- New optimizer thresholds belong in `OptimizerThresholds` and need a case in
  `OptimizerEngineTest`/`PrivateDnsPlannerTest`.
- New formatting helpers in `UiText.kt` need a case in `FormattingTest`.
- Every new `R.string.*` must exist in both locales; a quick check:
  `python3 -c "import xml.etree.ElementTree as E; a={e.get('name') for e in E.parse('app/src/main/res/values/strings.xml').getroot()}; b={e.get('name') for e in E.parse('app/src/main/res/values-fa/strings.xml').getroot()}; print(a-b, b-a)"`
  (only `app_name` may differ).

## Known pitfalls

- **`Settings.ACTION_PRIVATE_DNS_SETTINGS` and `Settings.ACTION_DATA_SAVER_SETTINGS` do not exist in the
  public SDK** (verified against platform 35 `android.jar`). There is also no Private DNS intent in
  AOSP's Settings manifest, so the app opens Network & internet and gives the steps. Data Saver is tried
  by string (`android.settings.DATA_SAVER_SETTINGS`, present in AOSP's manifest) with documented
  fallbacks. Always keep the `ActivityNotFoundException` fallback chain.
- `private_dns_mode` / `private_dns_specifier` are AOSP settings keys, not public constants; read them
  with `Settings.Global.getString(..., "key")` and degrade to `PrivateDnsMode.UNKNOWN` on any exception.
- `SignalStrength.getCellSignalStrengths()` is API 29+; `TelephonyCallback` is API 31+; guard with
  `Build.VERSION.SDK_INT` and keep 26–28 fallbacks compiling.
- Compose calls inside non-inline lambdas (e.g. `joinToString { stringResource(...) }`) do not compile;
  map first with an inline `map`.
- `DnsResolver.Callback` is an interface (no parentheses when constructing an object expression).
- LazyColumn only composes visible items; Robolectric UI assertions on lower cards need
  `performScrollToNode`.
- Debug builds use `applicationIdSuffix = ".debug"`, so `adb shell am start` needs
  `com.auroranet.app.debug/com.auroranet.app.MainActivity`.
- `StabilityScreen` starts sampling from `LifecycleResumeEffect`; the auto-start must pass
  `restart = false` so a rotation does not wipe the window that was already measured.
- `ResolverProbeClient` does blocking socket IO, so it is bounded by socket timeouts rather than
  `withTimeout`; do not wrap it in `withTimeoutOrNull` and expect the socket to stop.
- Do not launch `MainActivity` under Robolectric: `AuroraBackground` runs an infinite animation that
  keeps the paused looper busy forever. Compose individual screens instead (see `StartupSmokeTest`).
- `SmartDnsVpnService` must call `startForeground` before doing tunnel work and must declare
  `android:foregroundServiceType="systemExempted"` plus `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` on API
  34+. It is one service, non-exported, protected by `BIND_VPN_SERVICE`. Do not add another.
- Lint's `ForegroundServicePermission` check only knows the exact-alarm criterion for `systemExempted`.
  Android also allows VPN apps, so the manifest keeps a scoped `tools:ignore` with an XML comment.
  Do not "fix" it by adding `SCHEDULE_EXACT_ALARM`/`USE_EXACT_ALARM`; the app does not need them.
- The DNS-only tunnel is built with host routes for `10.111.222.1/32` and
  `fd00:1111:2222::1/128`; **never** add a default route, `addDisallowedApplication` tricks, or route
  other traffic. `SmartDnsEligibility` blocks Connect when another VPN is present.
- `DotResolverClient` bootstraps the resolver IP before the tunnel exists and calls `protect(socket)`
  before connecting; without that, the upstream query would loop back into the tunnel.
- Android Private DNS set to a hostname can bypass the virtual resolver over its own DoT path. The UI
  documents this and never writes the setting.

## Verification before committing

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | grep -E "package:|uses-permission"
aapt2 dump xmltree --file AndroidManifest.xml app/build/outputs/apk/debug/app-debug.apk | grep -i service
grep -rn "Settings.Global.put\|startActivityForResult" app/src/main || echo "clean"
```

The service command must print exactly one service, `SmartDnsVpnService` (DNS-only, non-exported,
`BIND_VPN_SERVICE`, `systemExempted`). The `Settings.Global.put` grep must print nothing: the app reads
settings and opens screens, it never writes them. Use
`grep -rn "VpnService" app/src/main` to confirm the only implementation is that file; any other hit is a
review failure.

Probe cost accounting lives in `ProbeBudget`/`ProbeUsageRepository`; if you add a new probe path, feed
its measured bytes into `locator.probeUsage.record(...)` or document why Android exposes no such count.
The health pass reuses `LatencyProbe`/`DnsBenchmark`, which expose no byte count; that bounded pass is
documented as not added. Smart DNS forwarded DNS is user traffic, not a probe, and is never counted.
