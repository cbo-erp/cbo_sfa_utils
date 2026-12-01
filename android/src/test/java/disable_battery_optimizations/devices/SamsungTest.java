package disable_battery_optimizations.devices;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;

import disable_battery_optimizations.models.BatteryGuide;

@RunWith(RobolectricTestRunner.class)
public class SamsungTest {

    private Context context;
    private ShadowPackageManager shadowPackageManager;
    private Samsung samsung;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        shadowPackageManager = shadowOf(context.getPackageManager());
        samsung = new Samsung();
    }

    private void registerIntentAction(String action, boolean includeDefaultCategory) {
        Intent intent = new Intent(action);
        if (includeDefaultCategory) {
            intent.addCategory(Intent.CATEGORY_DEFAULT);
        }
        ResolveInfo info = new ResolveInfo();
        info.activityInfo = new ActivityInfo();
        info.activityInfo.packageName = "com.android.settings";
        info.activityInfo.name = action + ".Activity";
        info.activityInfo.exported = true;
        shadowPackageManager.addResolveInfoForIntent(intent, info);
    }

    private void registerAppInfo() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.addCategory(Intent.CATEGORY_DEFAULT);
        intent.setData(android.net.Uri.fromParts("package", context.getPackageName(), null));
        ResolveInfo info = new ResolveInfo();
        info.activityInfo = new ActivityInfo();
        info.activityInfo.packageName = "com.android.settings";
        info.activityInfo.name = "AppInfoActivity";
        info.activityInfo.exported = true;
        shadowPackageManager.addResolveInfoForIntent(intent, info);
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void preAndroid12_guideMatchesOptimiseBatteryUsageFlow() {
        BatteryGuide guide = samsung.getPowerSavingGuide(context);
        assertNotNull(guide);
        String joined = String.join("\n", guide.steps);
        assertTrue(joined.contains("Apps not optimised"));
        assertTrue(joined.contains("All"));
        assertTrue(joined.contains("OFF"));
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.S)
    public void android12Plus_guideMatchesAppInfoUnrestrictedFlow() {
        BatteryGuide guide = samsung.getPowerSavingGuide(context);
        assertNotNull(guide);
        String joined = String.join("\n", guide.steps);
        assertTrue(joined.contains("App Info"));
        assertTrue(joined.contains("Unrestricted"));
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void preAndroid12_prioritizesIgnoreBatteryOptimizationSettingsOverAppInfo() {
        registerIntentAction(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, true);
        registerAppInfo();

        Intent intent = samsung.getActionPowerSaving(context);
        assertNotNull(intent);
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, intent.getAction());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.S)
    public void android12Plus_prioritizesAppInfoOverSamsungDeviceCare() {
        registerAppInfo();
        registerIntentAction("com.samsung.android.sm.ACTION_BATTERY", true);

        Intent intent = samsung.getActionPowerSaving(context);
        assertNotNull(intent);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.getAction());
    }
}
