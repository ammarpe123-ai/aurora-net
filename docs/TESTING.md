# Testing

## Automated tests

### JVM unit tests — `./gradlew testDebugUnitTest`

321 tests in the debug variant, no device required. They cover the parts where a wrong number or a
wrong claim would mislead the user.

| File | Covers |
| --- | --- |
| `core/optimizer/OptimizerEngineTest.kt` | offline/airplane plans, VPN coexistence (limit + plan shape), slow DNS, DNS failures, "no meaningful gain", blocked port 853 (no hostname suggested), pinned-to-broken resolver, "turn Private DNS back to automatic", already-best provider, unvalidated network ordering, Data Saver on/off, permission offer, no-telephony path, weak-signal network-mode advice, 5G suppression, the invariant that no `AUTOMATIC` action targets a system setting, and the automatic validation action |
| `core/optimizer/PrivateDnsPlannerTest.kt` | best-validated selection, "no probe data ≠ everything blocked", the 25 % + 20 ms gain rule at its boundaries, failure-over-latency priority, switch/keep/turn-off decisions |
| `core/optimizer/OutcomeEvaluatorTest.kt` | improved/worse/no-change/unknown, noise floors for ms and failure rate, missing data, mixed verdicts, inconclusive verdicts |
| `core/optimizer/OutcomeNarrativeTest.kt` | the user-facing wording: measured improvement, no measurable improvement, regression, mixed, inconclusive — a noisy delta can never be reported as a win |
| `core/optimizer/ResolverRankerTest.kt` | repeated-probe aggregation: median/P95/handshake, success rate, timeout count, `VALIDATED`/`SLOW`/`UNSTABLE`/`HOSTNAME_MISMATCH`/`UNREACHABLE`/`NOT_MEASURED`, ranking order, "one lucky answer is not a recommendation", legacy single-shot probes |
| `core/optimizer/DnsCacheTest.kt` | hit/miss counters, TTL expiry, failures never cached, host normalisation, LRU eviction, hit rate |
| `core/optimizer/ProbePolicyTest.kt` | probe reuse only on the same network fingerprint within the TTL, never after a transport/VPN change, a forced fresh run or a backwards clock; adaptive timeout bounds and the NaN/negative paths |
| `core/optimizer/ProbeBudgetTest.kt` | unmetered bypass, allowance, "would exceed" block, zero remaining instead of a negative, day rollover, no-budget-set, accumulation and negative input |
| `core/rules/StabilityClassifierTest.kt` | collecting threshold, stable window, degraded/unstable by median, jitter and failure rate, network-change evidence, trend halves with a noise floor, empty window is never "stable" |
| `core/rules/StabilityAdvisorTest.kt` | no advice for stable/collecting windows, refresh-first on failures, DNS advice only with a validated resolver that is not in use, Data Saver only when metered and off, weak-signal advice ordering |
| `core/rules/ConnectionAdvisorTest.kt` | offline, disconnected, cellular/Wi-Fi/VPN reporting, metered/unmetered, validation, link estimate and signal "unavailable" instead of guesses, comparison only when both transports exist, data-cost disclosure, broken Private DNS before link comparison |
| `LocalizationParityTest.kt` | every key exists in both locales (`app_name` excepted), format arguments match per key, no blank string, the 2.0 features are translated |
| `core/optimizer/SettingVerifierTest.kt` | read-back of Private DNS (matching, unchanged, unreadable), automatic-mode confirmation, Data Saver state, granted/denied permission, measurement-only confirmation for radio refresh, targets with no readable value |
| `core/optimizer/RollbackCaptureTest.kt` | undo target is captured before the change and survives re-runs, a reverted setting clears the pending undo, an unreadable value is never offered as a restore target, a confirmed restore spends the plan, hostname changes are captured with their hostname |
| `core/optimizer/ResolverCatalogTest.kt` | catalog integrity (unique, scheme-free, lowercase hostnames), provider lookup normalisation, custom hostnames, probe-target de-duplication, the five required providers and their published endpoints, DoT hostnames, bootstrap-address consistency |
| `core/smartdns/ResolverSelectionTest.kt` | adaptive selection: fastest reliable, stable ties, insufficient attempts, low success rate, no evidence, manual override, manual fallback, hysteresis, cooldown, stale evidence, unhealthy switch |
| `core/smartdns/SmartDnsUpstreamTest.kt` | provider→host/bootstrap mapping, documented alias resolution, provider/host mismatch rejected, custom host resolution |
| `core/validation/HostnameMatcherTest.kt` | SAN DNS matching, wildcard single-label rules, apex and multi-label rejection, IP literal detection |
| `data/smartdns/DotResolverClientTest.kt` | `protect()` runs on a bound socket before connect, protect failure aborts, empty address list fails safely, self-test reports false |
| `core/optimizer/DnsWireQueryTest.kt` | DNS header/question encoding, trailing-dot normalisation, RFC 7858 length prefix, response validation (id, response bit, rcode, answer count, truncation) |
| `core/metrics/StatisticsTest.kt` | median, percentile, jitter, failure rate, bit rate, latency/DNS summaries |
| `core/model/ModelMappingTest.kt` | signal-quality thresholds, sentinels, connection status mapping, settings clamping |
| `core/rules/InsightEngineTest.kt` | every diagnostic rule family and severity ordering |
| `core/validation/EndpointValidatorTest.kt` | HTTPS-only, host/IP validation, normalisation, limits |
| `core/diagnostics/DiagnosticEngineTest.kt` | offline report with null values, invalidated link, drops, probe-loss threshold and sample floor, DNS cause, signal/jitter/latency ordering, no-data states, every cause's evidence |
| `core/diagnostics/CompositeScoreTest.kt` | weight renormalisation, null below two inputs/four samples, missing metric never becomes 100, grade boundaries, confidence from samples and available inputs |
| `core/diagnostics/GamingStreamingTest.kt` | gaming unknown below four samples, good/playable/poor boundaries, streaming SD/HD/FHD/UHD and below-SD, buffer risk from jitter/loss, no throughput is unknown not zero, confidence capped |
| `core/diagnostics/ConnectionDropTrackerTest.kt` | connected→disconnected counting, duplicate snapshots, backwards clock, outage duration |
| `core/diagnostics/ReportTextTest.kt` | measured values, missing values as unavailable, all limits, gaming/streaming labelled as estimates, no `null` leaks |
| `core/smartdns/DnsMessageTest.kt` | id rewrite, question end, SERVFAIL/TC replies, malformed input, TCP length framing, compression loop rejection |
| `core/smartdns/DnsPacketCodecTest.kt` | IPv4/IPv6 UDP parse, fragmented/unsupported/truncated drops, IPv4/IPv6 UDP and TCP checksums against pseudo-headers, endpoint swap, TCP data offset |
| `core/smartdns/TcpDnsRelayTest.kt` | SYN/SYN-ACK, length-prefixed DNS extraction, response segmentation and sequence numbers, duplicate resend, FIN/ACK close, unknown flow RST, flow cap, idle expiry, zero-length frame, out-of-order reset |
| `core/smartdns/SmartDnsEligibilityTest.kt` | only validated resolvers offered, measured best first, offline/other-VPN/no-resolver blockers, host-route-only tunnel plan, runtime active states |
| `data/smartdns/SmartDnsManifestTest.kt` | Robolectric: exactly one `VpnService`, non-exported, `BIND_VPN_SERVICE`, `systemExempted` foreground type |
| `data/HistoryCodecTest.kt` | JSON round trip, corrupt payloads, probe presets, DNS target parsing |
| `ui/FormattingTest.kt` | number/unit formatting and null handling |
| `testDebug/.../SettingIntentsTest.kt` | Robolectric: every settings target offers a screen whose fallback chain ends on app Settings, the permission target produces no intent, every candidate carries `FLAG_ACTIVITY_NEW_TASK` (a non-Activity context would otherwise fail and be misreported), documented public actions are first, Data Saver prefers the AOSP action, a target with no screen reports failure |
| `testDebug/.../OptimizeStringsTest.kt` | Robolectric: every `ActionReason`, `LimitNote`, `ActionStatus`, `Capability`, `AssessStep`, `MetricKind`, `OutcomeVerdict`, `OutcomeNarrative`, `ResolverVerdict`, `StabilityState`, `StabilityTrend`, `StabilitySignal`, `StabilityAdvice`, `AdvisorNote`, `AdvisorRecommendation`, `UiMessage`, `PrivateDnsMode` and resolver provider renders through the real resource pipeline — a missing format argument would otherwise crash only on the network condition that reaches that branch |
| `testDebug/.../StartupSmokeTest.kt` | Robolectric: the service locator builds; the Optimize screen composes before the first run; it renders a real plan (action card, measured values, VPN limit); the Stability screen composes a measured window; the Advisor screen composes with no measurement; the Network screen composes; Health composes with no report and with a real report; Smart DNS composes with no validated resolver |

Run a single class:

```bash
./gradlew testDebugUnitTest --tests "com.auroranet.app.core.optimizer.OptimizerEngineTest"
```

Reports: `app/build/reports/tests/testDebugUnitTest/index.html`.

### Instrumentation smoke test — `./gradlew connectedDebugAndroidTest`

`app/src/androidTest/.../AuroraUiTest.kt` renders design-system primitives inside the real theme. It
needs a device or emulator with API 26+.

### What is deliberately not automated

- No test performs real network I/O: results would depend on the CI network and make the suite flaky.
  `ResolverProbeClient`, `StabilityMonitorRunner`, `DotResolverClient` and `SmartDnsVpnService` are
  therefore not exercised end-to-end; what they feed (`ResolverRanker`, `StabilityClassifier`,
  `ProbeBudget`, `ProbeReusePolicy`, `DiagnosticEngine`, `DnsMessage`, `DnsPacketCodec`, `TcpDnsRelay`)
  is pure and fully tested. The VPN service's manifest contract is tested with Robolectric; its socket
  loop is bounded and defensive by construction and needs manual device QA.
- No test opens a real TUN device or performs a TLS handshake. The DNS packet codec validates checksums
  against both IPv4 and IPv6 pseudo-headers in pure Kotlin.
- No test asserts that a system setting changed: that would require a device plus permission to write
  settings, which the app does not have by design.

## Manual QA matrix

Run these on a physical phone with a SIM. Each row lists the expected, honest outcome.

### Optimizer

| Scenario | Expected |
| --- | --- |
| Fresh install, first launch | Optimize tab is the start screen, onboarding card explains the four steps and that Android forbids automatic changes |
| Optimize now, normal 4G | Progress steps appear; result shows DNS median, latency median, probe failures, current Private DNS, fastest working DNS |
| Slow DNS (>120 ms) with a reachable resolver | An "Encrypted DNS checked" card (automatic) plus "Use a faster Private DNS" (needs confirmation) with the measured value and the exact hostname |
| Tap "Open Android network settings" | Network & internet opens; steps name both the AOSP and MIUI paths |
| Set the suggested Private DNS hostname, return | Status becomes "Change detected"; a verification measurement runs automatically; before/after numbers and a verdict appear |
| Change nothing, return | Status stays "Change not seen yet"; nothing is claimed |
| Private DNS already set to the fastest provider | "Nothing to change" card; no Private DNS action |
| Network blocks port 853 (e.g. hotel Wi-Fi) | No Private DNS suggestion; "port 853 blocked" limit is shown |
| Private DNS set to a blocked hostname | Action to switch to a validated provider, or back to Automatic when nothing answers |
| Tap "Restore the previous setting" | The same screen opens with the captured value shown; after the change the state is verified again |
| Third-party VPN connected | VPN badge on the result card, "A VPN app is active" limit, plan still produced, VPN untouched |
| Airplane mode on | Single "Refresh the mobile connection" action with the airplane-mode reason |
| Airplane-mode refresh applied | Status reads "Confirmed by measurement only"; the verification measurement is the confirmation |
| Metered, latency ≥200 ms, Data Saver off | "Restrict background data" action; after enabling, a re-read shows "Change detected" |
| Weak signal on LTE | "Check the preferred network mode" guidance; on 5G the card is absent |
| `READ_PHONE_STATE` denied | "Allow signal reading" action; deny it → "Change not seen yet"; everything else still works |
| Device without telephony (tablet/emulator) | No permission action, no signal advice, no crash |
| No network at all | Only the connection-refresh action; DNS actions are not offered |
| Settings screen missing on a vendor ROM | Snackbar "That settings screen was not found on this device", action marked failed |
| Rotate during a measurement | ViewModel keeps running, result survives |

### Diagnostics (unchanged behaviour)

| Scenario | Expected |
| --- | --- |
| Grant `READ_PHONE_STATE` | Signal gauge and RSRP/RSRQ/SINR appear; no crash |
| Deny twice | Rationale card remains, no repeated prompts, tests still work |
| SIM removed / no service | "No SIM"/"No data"; quality shows `—` |
| Latency test, default endpoint | Median/P95/jitter/failure tiles plus per-sample bars; saved to History |
| Custom invalid host | Inline error, nothing runs |
| Cancel a running test | Job cancels, busy clears, no partial report stored |
| DNS benchmark | Median/P95/failures plus resolver path label; note says system DNS is untouched |
| Speed test without consent | Run button disabled with an explanation |
| Speed test with `http://` | Inline "Only HTTPS is allowed." |
| Speed test with a valid URL and 1 MB cap | Stops at the cap; reports bytes, duration, stop reason, timestamp, context |
| Clear history | Confirmation dialog, then empty state |
| Switch language to Persian | RTL layout, Persian labels, numbers still readable, optimizer strings translated |
| Network health with no network | Offline cause, null score `—`, no invented latency/DNS/throughput, every limit shown |
| Network health on a normal link | 8 probes + 2 lookups complete; score, components and confidence are consistent with the samples; probe loss explicitly labelled |
| Cancel network health mid-run | Job cancels, no partial report stored, button returns |
| Export a health report | Android share sheet opens with plain text; no network call and no file uploaded |
| Smart DNS with no validated resolver | Connect disabled, "Run the optimizer first" opens Optimize |
| Smart DNS automatic selection | The Automatic row is preselected; the fastest reliable provider is marked AUTO; a switch needs a clear latency margin and respects the cooldown |
| Smart DNS manual override | Selecting a provider switches to Manual, persists across restart, and stays selected even if another provider is faster |
| Smart DNS manual fallback | If the manual provider stops answering after re-measurement, selection falls back to the best measured provider with an explanation |
| Smart DNS Connect, DNS actually resolves | After Connect, the service sends one real DoT query and only then shows Connected; the device's DNS lookups use the selected provider |
| Smart DNS Connect, consent granted | Android consent dialog appears; service notification appears; DNS queries increment; non-DNS traffic still uses the normal route |
| Smart DNS Connect, consent denied | Nothing starts; explicit denial message; no VPN service in the notification shade |
| Smart DNS disconnect from screen | Service and notification disappear; status returns to Not connected |
| Smart DNS disconnect from notification | Same, without reopening the app |
| Smart DNS while another VPN is active | Connect blocked with "another VPN" explanation; the other VPN is untouched |
| Smart DNS while Android Private DNS is a hostname | App documents that Private DNS may bypass the virtual resolver; it does not write the setting |
| Cancel/revoke Smart DNS from Android settings | Service publishes REVOKED/ERROR and stops; it does not reconnect silently |
| Rotate while Smart DNS connected | Service and state survive; screen re-reads the bridge state |

## CI

`.github/workflows/android.yml` runs on every push and pull request:

1. JDK 21 + Android SDK platform 35 / build-tools 35.0.0
2. `./gradlew testDebugUnitTest`
3. `./gradlew assembleDebug`
4. Uploads `aurora-net-debug-apk` (the APK) and the unit-test HTML report as artifacts

The workflow has no signing secrets and produces a debug-signed APK only.

## Not covered

- No screenshot tests (no emulator in the build environment used to create this project).
- No physical-device run of the optimizer (including the Redmi Note 9 Pro / MIUI 12 target device).
- No performance/battery profiling.
- No fuzzing beyond the corrupt-payload and malformed-response cases above.
