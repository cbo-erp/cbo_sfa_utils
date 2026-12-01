package disable_battery_optimizations.devices;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowPowerManager;

import disable_battery_optimizations.models.DeviceCapabilities;
import disable_battery_optimizations.models.OptimizationVerificationStatus;
import disable_battery_optimizations.utils.Manufacturer;
import disable_battery_optimizations.utils.PrefKeys;
import disable_battery_optimizations.utils.PrefUtils;

@RunWith(RobolectricTestRunner.class)
public class DeviceAbstractTest {

    private Context context;
    private ShadowPowerManager shadowPowerManager;
    private ShadowPackageManager shadowPackageManager;

    private static class VerifiableDevice extends DeviceAbstract {
        @Override public boolean isThatRom() { return true; }
        @Override public Manufacturer getDeviceManufacturer() { return null; }
        @Override public Intent getActionPowerSaving(Context context) { return null; }
        @Override public Intent getActionAutoStart(Context context) { return null; }
        @Override public Intent getActionNotification(Context context) { return null; }
        @Override public String getExtraDebugInformations(Context context) { return ""; }
    }

    private static class NonVerifiableDevice extends VerifiableDevice {
        @Override
        public DeviceCapabilities getCapabilities(Context context) {
            return new DeviceCapabilities.Builder()
                    .setSupportsDoze(true)
                    .setCanVerifyDoze(false)
                    .setRequiresManualConfirmation(true)
                    .build();
        }
    }

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        PrefUtils.removeFromPrefs(context, PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED);
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        shadowPowerManager = shadowOf(pm);
        shadowPackageManager = shadowOf(context.getPackageManager());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void checkBatteryOptimizationStatus_verifiableDeviceClearsStalePrefWhenRestricted() {
        PrefUtils.saveToPrefs(context, PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED, true);
        shadowPowerManager.setIgnoringBatteryOptimizations(context.getPackageName(), false);

        VerifiableDevice device = new VerifiableDevice();
        OptimizationVerificationStatus status = device.checkBatteryOptimizationStatus(context);

        assertEquals(OptimizationVerificationStatus.RESTRICTED, status);
        assertFalse(PrefUtils.hasKey(context, PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED));
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void checkBatteryOptimizationStatus_verifiableDeviceReturnsUnrestrictedWhenIgnoring() {
        shadowPowerManager.setIgnoringBatteryOptimizations(context.getPackageName(), true);

        VerifiableDevice device = new VerifiableDevice();
        OptimizationVerificationStatus status = device.checkBatteryOptimizationStatus(context);

        assertEquals(OptimizationVerificationStatus.UNRESTRICTED, status);
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void checkBatteryOptimizationStatus_nonVerifiableDeviceUsesManualPrefFallback() {
        PrefUtils.saveToPrefs(context, PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED, true);
        shadowPowerManager.setIgnoringBatteryOptimizations(context.getPackageName(), false);

        NonVerifiableDevice device = new NonVerifiableDevice();
        OptimizationVerificationStatus status = device.checkBatteryOptimizationStatus(context);

        assertEquals(OptimizationVerificationStatus.UNRESTRICTED, status);
        assertTrue(PrefUtils.hasKey(context, PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED));
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void getActionDozeMode_fallsBackToAppInfoWhenDozeSettingsUnavailable() {
        shadowPowerManager.setIgnoringBatteryOptimizations(context.getPackageName(), false);
        // No activities registered for ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
        VerifiableDevice device = new VerifiableDevice();
        Intent intent = device.getActionDozeMode(context);

        assertNotNull(intent);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.getAction());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void getActionDozeMode_returnsDozeSettingsWhenAvailable() {
        shadowPowerManager.setIgnoringBatteryOptimizations(context.getPackageName(), false);
        Intent filterIntent = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
        ResolveInfo info = new ResolveInfo();
        info.activityInfo = new ActivityInfo();
        info.activityInfo.packageName = "com.android.settings";
        info.activityInfo.name = "BatterySettings";
        info.activityInfo.exported = true;
        shadowPackageManager.addResolveInfoForIntent(filterIntent, info);

        VerifiableDevice device = new VerifiableDevice();
        Intent intent = device.getActionDozeMode(context);

        assertNotNull(intent);
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, intent.getAction());
    }
}
