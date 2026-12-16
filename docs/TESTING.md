# Testing

## Automated tests

### JVM unit tests — `./gradlew test` (or `testDebugUnitTest`)

72 tests in the debug variant (70 shared + 2 Robolectric smoke tests), no device required. They cover the parts where a wrong number would mislead the user, plus a Robolectric startup smoke test.

| File | Covers |
| --- | --- |
| `core/metrics/StatisticsTest.kt` | median (odd/even/empty), percentile interpolation and clamping, jitter, failure rate, bit-rate conversion, latency summary with failures, all-failure summaries, DNS summary |
| `core/model/ModelMappingTest.kt` | RSRP/dBm/level quality thresholds and their boundaries, unknown/sentinel handling, `classify` precedence, snapshot quality, connection status mapping (online/limited/no internet/offline), settings clamping |
| `core/rules/InsightEngineTest.kt` | every rule family: offline, unvalidated, Wi-Fi notice, VPN/metered info, roaming, no SIM, airplane, permission-missing, weak/fair signal, latency caution vs warning, jitter, failure rate, DNS slow/failures, missing speed endpoint, low vs good throughput, stable-path positive, severity ordering |
| `core/validation/EndpointValidatorTest.kt` | HTTPS-only, empty, credentials, missing host, malformed, IPv4 octet range, IPv6 literals, host normalization, length limits |
| `data/HistoryCodecTest.kt` | JSON round trip, corrupt/blank/legacy payloads, unknown-field tolerance, probe preset resolution, DNS target parsing/dedup/cap |
| `ui/FormattingTest.kt` | decimal/percent/Mbps/kbps/byte/timestamp formatting and null handling |
| `testDebug/.../StartupSmokeTest.kt` | Robolectric: the `Application` builds its service locator, and `DashboardScreen` composes with real string resources and theme (debug source set, because the Compose test host activity is a debug-only manifest entry) |

Run a single class:

```bash
./gradlew testDebugUnitTest --tests "com.auroranet.app.core.rules.InsightEngineTest"
```

Reports: `app/build/reports/tests/testDebugUnitTest/index.html`.

### Instrumentation smoke test — `./gradlew connectedDebugAndroidTest`

`app/src/androidTest/.../AuroraUiTest.kt` renders the design-system primitives (`StatusPill`,
`GlassCard`) inside the real theme and asserts their text is displayed. It needs a device or emulator
with API 26+.

There is intentionally no test that performs real network probes: results would depend on the CI
network and would make the suite flaky. Probe logic is tested at the calculator level instead.

## Manual QA matrix

Run these on a physical phone with a SIM; each row lists the expected, honest outcome.

| Scenario | Expected |
| --- | --- |
| Fresh install, permission not granted | Dashboard works; Signal shows the rationale card; Insights shows the informational permission card |
| Grant `READ_PHONE_STATE` | Signal gauge and RSRP/RSRQ/SINR appear (values depend on radio); no crash |
| Deny permission twice | No repeated prompts; rationale card remains; tests still work |
| Airplane mode on | Dashboard "Offline"; Signal "Airplane mode"; Insights warning; no crash |
| SIM removed / no service | Signal "No SIM" or "No data"; quality shows `—`; no invented dBm |
| Dual-SIM device | Default subscription values shown; modem count displayed |
| Wi-Fi on | Dashboard shows Wi-Fi and a notice; latency test still allowed with Wi-Fi context label |
| Third-party VPN connected | VPN badge on Dashboard and in test reports; probes still run through the tunnel |
| VPN disconnected | VPN badge disappears; context label switches to "Direct" |
| Roaming | Warning insight; speed test discouraged in copy |
| Latency test with default endpoint | Median/P95/jitter/failure tiles plus per-sample bars; result saved to History |
| Latency test with custom invalid host | Inline error, nothing runs, message "That host is not valid." |
| Cancel a running latency test | Job cancels, busy state clears, no partial report is stored |
| DNS benchmark | Median/P95/failures plus resolver path label; note says system DNS is untouched |
| Speed test without consent | Run button disabled with an explanation |
| Speed test with `http://` URL | Inline "Only HTTPS is allowed." error |
| Speed test with a valid URL and 1 MB cap | Stops at the cap, reports bytes/duration/stop reason/timestamp/context |
| Clear history | Confirmation dialog, then empty state and zero records |
| Rotate device during a test | Activity recreates, ViewModel keeps running, results survive |
| Switch language to Persian | RTL layout, Persian labels, numbers still readable |

## CI

`.github/workflows/android.yml` runs on every push and pull request:

1. JDK 21 + Android SDK platform 35 / build-tools 35.0.0
2. `./gradlew testDebugUnitTest`
3. `./gradlew assembleDebug`
4. Uploads `aurora-net-debug-apk` (the APK) and the unit-test HTML report as artifacts

The workflow has no signing secrets and produces a debug-signed APK only.

## Not covered

- No screenshot tests (no emulator in the build environment used to create this project).
- No performance/battery profiling.
- No fuzzing of the JSON codec beyond the corrupt-input cases above.
