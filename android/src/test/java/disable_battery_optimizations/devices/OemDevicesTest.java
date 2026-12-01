package disable_battery_optimizations.devices;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;

import disable_battery_optimizations.models.DeviceCapabilities;
import disable_battery_optimizations.utils.Manufacturer;

@RunWith(RobolectricTestRunner.class)
public class OemDevicesTest {

    private Context context;
    private ShadowPackageManager shadowPackageManager;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        shadowPackageManager = shadowOf(context.getPackageManager());
    }

    private void registerComponent(String pkg, String cls) {
        Intent intent = new Intent();
        intent.addCategory(Intent.CATEGORY_DEFAULT);
        intent.setComponent(new ComponentName(pkg, cls));
        ResolveInfo info = new ResolveInfo();
        info.activityInfo = new ActivityInfo();
        info.activityInfo.packageName = pkg;
        info.activityInfo.name = cls;
        info.activityInfo.exported = true;
        shadowPackageManager.addResolveInfoForIntent(intent, info);
    }

    private void registerAppInfo() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.addCategory(Intent.CATEGORY_DEFAULT);
        intent.setData(Uri.fromParts("package", context.getPackageName(), null));
        ResolveInfo info = new ResolveInfo();
        info.activityInfo = new ActivityInfo();
        info.activityInfo.packageName = "com.android.settings";
        info.activityInfo.name = "AppInfoActivity";
        info.activityInfo.exported = true;
        shadowPackageManager.addResolveInfoForIntent(intent, info);
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.S)
    public void oppo_android12PlusPrioritizesAppInfoAndSupportsBgRestriction() {
        registerAppInfo();
        registerComponent("com.coloros.powermanager", "com.coloros.powermanager.fuelgaue.PowerConsumptionActivity");

        Oppo oppo = new Oppo();
        DeviceCapabilities caps = oppo.getCapabilities(context);
        assertTrue(caps.supportsBackgroundRestriction);

        Intent intent = oppo.getActionPowerSaving(context);
        assertNotNull(intent);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.getAction());

        // When Oplus internal auto-start activity is unavailable/permission-blocked, falls back to App Info
        Intent autoStart = oppo.getActionAutoStart(context);
        assertNotNull(autoStart);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, autoStart.getAction());

        String autoSteps = String.join("\n", oppo.getAutoStartGuide(context).steps);
        assertTrue(autoSteps.contains("Allow auto launch"));
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void oppo_preAndroid12UsesColorOsPowerSaveWhenAvailable() {
        registerAppInfo();
        registerComponent("com.coloros.powermanager", "com.coloros.powermanager.fuelgaue.PowerConsumptionActivity");

        Oppo oppo = new Oppo();
        Intent intent = oppo.getActionPowerSaving(context);
        assertNotNull(intent);
        assertNotNull(intent.getComponent());
        assertEquals("com.coloros.powermanager", intent.getComponent().getPackageName());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.S)
    public void vivo_android12PlusPrioritizesAppInfoAndUpdatesGuide() {
        registerAppInfo();
        registerComponent("com.vivo.abe", "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity");

        Vivo vivo = new Vivo();
        assertTrue(vivo.getCapabilities(context).supportsBackgroundRestriction);

        Intent intent = vivo.getActionPowerSaving(context);
        assertNotNull(intent);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.getAction());

        String steps = String.join("\n", vivo.getPowerSavingGuide(context).steps);
        assertTrue(steps.contains("App Info"));
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void xiaomi_attachesPackageExtrasToHiddenAppsConfigIntent() {
        registerAppInfo();
        registerComponent("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity");

        Xiaomi xiaomi = new Xiaomi();
        assertTrue(xiaomi.getCapabilities(context).supportsBackgroundRestriction);

        Intent intent = xiaomi.getActionPowerSaving(context);
        assertNotNull(intent);
        assertEquals("com.miui.powerkeeper", intent.getComponent().getPackageName());
        assertEquals(context.getPackageName(), intent.getStringExtra("package_name"));
        assertNotNull(intent.getStringExtra("package_label"));

        // Falls back to App Info for Autostart when MIUI internal component is locked down
        Intent autoStart = xiaomi.getActionAutoStart(context);
        assertNotNull(autoStart);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, autoStart.getAction());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.S)
    public void onePlus_android12PlusPrioritizesAppInfoAndSupportsOplusAutoStart() {
        registerAppInfo();
        registerComponent("com.oplus.battery", "com.oplus.startupapp.view.StartupAppListActivity");

        OnePlus onePlus = new OnePlus();
        assertTrue(onePlus.getCapabilities(context).supportsBackgroundRestriction);

        Intent powerIntent = onePlus.getActionPowerSaving(context);
        assertNotNull(powerIntent);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, powerIntent.getAction());

        Intent autoStart = onePlus.getActionAutoStart(context);
        assertNotNull(autoStart);
        assertEquals("com.oplus.battery", autoStart.getComponent().getPackageName());
        assertEquals("com.oplus.startupapp.view.StartupAppListActivity", autoStart.getComponent().getClassName());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.S)
    public void huawei_fallsBackToAppInfoWhenEmuiActivitiesUnavailable() {
        registerAppInfo();
        Huawei huawei = new Huawei();
        assertTrue(huawei.getCapabilities(context).supportsBackgroundRestriction);

        Intent intent = huawei.getActionPowerSaving(context);
        assertNotNull(intent);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.getAction());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void transsion_hasCorrectManufacturerCapabilitiesAndGuides() {
        Transsion transsion = new Transsion();
        assertEquals(Manufacturer.TRANSSION, transsion.getDeviceManufacturer());
        DeviceCapabilities caps = transsion.getCapabilities(context);
        assertTrue(caps.supportsAutoStart);
        assertTrue(caps.supportsBackgroundRestriction);
        assertNotNull(transsion.getPowerSavingGuide(context));
        assertNotNull(transsion.getAutoStartGuide(context));
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void legacyOems_returnNullAutoStartAndSafeFallbackWhenMissing() {
        registerAppInfo();

        Asus asus = new Asus();
        assertNull(asus.getActionAutoStart(context));
        assertNull(asus.getActionNotification(context));

        Meizu meizu = new Meizu();
        assertNull(meizu.getActionAutoStart(context));
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, meizu.getActionPowerSaving(context).getAction());

        Letv letv = new Letv();
        assertNull(letv.getActionAutoStart(context));
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, letv.getActionPowerSaving(context).getAction());

        ZTE zte = new ZTE();
        assertNull(zte.getActionAutoStart(context));
    }
}
