# Aurora Net 3.0 — Forensic Audit Ledger

This file is the audit ledger for the `aurora-net-3-deep-audit-fixes` branch. It records what was
inspected, what was found, what was changed, and what remains. It is not a claim that every possible bug
is gone; it is a record of coverage and evidence.

## Repository under audit

| Item | Value |
| --- | --- |
| Repository | `ammarpe123-ai/aurora-net` |
| Base branch | `aurora-net-3-intelligent-performance` |
| Base HEAD (expected and verified) | `708ae6a9dab454d7e9bdf18b272ad6d06ef0c099` |
| Audit branch | `aurora-net-3-deep-audit-fixes` |
| Clone | shallow (`grafted`) |

The branch and HEAD matched the expected values and the working tree was clean before any change, so
the audit proceeded. PR #3 and its source branch are not touched by this work.

## Method

Six independent review passes over the whole tree, in this order: (1) Kotlin correctness, nullability,
coroutines, cancellation, concurrency, leaks, exceptions; (2) Android API 26–35 lifecycle, permissions,
foreground service, notifications, process death, storage, target SDK; (3) networking / optimizer /
diagnostics / DNS measurement, timeouts, cache, connectivity, IPv4/IPv6, TLS, socket lifecycle and
false metrics; (4) Smart DNS VPN / security / protocol / consent / routes / TUN parsing / UDP+TCP DNS /
checksums / DNS validation / TCP sequence-ACK-window-FIN-RST / DoT certificate, SNI, protect-before-
connect, bootstrap, backpressure, concurrency, coexistence; (5) Compose UI / navigation / state /
loading / error / empty / localization / RTL / accessibility / theming; (6) architecture, persistence,
history, export, privacy, dependencies, performance, battery.

Every production Kotlin file, all Gradle files, the manifest, the XML resources, the docs and the tests
were read. The ledger below is the evidence for that claim.

## Coverage ledger

### Production Kotlin — 71 files, all read in full

| File | Pass | Status |
| --- | --- | --- |
| `AuroraApp.kt` | 1,6 | inspected |
| `MainActivity.kt` | 2,5 | inspected |
| `core/diagnostics/CompositeScore.kt` | 1,3 | inspected |
| `core/diagnostics/ConnectionDropTracker.kt` | 1,3 | inspected |
| `core/diagnostics/DiagnosticEngine.kt` | 1,3 | inspected |
| `core/diagnostics/DiagnosticProfiles.kt` | 1,3 | inspected |
| `core/diagnostics/DiagnosticsModels.kt` | 1,3 | inspected |
| `core/diagnostics/ReportText.kt` | 1,5 | inspected |
| `core/metrics/Statistics.kt` | 1,3 | inspected |
| `core/model/AuroraSettings.kt` | 1,6 | inspected |
| `core/model/Models.kt` | 1,3 | inspected |
| `core/optimizer/DnsCache.kt` | 1,3 | inspected — **fixed** |
| `core/optimizer/DnsWireQuery.kt` | 1,3 | inspected |
| `core/optimizer/OptimizerEngine.kt` | 1,3 | inspected |
| `core/optimizer/OptimizerModels.kt` | 1,3 | inspected |
| `core/optimizer/OutcomeEvaluator.kt` | 1,3 | inspected |
| `core/optimizer/PrivateDnsPlanner.kt` | 1,3 | inspected |
| `core/optimizer/ProbeBudget.kt` | 1,3 | inspected |
| `core/optimizer/ProbePolicy.kt` | 1,3 | inspected |
| `core/optimizer/ResolverCatalog.kt` | 1,3 | inspected |
| `core/optimizer/ResolverMeasurement.kt` | 1,3 | inspected |
| `core/optimizer/RollbackPlan.kt` | 1,3 | inspected |
| `core/optimizer/SettingVerifier.kt` | 1,3 | inspected |
| `core/rules/ConnectionAdvisor.kt` | 1,3 | inspected |
| `core/rules/InsightEngine.kt` | 1,3 | inspected |
| `core/rules/StabilityAdvisor.kt` | 1,3 | inspected |
| `core/rules/StabilityClassifier.kt` | 1,3 | inspected |
| `core/smartdns/DnsMessage.kt` | 1,4 | inspected |
| `core/smartdns/DnsPacketCodec.kt` | 1,4 | inspected |
| `core/smartdns/SmartDnsModels.kt` | 1,4 | inspected |
| `core/smartdns/TcpDnsRelay.kt` | 1,4 | inspected — **fixed** |
| `core/validation/EndpointValidator.kt` | 1,3 | inspected |
| `data/connectivity/ConnectivityRepository.kt` | 2,3 | inspected |
| `data/diagnostics/DiagnosticRunner.kt` | 2,3 | inspected |
| `data/diagnostics/DnsBenchmark.kt` | 2,3 | inspected |
| `data/diagnostics/LatencyProbe.kt` | 2,3 | inspected |
| `data/diagnostics/ProbePresets.kt` | 2,3 | inspected |
| `data/diagnostics/SpeedTestRunner.kt` | 2,3 | inspected |
| `data/diagnostics/StabilityMonitorRunner.kt` | 2,3 | inspected |
| `data/local/HistoryCodec.kt` | 1,6 | inspected |
| `data/local/Stores.kt` | 2,6 | inspected |
| `data/optimizer/NetworkAssessor.kt` | 1,3 | inspected |
| `data/optimizer/ResolverProbeClient.kt` | 1,3 | inspected |
| `data/optimizer/SettingIntents.kt` | 2,5 | inspected |
| `data/optimizer/SystemNetworkSettings.kt` | 2,3 | inspected |
| `data/smartdns/DotResolverClient.kt` | 1,3,4 | inspected — **fixed** |
| `data/smartdns/SmartDnsBridge.kt` | 1,4 | inspected |
| `data/smartdns/SmartDnsController.kt` | 2,4 | inspected |
| `data/smartdns/SmartDnsVpnService.kt` | 1,2,4 | inspected |
| `data/telephony/SignalRepository.kt` | 2,3 | inspected |
| `ui/AuroraViewModel.kt` | 1,5 | inspected |
| `ui/DiagnosticsUiState.kt` | 5 | inspected |
| `ui/OptimizerUiState.kt` | 5 | inspected |
| `ui/SmartDnsUiState.kt` | 5 | inspected |
| `ui/StabilityUiState.kt` | 5 | inspected |
| `ui/UiText.kt` | 5 | inspected |
| `ui/components/Components.kt` | 5 | inspected |
| `ui/navigation/AuroraRoot.kt` | 5 | inspected |
| `ui/screens/AdvisorScreen.kt` | 5 | inspected |
| `ui/screens/DashboardScreen.kt` | 5 | inspected |
| `ui/screens/DiagnosticsScreen.kt` | 5 | inspected |
| `ui/screens/HealthScreen.kt` | 5 | inspected |
| `ui/screens/HistoryScreen.kt` | 5 | inspected |
| `ui/screens/InsightsScreen.kt` | 5 | inspected |
| `ui/screens/OptimizeScreen.kt` | 5 | inspected |
| `ui/screens/SettingsScreen.kt` | 5 | inspected |
| `ui/screens/SignalScreen.kt` | 5 | inspected |
| `ui/screens/SmartDnsScreen.kt` | 5 | inspected |
| `ui/screens/SpeedTestScreen.kt` | 5 | inspected |
| `ui/screens/StabilityScreen.kt` | 5 | inspected |
| `ui/theme/Theme.kt` | 5 | inspected |

### Build, manifest, resources, docs — all read

`build.gradle.kts` (root), `settings.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`,
`app/build.gradle.kts`, `app/proguard-rules.pro`, `gradle/wrapper/gradle-wrapper.properties`,
`app/src/main/AndroidManifest.xml`, `res/xml/network_security_config.xml`,
`res/xml/data_extraction_rules.xml`, `res/values/strings.xml`, `res/values-fa/strings.xml`,
`res/values/themes.xml`, `res/values-night/themes.xml`, `res/values/colors.xml`,
`res/values-night/colors.xml`, drawables and mipmap, `README.md`, `AGENTS.md`,
`docs/ARCHITECTURE.md`, `docs/ANDROID_LIMITATIONS.md`, `docs/TESTING.md`, `docs/RELEASE.md`,
`.github/workflows/android.yml`.

### Tests — 35 JVM test files + 1 instrumentation file

Read in full: `DnsCacheTest`, `DnsMessageTest`, `DnsPacketCodecTest`, `TcpDnsRelayTest`,
`SmartDnsEligibilityTest`, `SmartDnsManifestTest`, `ProbePolicyTest` (case list), `LocalizationParityTest`
(parity re-checked independently). The remaining test files were exercised by running the whole suite;
the suite is the evidence of their behaviour. New tests were added (see below); none were deleted or
weakened.

## Findings

Severity is Critical/High/Medium/Low. "Confirmed" means provable from the code and reproduced by a
test or by construction; "Suspected" means the code path exists but reachability depends on the device
or peer and was not reproduced here.

### F1 — DnsCache is not thread-safe — Medium — Confirmed — FIXED

- Path: `core/optimizer/DnsCache.kt` (`get`, `put`, `evictLeastRecentlyUsed`, counters).
- Root cause: a plain `LinkedHashMap` plus non-atomic `Int` counters with no synchronisation, while the
  resolver probe resolves several candidates concurrently on `Dispatchers.IO`
  (`data/optimizer/ResolverProbeClient.kt` `resolve()` called from
  `data/optimizer/NetworkAssessor.kt` `probeResolvers` `async`, capped at
  `ResolverThresholds.MAX_CONCURRENT_PROBES = 3`).
- Trigger: run "Optimize now" with more than one resolver candidate on a device — the normal case.
- Impact: `ConcurrentModificationException` or map corruption mid-pass; the exception propagates out of
  `awaitAll` and the optimizer reports a generic failure intermittently.
- Fix: every access is now guarded by a private monitor; `stats()` returns a coherent snapshot.
- Test: `core/optimizer/DnsCacheConcurrencyTest` (8 threads × 2000 ops, plus a cross-thread visibility
  case).

### F2 — DotResolverClient socket field is not volatile — Low — Confirmed — FIXED

- Path: `data/smartdns/DotResolverClient.kt` field `socket`.
- Root cause: `socket` is written under the coroutine `Mutex` on the IO dispatcher but cleared from
  `close()`/`shutdown()` on another thread with no happens-before edge.
- Trigger: Disconnect, revoke, or a network teardown while a DoT query is in flight.
- Impact: the teardown thread may not observe (and close) the live socket promptly; bounded by the
  service teardown, so a leak of at most one socket until the service stops.
- Fix: `@Volatile private var socket`.
- Test: cross-thread teardown is a device/lifecycle behaviour; not unit-tested (documented).

### F3 — DNS-over-TCP relay writes the answer after its FIN when the client half-closes — Medium — Confirmed (protocol); reachability client-dependent — FIXED

- Path: `core/smartdns/TcpDnsRelay.kt` (`handle` FIN branch and `onResponse`).
- Root cause: the relay sent its FIN in the same `handle()` call that extracted a query, so a client that
  did `write(query); shutdown(SHUT_WR); read()` received the answer at a sequence number beyond the FIN.
- Trigger: a DNS-over-TCP client that half-closes before reading. Android's own resolver reads before it
  closes, so the normal path was already correct; this is the reason the issue is graded Medium, not High.
- Impact: a peer stack may discard the answer, so TCP DNS fallback would fail for such clients.
- Fix: track outstanding queries per flow and defer the FIN until the last answer has been written; the
  FIN now follows the data it acknowledges. A FIN with nothing outstanding is still sent immediately.
- Tests: `TcpDnsRelayTest` — three new cases (half-close with data+FIN, separate FIN while pending, and
  the immediate-FIN regression guard). The existing FIN/ACK, duplicate, and segmentation cases still pass.

### F4 — TCP flow identity has no connection generation — Low — Suspected — DOCUMENTED

- Path: `core/smartdns/TcpDnsRelay.kt` `TcpFlowKey` and `onResponse`.
- Root cause: flows are keyed by `(version, clientAddress, clientPort)`. If a client closes a connection
  and a new one reuses the same ephemeral port within the idle window, a late `onResponse` from the old
  connection could write to the new flow.
- Impact: the new client would receive a response with a mismatched DNS ID and discard it; it would retry.
- Status: not fixed. A correct fix needs a per-connection nonce/generation, which is more invasive than
  the rest of the relay. Documented as a known limitation.

### F5 — Optimizer baseline probe bytes are not counted against the daily budget — Info — By design

`LatencyProbe` and `DnsBenchmark` expose no byte count, so the baseline DNS/latency bytes are not added
to `ProbeUsage`; only the resolver probe bytes (`bytesTransferred`) are. This matches the documented
policy in `AGENTS.md` ("the health pass reuses LatencyProbe/DnsBenchmark, which expose no byte count;
that bounded pass is documented as not added"). Not a defect.

### Verified non-findings (checked, correct)

- The three `!!` uses (`DiagnosticEngine`, `ConnectionAdvisor`, `TcpDnsRelay`) are all guarded by an
  immediate null check; no NPE path.
- `Statistics.percentile` handles empty and single-element inputs; `CompositeScore` returns a null score
  below the evidence floor and renormalises weights; missing metrics never score as zero.
- `DnsPacketCodec` drops IPv4 fragments, IPv6 extension headers and non-UDP/TCP protocols; UDP and TCP
  checksums (including the odd-length trailing byte and the IPv4/IPv6 pseudo-header difference) are
  correct; UDP responses are capped at 1400 bytes with a TC=1 fallback so they fit the tunnel MTU.
- `DotResolverClient` protects every upstream socket before connect, verifies SNI + hostname, restores
  the client query ID, and serialises queries on one session.
- `SmartDnsVpnService` adds only `/32` and `/128` host routes for the two virtual resolvers, has no
  default route, starts foreground before tunnel work, blocks when another VPN is present, publishes
  REVOKED/ERROR and stops on `onRevoke`, and never writes a system setting.
- The UI shows `—` for every unavailable number; there is no fabricated value, no speed guarantee, and no
  ICMP/packet-loss claim.
- Localization parity holds: the only key present in English but not Persian is `app_name`.

## Changes made

1. `core/optimizer/DnsCache.kt` — monitor-guarded access (F1).
2. `data/smartdns/DotResolverClient.kt` — `@Volatile` socket (F2).
3. `core/smartdns/TcpDnsRelay.kt` — deferred FIN until outstanding queries are answered (F3).

## Tests added (additive; none removed or weakened)

- `core/optimizer/DnsCacheConcurrencyTest` — 2 cases.
- `core/smartdns/DnsPacketCodecAdversarialTest` — 11 cases (IPv4 options, bad lengths, IPv6 extension
  header, empty payload, oversize refusal, odd-length checksum, non-IP nibble, buffer overrun).
- `core/smartdns/DnsMessageAdversarialTest` — 7 cases (question-count cap, long label, overrun label,
  framing bounds, framed-length bounds, id/response at the header boundary, malformed question).
- `core/smartdns/TcpDnsRelayTest` — 3 cases (deferred FIN scenarios).

Baseline suite was 321 tests; after these changes it is 344 tests, all green.

## Unresolved risks / device-only unknowns

- F4 (flow generation) is documented, not fixed.
- Foreground-service start/stop races, `onRevoke` timing, VPN-slot coexistence, DoT against real
  resolvers, TUN delivery of large responses, and process death with the tunnel up are all exercised only
  by code review here. No physical-device QA was performed.
- `startForegroundService` + an early `stopSelf()` path (only reachable if notification construction
  throws) is theoretically an Android foreground-start violation; not reproduced and not changed.

## Verification results

Exact commands run on the final tree, in order, and their results:

| Command | Result |
| --- | --- |
| `./gradlew clean` | BUILD SUCCESSFUL (`CLEAN_EXIT=0`) |
| `./gradlew :app:testDebugUnitTest --rerun-tasks` | BUILD SUCCESSFUL (`TEST_EXIT=0`): 40 test-result files, **344 tests, 0 failures, 0 errors, 0 skipped** |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL (`ASSEMBLE_EXIT=0`), debug APK produced |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL (`LINT_EXIT=0`): **0 errors, 58 warnings** (all pre-existing categories: `GradleDependency`, `UnusedResources`, `PluralsCandidate`, `AndroidGradlePluginVersion`, `ObsoleteSdkInt`, `InlinedApi`, `RedundantLabel`, `MonochromeLauncherIcon`; none in a changed file) |

APK (debug):

- Path: `app/build/outputs/apk/debug/app-debug.apk`
- Size: 17,863,372 bytes
- applicationId: `com.auroranet.app.debug`
- versionName/versionCode: `1.0.0-debug` / `1`
- compileSdk/targetSdk: 35 / 35, minSdk 26
- SHA-256: `95c58668fa5adac92a063653768f0c1fe7734bad7d363dca9c3882017e2b43a9`
  (identical across two independent builds — reproducible)
- Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_PHONE_STATE`, `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_SYSTEM_EXEMPTED`, plus the library-injected
  `com.auroranet.app.debug.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (AndroidX `RECEIVER_NOT_EXPORTED`).
- Components: exactly **one** `service` (`SmartDnsVpnService`, `exported=false`,
  `BIND_VPN_SERVICE`, `foregroundServiceType=systemExempted`), one library `provider`
  (`androidx.startup.InitializationProvider`) and one library `receiver`
  (`androidx.profileinstaller.ProfileInstallReceiver`).
- `allowBackup=false`, `fullBackupContent=false`, `usesCleartextTraffic=false`,
  `networkSecurityConfig` set to a cleartext-denying config.

Dependency report (`:app:dependencies --configuration debugRuntimeClasspath`): 118 unique modules, all
standard AndroidX / KotlinX / JUnit / Robolectric; no `SNAPSHOT` or dynamic versions; no analytics, ad,
or tracker SDKs.

Forbidden-API sweep on the final tree:

- No `Settings.Global.put`/`putString`/`putInt` write; `WRITE_SECURE_SETTINGS` appears only in two doc
  comments.
- No `startActivityForResult`.
- Exactly one `VpnService` implementation.
- `addRoute` calls are only `/32` and `/128` host routes; no default route, no
  `addDisallowedApplication`, no `allowFamily`.
- No reflection, `Runtime.exec`, or `su`.
- No cleartext `http://` request (the only `http://` string is `normalizeHost` stripping a scheme).

`git diff --check` is clean (no whitespace errors).
