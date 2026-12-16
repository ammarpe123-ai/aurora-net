# Release and delivery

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

- [ ] `./gradlew testDebugUnitTest` green (140 JVM tests)
- [ ] `./gradlew assembleDebug` green and APK installs on a physical device
- [ ] Manual QA matrix in [TESTING.md](TESTING.md) executed on a SIM-equipped phone, including the
      optimizer rows (validated DNS suggestion, setting read-back, rollback, port-853-blocked network,
      VPN active)
- [ ] Manifest still has no `service`/`VpnService` entry (`aapt2 dump xmltree` on the APK)
- [ ] Permissions unchanged: `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_PHONE_STATE`
- [ ] Strings updated in both `values/` and `values-fa/` (391 English keys, `app_name` untranslated)
- [ ] The app still writes no system setting: `grep -rn "Settings.Global.put" app/src/main` prints nothing
- [ ] Version code bumped
- [ ] README limitations still accurate
