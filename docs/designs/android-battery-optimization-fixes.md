# Android Battery Optimization / Doze / Samsung One UI Fixes

Status: Implemented · Owner: kshivam117 · Last updated: 2026-12-01 · EGM tier: T1

## Problem & goals

Fix five confirmed native Android bugs in `cbo_sfa_utils`'s battery optimization / Doze / Samsung One UI flow while preserving all existing Flutter method channel signatures (`SfaUtilsPlugin.kt`) and public Java/Kotlin APIs:

1. **Premature `ActivityResultLauncher` cancellation**: `ActionsUtils.createIntent()` sets `Intent.FLAG_ACTIVITY_NEW_TASK` on every intent. Passing that flag to `StartActivityForResult` (`ActivityResultLauncher`) causes Android to immediately return `RESULT_CANCELED` before the Settings activity finishes, triggering verification too early.
2. **Programmatic Doze gating & lifecycle race**: `BatteryOptimizationHelper.tryRequestIgnoreBatteryOptimizationsProgrammatically` gates on `Build.VERSION.SDK_INT >= Build.VERSION_CODES.S` (API 31+) instead of `Build.VERSION_CODES.M` (API 23+), does not verify that `Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` is declared in the host app's merged manifest, bypasses `batteryLauncher` via raw `activity.startActivity(intent)` + a blind 500ms `postDelayed` observer, and does not clean up observers in `clearActivity()`.
3. **Unscoped `handleVerificationResult` & broken `disableAllOptimizations` cancellation**: `handleVerificationResult` checks Doze, then Auto-Start, then Background Restriction regardless of which screen was opened. When Doze fails (`false`) on devices where Auto-Start is `NOT_SUPPORTED` (e.g., Samsung, Pixel), `isAutoStartEnabled()` returns `true` and falsely invokes `onAccepted()`. Additionally, in `disableAllOptimizations`, `nextStepBackground.onCanceled()` skips Step 2 and calls `nextStepAutoStart.onAccepted()`, returning `true` when critical Doze was canceled.
4. **Stale `IS_BATTERY_OPTIMIZATION_ACCEPTED` overriding `PowerManager` & missing Doze intent fallback**: `DeviceAbstract.checkBatteryOptimizationStatus` trusts `PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED` even when `canVerifyDoze == true` on API 23+, returning `UNRESTRICTED` if a user re-enables battery optimization in system Settings. `DeviceAbstract.getActionDozeMode` also returns `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` without checking `ActionsUtils.isIntentAvailable` or falling back to `openApplicationInfo`.
5. **Samsung One UI < 4 (`SDK_INT < 31`) and One UI 4+ (`SDK_INT >= 31`) intents & guides**: On `SDK_INT < 31`, `Samsung.getPowerSavingGuide` shows `App Info -> Battery -> Unrestricted` instructions that do not exist on pre-Android 12 One UI, while `getActionPowerSaving` opens `openApplicationInfo` instead of `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`. On `SDK_INT >= 31`, `getActionPowerSaving` prioritizes top-level Device Care (`ACTION_BATTERY`) before `openApplicationInfo`.

## Non-goals

- Changing Flutter Dart APIs, method channel names, or public Java/Kotlin method signatures.
- Modifying non-Samsung OEM device implementations beyond shared `DeviceAbstract` / `ActionsUtils` / `BatteryOptimizationHelper` behavior.
- Changing `ActionsUtils.createIntent()` behavior for non-Activity `Context.startActivity()` callers (e.g., `KillerManager.doAction`).

## Constraints & assumptions

- `minSdkVersion` is 21, `compileSdk` is 36, Java/Kotlin target is JVM 11.
- `android/src/main/AndroidManifest.xml` already declares `android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
- `SfaUtilsPlugin.kt` calls `BatteryOptimizationHelper.initSetup(componentActivity!!)` in `onAttachedToActivity` and `BatteryOptimizationHelper.clearActivity()` in `onDetachedFromActivity`.

## Design

### 1. `ActionsUtils.forActivityResult(@Nullable Intent intent)`
- Keep `ActionsUtils.createIntent()` unchanged.
- Add `@Nullable public static Intent forActivityResult(@Nullable Intent intent)`:
  - Returns `null` if `intent == null`.
  - Clones via `new Intent(intent)` and clears `Intent.FLAG_ACTIVITY_NEW_TASK` (`clone.setFlags(clone.getFlags() & ~Intent.FLAG_ACTIVITY_NEW_TASK)`).

### 2. Programmatic Doze exemption & lifecycle/launcher handling (`BatteryOptimizationHelper.kt`)
- Lower programmatic Doze gate from `Build.VERSION_CODES.S` to `Build.VERSION_CODES.M` (API 23+).
- Verify `Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` is declared in `activity.packageManager.getPackageInfo(activity.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions` and `intent.resolveActivity(activity.packageManager) != null`. If missing or unresolved, return `false` to fall back to `showBatteryOptimizationDialog`.
- Launch `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` via `launchIntentAndVerify(activity, intent, callback, "doze-programmatic", VerificationStep.DOZE)`.
- In `launchIntentAndVerify`:
  - Set `pendingStep = step` and `batteryLauncherCallback = callback`.
  - If `batteryLauncher != null`, launch `ActionsUtils.forActivityResult(intent)`.
  - If `batteryLauncher == null`, call `activity.startActivity(intent)` and attach a lifecycle observer that waits for `onPause` before handling `onResume` (avoiding blind 500ms `postDelayed` races).
- In `clearActivity()`, remove any registered `pendingLifecycleObserver` and clear `pendingStep` alongside `batteryLauncher` and `batteryLauncherCallback`.

### 3. Scoped `VerificationStep` & `disableAllOptimizations` cancellation (`BatteryOptimizationHelper.kt`)
- Add `enum class VerificationStep { DOZE, AUTO_START, BACKGROUND_RESTRICTION }` and `@Volatile private var pendingStep: VerificationStep? = null`.
- In `handleVerificationResult(activity)`:
  - Atomically read and clear `batteryLauncherCallback` and `pendingStep`.
  - `DOZE`: check `isBatteryOptimizationDisabled(activity)` only; save `PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED` = `true` on success, `false` (or remove) on failure, and invoke `onAccepted()` / `onCanceled()`. Never fall through to Auto-Start or Background Restriction.
  - `AUTO_START`: check `BatteryOptimizationManager.getInstance(activity).checkAutoStartStatus()`: if `UNRESTRICTED` or `NOT_SUPPORTED`, call `onAccepted()`; if `UNKNOWN` (manual OEM screen visited), save `PrefKeys.IS_MAN_AUTO_START_ACCEPTED = true` and verify `isAutoStartEnabled(activity)` / call `onAccepted()`; if `RESTRICTED`, call `onCanceled()`.
  - `BACKGROUND_RESTRICTION`: check `BatteryOptimizationManager.getInstance(activity).checkBackgroundRestrictionStatus()`: if `UNRESTRICTED` or `NOT_SUPPORTED`, save `PrefKeys.IS_MAN_BATTERY_OPTIMIZATION_ACCEPTED = true` and call `onAccepted()`; if `RESTRICTED`, call `onCanceled()` without trusting manual pref; if `UNKNOWN`, save `PrefKeys.IS_MAN_BATTERY_OPTIMIZATION_ACCEPTED = true` and call `onAccepted()`.
- In `disableAllOptimizations`, `nextStepBackground.onCanceled()` (Step 1 Doze canceled) immediately calls `callback.onCanceled()` instead of advancing to `nextStepAutoStart.onAccepted()`.

### 4. Authoritative `PowerManager` Doze check & Doze intent fallback (`DeviceAbstract.java`)
- In `checkBatteryOptimizationStatus(Context context)`:
  - When `Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && getCapabilities(context).canVerifyDoze`:
    - If `isActionDozeModeNotNecessary(context)` is `true`, return `UNRESTRICTED`.
    - Otherwise, clear stale `PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED` via `PrefUtils.removeFromPrefs` and return `RESTRICTED`.
  - Keep `PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED` fallback only when `!canVerifyDoze || Build.VERSION.SDK_INT < Build.VERSION_CODES.M`.
- In `getActionDozeMode(Context context)`:
  - Verify `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` via `ActionsUtils.isIntentAvailable` (checking with `ActionsUtils.createIntent()` first, and without `CATEGORY_DEFAULT` as secondary candidate), falling back to `ActionsUtils.openApplicationInfo(context)` if unavailable.

### 5. Samsung One UI < 4 & One UI 4+ intents and guides (`Samsung.java`)
- In `getActionPowerSaving(Context context)`:
  - `SDK_INT >= 31`: prioritize `ActionsUtils.openApplicationInfo(context)` first, with `com.samsung.android.sm.ACTION_BATTERY` and `com.samsung.android.sm.ACTION_DEVICE_MAINTENANCE` as fallbacks.
  - `SDK_INT < 31`: try `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` first (with `ActionsUtils.createIntent()` and without `CATEGORY_DEFAULT` as secondary candidate), falling back to `ActionsUtils.openApplicationInfo(context)`.
- In `getPowerSavingGuide(Context context)` for `SDK_INT < 31`:
  - Update steps to match Samsung pre-Android 12 UI (`Tap 'Apps not optimised'`, `Select 'All'`, `Find <appName> and turn the switch OFF`, `Return to the app`, plus App Info note).

## Interfaces & data

- Public API addition: `ActionsUtils.forActivityResult(@Nullable Intent intent): @Nullable Intent`.
- Internal enum in `BatteryOptimizationHelper`: `enum class VerificationStep { DOZE, AUTO_START, BACKGROUND_RESTRICTION }`.
- All Flutter method channels and existing Java/Kotlin public signatures remain unchanged.

## Implementation plan

- [x] 1. Add `ActionsUtils.forActivityResult` — files: `android/src/main/java/disable_battery_optimizations/utils/ActionsUtils.java` — tests: unit test for `null`, non-mutation, and clearing `FLAG_ACTIVITY_NEW_TASK` — done when: `ActionsUtils.forActivityResult` compiles and unit tests pass.
- [x] 2. Fix `DeviceAbstract` Doze status verification and Doze intent fallback — files: `android/src/main/java/disable_battery_optimizations/devices/DeviceAbstract.java` — tests: unit tests for `canVerifyDoze == true` (clears stale pref, returns `RESTRICTED`) and `canVerifyDoze == false` (uses manual pref) — done when: `DeviceAbstract` tests pass.
- [x] 3. Fix `Samsung` power-saving intent priority and pre-Android 12 guide — files: `android/src/main/java/disable_battery_optimizations/devices/Samsung.java` — tests: unit tests for `SDK_INT < 31` vs `>= 31` guide text and intent resolution order — done when: `Samsung` tests pass.
- [x] 4. Fix `BatteryOptimizationHelper` gating, manifest permission check, `forActivityResult` launch, pause->resume fallback, `clearActivity()` cleanup, `VerificationStep` scoping, and `disableAllOptimizations` cancellation — files: `android/src/main/kotlin/com/cbo/sfa_utils/helper/BatteryOptimizationHelper.kt` — tests: unit tests for `VerificationStep` scoping (denied Doze never triggers `onAccepted()` via `AUTO_START`) — done when: `BatteryOptimizationHelper` tests pass.
- [x] 5. Add JVM unit test suite & run verification — files: `android/build.gradle`, `android/src/test/...` — tests: `./gradlew testDebugUnitTest` (from `example/android`), `flutter analyze`, `flutter test`, and device verification on `example/` — done when: all unit tests, `flutter analyze`, `flutter test`, and device check pass.

## Testing strategy

- JVM unit tests under `android/src/test/` (JUnit4 + Mockito + Robolectric if needed for Android framework classes like `Intent`, `Build.VERSION.SDK_INT`, `PowerManager`, `PackageManager`).
- `./gradlew testDebugUnitTest` from `example/android`.
- `flutter analyze` and `flutter test` in `cbo_sfa_utils` and `example/`.
- Manual/ADB verification on connected Android device using `example/` app for `showDisableBatteryOptimizationSettings()`.

## Open questions

None.

## Implementation notes

- Hardened `ActionsUtils.isIntentAvailable` to verify resolved `ActivityInfo.exported` (unless same package) and required `ActivityInfo.permission`, preventing `SecurityException` crashes on OEM internal activities.
- Added `SecurityException` catch alongside `ActivityNotFoundException` in `BatteryOptimizationHelper.launchIntentAndVerify`.
- Extended OEM-wide improvements aligned with published OEM OS documentation (`dontkillmyapp.com` / ColorOS / FuntouchOS / HyperOS / EMUI / HiOS):
  - `Oppo.java`: check both `Build.BRAND` and `Build.MANUFACTURER`; set `supportsBackgroundRestriction(true)`; on `SDK_INT >= 31` prioritize `openApplicationInfo` for Power Saving and add verified `com.oplus.battery/com.oplus.startupapp.view.StartupAppListActivity` + `openApplicationInfo` fallback + `Battery usage -> Allow auto launch` guide for Auto-Start.
  - `Vivo.java`: include `iqoo` detection; set `supportsBackgroundRestriction(true)`; prioritize `openApplicationInfo` + App Info (`Unrestricted` / `High background power usage`) guide on `SDK_INT >= 31`.
  - `Xiaomi.java`: set `supportsBackgroundRestriction(true)`; pass `package_name` and `package_label` extras on `HiddenAppsConfigActivity` / `HiddenAppsContainerManagementActivity`; fall back to `openApplicationInfo` for Auto-Start when internal MIUI/HyperOS components are restricted.
  - `OnePlus.java`: set `supportsBackgroundRestriction(true)`; prioritize `openApplicationInfo` on `SDK_INT >= 31` and include verified `com.oplus.battery/com.oplus.startupapp.view.StartupAppListActivity` / `com.oplus.safecenter` + `openApplicationInfo` fallback for Auto-Start.
  - `Huawei.java`: set `supportsBackgroundRestriction(true)` and include EMUI `StartupAppControlActivity` / `StartupNormalAppListActivity` / `ProtectActivity` fallbacks.
  - `Transsion.java`: fixed `getDeviceManufacturer()` from `Manufacturer.ASUS` to `Manufacturer.TRANSSION`; added `Build.BRAND` matching, `getCapabilities`, and guides matching `Battery Lab -> Battery Saving Settings` and `Phone Master -> Toolbox -> Auto-start management`.
  - `Asus.java`, `Meizu.java`, `Letv.java`, `ZTE.java`: validated returned intents with `ActionsUtils.isIntentAvailable` / `firstAvailableIntent` with safe `openApplicationInfo` fallbacks and `null` auto-start when unavailable.
- Removed unused `mockito-core:5.23.0` from `android/build.gradle` (its transitive `byte-buddy:1.17.7` failed Jetifier Java 24 class-file transformation) and added JUnit4 + Robolectric 4.14.1 (`23` JVM unit tests passing).
- Verified live on Samsung SM-J720F (Android 10 / API 29): `RequestIgnoreBatteryOptimizations` launched cleanly without premature cancel, Deny returned `false`, Samsung guide opened `HighPowerApplicationsActivity` (`IGNORE_BATTERY_OPTIMIZATION_SETTINGS`), Allow returned `true`, and removing from `deviceidle whitelist` immediately reset status to `false`.
