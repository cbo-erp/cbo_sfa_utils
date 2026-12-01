package disable_battery_optimizations.devices;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.Arrays;
import disable_battery_optimizations.models.BatteryGuide;
import disable_battery_optimizations.models.DeviceCapabilities;
import disable_battery_optimizations.utils.ActionsUtils;
import disable_battery_optimizations.utils.Manufacturer;

public class Transsion extends DeviceAbstract {

    @Override
    public boolean isThatRom() {
        String brand = Build.BRAND != null ? Build.BRAND.toLowerCase() : "";
        String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER.toLowerCase() : "";
        return manufacturer.contains("infinix") || manufacturer.contains("tecno") || manufacturer.contains("itel")
                || brand.contains("infinix") || brand.contains("tecno") || brand.contains("itel");
    }

    @Override
    public Manufacturer getDeviceManufacturer() {
        return Manufacturer.TRANSSION;
    }

    @Override
    public DeviceCapabilities getCapabilities(Context context) {
        return new DeviceCapabilities.Builder()
                .setSupportsDoze(true)
                .setSupportsAutoStart(true)
                .setSupportsBackgroundRestriction(true)
                .setCanVerifyDoze(true)
                .build();
    }

    @Override
    public BatteryGuide getPowerSavingGuide(Context context) {
        String appName = getAppName(context);
        return new BatteryGuide(
                "Infinix/Tecno Battery Settings",
                "Allow " + appName + " to run without battery restrictions.",
                Arrays.asList(
                        "1. Open Phone Master / Battery Lab -> App Power Management",
                        "2. Find '" + appName + "' and set to 'Don't optimize' / 'Unrestricted'",
                        "3. Return to the app"
                ),
                0,
                null,
                "If on App Info, tap Battery -> Unrestricted."
        );
    }

    @Override
    public BatteryGuide getAutoStartGuide(Context context) {
        String appName = getAppName(context);
        return new BatteryGuide(
                "Infinix/Tecno Auto-Start",
                "Allow " + appName + " to start automatically.",
                Arrays.asList(
                        "1. Open Phone Master -> Auto-start Management",
                        "2. Toggle '" + appName + "' to ON"
                ),
                0,
                null,
                null
        );
    }

    @Override
    public Intent getActionPowerSaving(Context context) {
        return ActionsUtils.firstAvailableIntent(context, Arrays.asList(
                ActionsUtils.createIntent().setComponent(new ComponentName("com.transsion.phonemaster", "com.transsion.phonemaster.PowerMarathonActivity")),
                ActionsUtils.createIntent().setComponent(new ComponentName("com.transsion.phonemaster", "com.cl.phonemaster.main.PowerMarathonMainActivity")),
                ActionsUtils.openApplicationInfo(context)
        ));
    }

    @Override
    public Intent getActionAutoStart(Context context) {
        return ActionsUtils.firstAvailableIntent(context, Arrays.asList(
                ActionsUtils.createIntent().setComponent(new ComponentName("com.transsion.phonemaster", "com.transsion.phonemaster.autostart.AutoStartManagementActivity")),
                ActionsUtils.createIntent().setAction("com.transsion.phonemaster.action.AUTOSTART")
        ));
    }

    @Override
    public String getExtraDebugInformations(Context context) {
        return "Transsion (Infinix/Tecno) Model: " + Build.MODEL;
    }

    @Override
    public Intent getActionNotification(Context context) { return null; }
}
