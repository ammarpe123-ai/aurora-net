# AGENTS.md

Repository notes for future agent sessions. Read this before changing code.

## What this project is

Aurora Net: a rootless, local-first **mobile-data optimizer and diagnostics** app for Android.
Kotlin + Compose, one module (`:app`), package `com.auroranet.app`. The primary screen is the optimizer
(`Optimize now`); diagnostics are secondary screens that feed it.

## Hard rules

- **Never add `VpnService`, a VPN tunnel, a proxy, or anything that competes for Android's single VPN
  slot.** The app must coexist with third-party VPNs by staying out of that slot, and must never
  disable, bypass or route around the user's VPN.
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
./gradlew :app:testDebugUnitTest                      # 235 tests
./gradlew :app:assembleDebug      # -> app/build/outputs/apk/debug/app-debug.apk
```

`local.properties` is git-ignored; CI installs the SDK itself.

## Layout

```
core/model, core/metrics, core/rules, core/validation, core/optimizer   pure Kotlin, JVM-tested
data/connectivity, data/telephony, data/diagnostics, data/optimizer, data/local   Android adapters
ui/theme, ui/components, ui/screens, ui/navigation, ui/AuroraViewModel.kt, ui/OptimizerUiState.kt,
ui/StabilityUiState.kt, ui/UiText.kt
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
- `ui/screens/StabilityScreen.kt`, `ui/screens/AdvisorScreen.kt` — the two new screens; both are in the
  dashboard, not the bottom bar.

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

## Verification before committing

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | grep -E "package:|uses-permission"
aapt2 dump xmltree --file AndroidManifest.xml app/build/outputs/apk/debug/app-debug.apk | grep -i service
grep -rn "Settings.Global.put\|VpnService\|startActivityForResult" app/src/main || echo "clean"
```

The service command must print nothing. The `Settings.Global.put` grep must print nothing either: the
app reads settings and opens screens, it never writes them.

Probe cost accounting lives in `ProbeBudget`/`ProbeUsageRepository`; if you add a new probe path, feed
its measured bytes into `locator.probeUsage.record(...)` or the budget silently under-counts.
