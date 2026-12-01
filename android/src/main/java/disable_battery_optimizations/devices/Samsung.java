package disable_battery_optimizations.devices;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;

import java.util.Arrays;

import disable_battery_optimizations.models.BatteryGuide;
import disable_battery_optimizations.models.DeviceCapabilities;
import disable_battery_optimizations.models.OptimizationVerificationStatus;
import disable_battery_optimizations.utils.ActionsUtils;
import disable_battery_optimizations.utils.LogUtils;
import disable_battery_optimizations.utils.Manufacturer;
import disable_battery_optimizations.utils.PrefKeys;
import disable_battery_optimizations.utils.PrefUtils;

public class Samsung extends DeviceAbstract {

    @Override
    public boolean isThatRom() {
        return Build.BRAND.equalsIgnoreCase("samsung")
                || Build.MANUFACTURER.equalsIgnoreCase("samsung");
    }

    @Override
    public Manufacturer getDeviceManufacturer() {
        return Manufacturer.SAMSUNG;
    }

    @Override
    public BatteryGuide getPowerSavingGuide(Context context) {
        String appName = getAppName(context);

        if (Build.VERSION.SDK_INT >= 31) { // Android 12+ (OneUI 4+)
            return new BatteryGuide(
                    "Samsung Background Settings",
                    "Allow unrestricted background usage for accurate tracking.",
                    Arrays.asList(
                            "1. Open App Info for " + appName,
                            "2. Tap Battery",
                            "3. Select Unrestricted"
                    ),
                    0,
                    null,
                    null
            );
        }

        return new BatteryGuide(
                "Samsung Battery Optimization Settings",
                "Allow " + appName + " to run without battery optimization.",
                Arrays.asList(
                        "1. Tap 'Apps not optimised' at the top",
                        "2. Select 'All'",
                        "3. Find " + appName + " and turn the switch OFF",
                        "4. Return to the app"
                ),
                0,
                null,
                "If you are on App Info instead, open Battery -> Optimise battery usage -> All -> turn " + appName + " OFF."
        );
    }

    @Override
    public DeviceCapabilities getCapabilities(Context context) {
        return new DeviceCapabilities.Builder()
                .setSupportsDoze(true)
                .setCanVerifyDoze(true)
                .setSupportsBackgroundRestriction(true)
                .build();
    }

    @Override
    public OptimizationVerificationStatus checkBackgroundRestrictionStatus(Context context) {
        // Samsung: Use official Android API when available (most reliable signal)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) { // API 28
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                if (!am.isBackgroundRestricted()) {
                    LogUtils.d("Samsung", "✅ Background restriction check: UNRESTRICTED (system confirms)");
                    return OptimizationVerificationStatus.UNRESTRICTED;
                } else {
                    LogUtils.d("Samsung", "❌ Background restriction check: RESTRICTED (system confirms)");
                    return OptimizationVerificationStatus.RESTRICTED;
                }
            }
        }

        // Fallback: Check user preference (user manually confirmed via OneUI settings)
        if (PrefUtils.hasKey(context, PrefKeys.IS_MAN_BATTERY_OPTIMIZATION_ACCEPTED)) {
            if ((boolean) PrefUtils.getFromPrefs(context, PrefKeys.IS_MAN_BATTERY_OPTIMIZATION_ACCEPTED, false)) {
                LogUtils.d("Samsung", "✅ Background restriction check: UNRESTRICTED (user confirmed)");
                return OptimizationVerificationStatus.UNRESTRICTED;
            }
        }

        // System API couldn't determine + user hasn't confirmed yet
        LogUtils.d("Samsung", "❓ Background restriction check: UNKNOWN (requires user confirmation)");
        return OptimizationVerificationStatus.UNKNOWN;
    }

    @Override
    public Intent getActionPowerSaving(Context context) {
        if (Build.VERSION.SDK_INT >= 31) { // Android 12+ (OneUI 4+)
            return ActionsUtils.firstAvailableIntent(context, Arrays.asList(
                    ActionsUtils.openApplicationInfo(context),
                    ActionsUtils.createIntent().setAction("com.samsung.android.sm.ACTION_BATTERY"),
                    ActionsUtils.createIntent().setAction("com.samsung.android.sm.ACTION_DEVICE_MAINTENANCE")
            ));
        } else { // Pre-Android 12 (OneUI < 4)
            return ActionsUtils.firstAvailableIntent(context, Arrays.asList(
                    ActionsUtils.createIntent().setAction(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                    new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    ActionsUtils.openApplicationInfo(context)
            ));
        }
    }

    @Override
    public Intent getActionAutoStart(Context context) {
        return null;
    }

    @Override
    public Intent getActionNotification(Context context) {
        return null;
    }

    @Override
    public String getExtraDebugInformations(Context context) {
        return "Samsung Model: " + Build.MODEL + " SDK: " + Build.VERSION.SDK_INT;
    }
}