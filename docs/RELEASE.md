# Release and delivery

## Release notes — Aurora Net 3.0 (branch `aurora-net-3-intelligent-performance`)

Built on 2.0 (`aurora-net-2-real-optimization`, PR #2). No merge to `main` is implied by this branch.

**New**

- **Network health report**: one bounded pass (8 TCP/TLS probes + 2 DNS lookups) produces an ordered
  bottleneck diagnosis, a probe-loss estimate, a transparent 0–100 score (latency 30 %, jitter 20 %,
  probe loss 25 %, DNS 15 %, signal 10 %), gaming/streaming suitability estimates, notes for missing
  metrics and limits for what the platform forbids. Score is null below two measured inputs or four
  samples; missing data is `—`, never zero.
- **Smart DNS Connect**: user picks one resolver that already passed DoT validation, Android shows the
  VPN consent dialog, and a DNS-only foreground service forwards UDP/TCP DNS over TLS to it. It has no
  default route, adds only host routes for two virtual resolver addresses, and never inspects app
  traffic. Disconnect from the screen or the ongoing notification. Blocked while another VPN is active.
- **Connection-drop counter** on the Stability screen, fed only by foreground connectivity snapshots.
- **Diagnostic history/export**: local DataStore record with score, probe loss, bottleneck and
  confidence; plain-text export through Android's share sheet.
- **Dashboard entry points** for Network health and Smart DNS; no new bottom-bar tab.

**Changed**

- Smart DNS selection is persisted; it is re-checked against fresh probes before Connect.
- Health diagnostics reuse the existing latency/DNS probes and resolver ranking; no duplicate probe
  stack.
- Persian and English strings added together; `LocalizationParityTest` remains the gate.

**Explicitly not claimed / not implemented**

- No general VPN, proxy, packet capture, route manipulation, radio/MTU tuning, or ISP-throttling bypass.
- No global DNS write. Private DNS remains user-confirmed in Android Settings.
- No ICMP packet loss. The report says *probe loss* and explains the limitation.
- No third-party speed-test server, no bundled credentials, no analytics/backend.
- Smart DNS cannot coexist reliably with another VPN; Android has one VPN slot.
- Android Private DNS pinned to a hostname may bypass the virtual resolver; documented, not changed.
- No physical-device QA was performed for this build. The matrix in [TESTING.md](TESTING.md) is the
  remaining manual work.

## Release notes — Aurora Net 2.0 (branch `aurora-net-2-real-optimization`)

Measured improvements, no invented ones. Everything below is implemented and covered by the JVM suite
unless marked otherwise.

**New**

- Repeated, bounded DNS-over-TLS validation: up to three TLS sessions per candidate, hostname
  verification, success rate, timeouts, median/P95 query latency and handshake cost. Only `VALIDATED`
  providers can become a Private DNS suggestion; `SLOW`, `UNSTABLE`, `HOSTNAME_MISMATCH` and
  `UNREACHABLE` are reported with their evidence. New limit note: *provider answered only part of the
  attempts, so it will not be pinned*.
- Stability monitor screen: 20 samples, one TCP handshake every 3 s, foreground only, cancellable;
  stable/degraded/unstable with measured evidence and justified suggestions.
- Connection advisor screen: cellular/Wi-Fi/VPN, metered, validation, link estimate, signal, and
  whether a Wi-Fi/mobile comparison is possible (with the data-cost disclosure). It never switches
  networks and never touches a VPN.
- Probe data budget: daily ceiling (default 20 MB, editable, 0 = off) counted from measured probe bytes
  and enforced before a speed test starts.
- "Probe again" for a fresh resolver measurement when a run reused earlier results.

**Changed**

- Optimizer re-runs within 3 minutes on the same network fingerprint reuse the resolver probes
  (the UI says so); the latency baseline is always re-measured.
- Probe timeouts adapt to the measured round trip (1.5–6 s) instead of a fixed guess.
- Resolver hostnames are resolved through a bounded LRU cache with a TTL, so repeated passes stop
  re-resolving the same names.
- Verification wording is now explicit: measured improvement / no measurable improvement / measured
  regression / mixed result / not enough data.

**Not changed, on purpose**

- No general-purpose `VpnService`, tunnel, proxy, packet interception, socket binding or route change.
  (2.0 had no VPN at all; the 3.0 DNS-only Smart DNS service is the documented exception above.)
- No system-setting writes, no root, no privileged APIs, no new permissions.
- Encrypted DNS is still presented as a lookup-latency and reliability improvement, never as a
  throughput gain.

## Current status

- **No signing configuration is committed.** There are no keystores, no `signingConfigs`, and no
  secrets in this repository.
- The only installable artifact produced today is the **debug APK**, signed automatically with the
  standard Android debug key (`CN=Android Debug`). It is fine for personal sideloading and for
  testing; it is not suitable for distribution.
- `assembleRelease` is configured (R8 minify + resource shrinking + `proguard-rules.pro`) but produces
  an **unsigned** APK until you add your own signing config locally.

## Artifacts

| Artifact | Where | Signing |
| --- | --- | --- |
| `app-debug.apk` | CI artifact `aurora-net-debug-apk` on each successful run; locally at `app/build/outputs/apk/debug/app-debug.apk` | Android debug key |
| `app-release-unsigned.apk` | `app/build/outputs/apk/release/` after `./gradlew assembleRelease` | none |
| Unit test report | CI artifact `unit-test-report` | — |

Download the CI artifact: repository → **Actions** → latest green **Android CI** run → **Artifacts**.

## Versioning

- `versionCode = 1`, `versionName = "1.0.0"` in `app/build.gradle.kts`.
- Debug builds get `versionNameSuffix = "-debug"` and `applicationIdSuffix = ".debug"`, so a debug
  build can coexist with a future release build.
- Increment `versionCode` for every installed update; bump `versionName` for user-visible changes.

## Local build and install

```bash
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew clean testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

First launch asks for nothing and opens the **Optimize** tab. `READ_PHONE_STATE` is requested only when
you open the Signal screen, press the permission button in Settings, or accept the optimizer's explicit
"allow signal reading" action.

## Producing a signed release (optional, local only)

1. Create a keystore outside the repository, e.g. `~/keys/aurora-release.jks`.
2. Add a `signingConfigs` block in `app/build.gradle.kts` that reads the store path and passwords from
   environment variables or a local `keystore.properties` file that is **git-ignored**.
3. `./gradlew assembleRelease`, then verify:

```bash
$ANDROID_HOME/build-tools/35.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

4. Never commit the keystore, `keystore.properties`, or passwords. Never paste them into CI logs.

A CI-signed release is out of scope for this repository on purpose: it would require storing signing
secrets, which the project rules forbid.

## Release checklist

- [ ] `./gradlew testDebugUnitTest` green (321 JVM tests)
- [ ] `./gradlew assembleDebug` green and APK installs on a physical device
- [ ] Manual QA matrix in [TESTING.md](TESTING.md) executed on a SIM-equipped phone, including the
      optimizer rows (validated DNS suggestion, setting read-back, rollback, port-853-blocked network,
      VPN active)
- [ ] Manifest has exactly one service: `SmartDnsVpnService`, non-exported,
      `android:permission="android.permission.BIND_VPN_SERVICE"`,
      `android:foregroundServiceType="systemExempted"` (`aapt2 dump xmltree` on the APK)
- [ ] Permissions are only `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_PHONE_STATE`,
      `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SYSTEM_EXEMPTED`
- [ ] Smart DNS manual QA: consent granted/denied, disconnect from screen/notification, another VPN
      active, Private DNS pinned, rotate while connected, revoke from Android settings
- [ ] Strings updated in both `values/` and `values-fa/` (`LocalizationParityTest` enforces key and
      format-argument parity; `app_name` is the only untranslated key)
- [ ] The app still writes no system setting: `grep -rn "Settings.Global.put" app/src/main` prints nothing
- [ ] Version code bumped
- [ ] README limitations still accurate
