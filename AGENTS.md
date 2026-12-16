# AGENTS.md

Repository notes for future agent sessions. Read this before changing code.

## What this project is

Aurora Net: a rootless Android diagnostics app for mobile data. Kotlin + Compose, one module
(`:app`), package `com.auroranet.app`.

## Hard rules

- **Never add `VpnService`, a VPN tunnel, a proxy, or anything that competes for Android's single VPN
  slot.** The app must coexist with third-party VPNs by staying out of that slot.
- **Never claim** system DNS changes, radio/band tuning, packet-loss measurement from ICMP, or
  guaranteed speed improvements.
- No root, no privileged APIs, no location permission (cell identity stays unavailable on purpose).
- No secrets, keystores, analytics SDKs, or cleartext traffic.
- Probe traffic must stay bounded (byte + time caps) and user-initiated.

## Build and test

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64   # JDK 17+ works
export ANDROID_HOME=/opt/android-sdk                  # platform 35, build-tools 35.0.0
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug      # -> app/build/outputs/apk/debug/app-debug.apk
```

`local.properties` is git-ignored; CI installs the SDK itself.

## Layout

```
core/model, core/metrics, core/rules, core/validation   pure Kotlin, JVM-tested
data/connectivity, data/telephony, data/diagnostics, data/local   Android adapters
ui/theme, ui/components, ui/screens, ui/navigation, ui/AuroraViewModel.kt, ui/UiText.kt
res/values/strings.xml + res/values-fa/strings.xml      keep both in sync (288 keys)
```

## Conventions

- All user-visible text lives in string resources; add English and Persian together.
- Numbers shown to the user must come from a measurement or be `—`; never fabricate values.
- New thresholds belong in `InsightThresholds` and need a unit test in `InsightEngineTest`.
- New formatting helpers in `UiText.kt` need a case in `FormattingTest`.
- Every new `R.string.*` must exist in both locales; a quick check:
  `python3 -c "import xml.etree.ElementTree as E; a={e.get('name') for e in E.parse('app/src/main/res/values/strings.xml').getroot()}; b={e.get('name') for e in E.parse('app/src/main/res/values-fa/strings.xml').getroot()}; print(a-b, b-a)"`

## Known pitfalls

- `SignalStrength.getCellSignalStrengths()` is API 29+; `TelephonyCallback` is API 31+; guard with
  `Build.VERSION.SDK_INT` and keep 26–28 fallbacks compiling.
- Compose calls inside non-inline lambdas (e.g. `joinToString { stringResource(...) }`) do not compile;
  map first with an inline `map`.
- `DnsResolver.Callback` is an interface (no parentheses when constructing an object expression).
- Debug builds use `applicationIdSuffix = ".debug"`, so `adb shell am start` needs
  `com.auroranet.app.debug/com.auroranet.app.MainActivity`.
- Do not launch `MainActivity` under Robolectric: `AuroraBackground` runs an infinite animation that
  keeps the paused looper busy forever. Compose individual screens instead (see `StartupSmokeTest`).

## Verification before committing

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | grep -E "package:|uses-permission"
aapt2 dump xmltree --file AndroidManifest.xml app/build/outputs/apk/debug/app-debug.apk | grep -i service
```

The last command must print nothing.
