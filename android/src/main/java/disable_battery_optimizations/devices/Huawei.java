package disable_battery_optimizations.devices;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Arrays;

import disable_battery_optimizations.models.BatteryGuide;
import disable_battery_optimizations.models.DeviceCapabilities;
import disable_battery_optimizations.models.OptimizationVerificationStatus;
import disable_battery_optimizations.utils.ActionsUtils;
import disable_battery_optimizations.utils.LogUtils;
import disable_battery_optimizations.utils.Manufacturer;
import disable_battery_optimizations.utils.PrefKeys;
import disable_battery_optimizations.utils.PrefUtils;

public class Huawei extends DeviceAbstract {

    private static final String HUAWEI_ACTION_POWERSAVING = "huawei.intent.action.HSM_PROTECTED_APPS";
    private static final String HUAWEI_ACTION_AUTOSTART = "huawei.intent.action.HSM_BOOTAPP_MANAGER";
    private static final String HUAWEI_ACTION_NOTIFICATION = "huawei.intent.action.NOTIFICATIONMANAGER";

    private static final String[] HUAWEI_AUTOSTART_COMPONENTS = {
            "com.huawei.systemmanager/com.huawei.systemmanager.optimize.process.ProtectActivity",
            "com.huawei.systemmanager/com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.huawei.systemmanager/com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
            "com.huawei.systemmanager/com.huawei.permissionmanager.ui.MainActivity"
    };

    @Override
    public boolean isThatRom() {
        return Build.BRAND.equalsIgnoreCase("huawei") || Build.MANUFACTURER.equalsIgnoreCase("huawei") ||
                Build.BRAND.equalsIgnoreCase("honor") || Build.MANUFACTURER.equalsIgnoreCase("honor");
    }

    @Override
    public Manufacturer getDeviceManufacturer() {
        return Manufacturer.HUAWEI;
    }

    @Override
    public DeviceCapabilities getCapabilities(Context context) {
        return new DeviceCapabilities.Builder()
                .setSupportsDoze(true)
                .setSupportsAutoStart(true)
                .setSupportsBackgroundRestriction(true)
                .setCanVerifyDoze(false)
                .setRequiresManualConfirmation(true)
                .build();
    }

    @Override
    public OptimizationVerificationStatus checkBackgroundRestrictionStatus(Context context) {
        // Step 1: Official API gives definitive answer (API 28+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                if (!am.isBackgroundRestricted()) {
                    LogUtils.d("Huawei", "✅ Background restriction check: UNRESTRICTED (system confirms)");
                    return OptimizationVerificationStatus.UNRESTRICTED;
                } else {
                    LogUtils.d("Huawei", "❌ Background restriction check: RESTRICTED (system confirms)");
                    return OptimizationVerificationStatus.RESTRICTED;
                }
            }
        }

        // Step 2: Fallback to user preference
        if (PrefUtils.hasKey(context, PrefKeys.IS_MAN_BATTERY_OPTIMIZATION_ACCEPTED)) {
            if ((boolean) PrefUtils.getFromPrefs(context, PrefKeys.IS_MAN_BATTERY_OPTIMIZATION_ACCEPTED, false)) {
                LogUtils.d("Huawei", "✅ Background restriction check: UNRESTRICTED (user confirmed)");
                return OptimizationVerificationStatus.UNRESTRICTED;
            }
        }

        // System API couldn't determine + user hasn't confirmed yet
        LogUtils.d("Huawei", "❓ Background restriction check: UNKNOWN (requires user confirmation)");
        return OptimizationVerificationStatus.UNKNOWN;
    }

    @Override
    public Intent getActionPowerSaving(Context context) {
        return ActionsUtils.firstAvailableIntent(context, Arrays.asList(
                ActionsUtils.createIntent().setAction(HUAWEI_ACTION_POWERSAVING),
                ActionsUtils.createIntent().setComponent(android.content.ComponentName.unflattenFromString(HUAWEI_AUTOSTART_COMPONENTS[2])),
                ActionsUtils.createIntent().setComponent(android.content.ComponentName.unflattenFromString(HUAWEI_AUTOSTART_COMPONENTS[1])),
                ActionsUtils.createIntent().setComponent(android.content.ComponentName.unflattenFromString(HUAWEI_AUTOSTART_COMPONENTS[0])),
                ActionsUtils.openApplicationInfo(context)
        ));
    }

    @Override
    public Intent getActionAutoStart(Context context) {
        return ActionsUtils.firstAvailableIntent(context, Arrays.asList(
                ActionsUtils.createIntent().setAction(HUAWEI_ACTION_AUTOSTART),
                ActionsUtils.createIntent().setComponent(android.content.ComponentName.unflattenFromString(HUAWEI_AUTOSTART_COMPONENTS[0])),
                ActionsUtils.createIntent().setComponent(android.content.ComponentName.unflattenFromString(HUAWEI_AUTOSTART_COMPONENTS[1])),
                ActionsUtils.createIntent().setComponent(android.content.ComponentName.unflattenFromString(HUAWEI_AUTOSTART_COMPONENTS[2])),
                ActionsUtils.createIntent().setComponent(android.content.ComponentName.unflattenFromString(HUAWEI_AUTOSTART_COMPONENTS[3]))
        ));
    }

    @Override
    public BatteryGuide getPowerSavingGuide(Context context) {
        String appName = getAppName(context);
        return new BatteryGuide(
                "Huawei Background Settings",
                "Ensure " + appName + " remains active for offline visit tracking.",
                Arrays.asList(
                        "1. Go to Battery -> App launch",
                        "2. Find '" + appName + "' and disable 'Manage automatically'",
                        "3. Enable 'Auto-launch', 'Secondary launch', and 'Run in background'"
                ),
                0,
                null,
                "Note: On EMUI 12+, also ensure 'Performance mode' is enabled if needed."
        );
    }

    @Override
    public BatteryGuide getAutoStartGuide(Context context) {
        String appName = getAppName(context);

        return new BatteryGuide(
                "Huawei Auto Start",
                "Allow the app to start automatically.",
                Arrays.asList(
                        "1. Open Phone Manager -> App launch",
                        "2. Toggle '" + appName + "' to 'Manage manually'",
                        "3. Ensure all three toggles are enabled"
                ),
                0,
                null,
                null
        );
    }

    @Override
    public Intent getActionNotification(Context context) {
        Intent intent = ActionsUtils.createIntent().setAction(HUAWEI_ACTION_NOTIFICATION);
        if (ActionsUtils.isIntentAvailable(context, intent)) {
            return intent;
        }
        return null;
    }

    @Override
    public String getExtraDebugInformations(Context context) {
        return "Huawei Model: " + Build.MODEL;
    }

}
