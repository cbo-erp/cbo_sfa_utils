package com.cbo.sfa_utils.helper

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import disable_battery_optimizations.utils.PrefKeys
import disable_battery_optimizations.utils.PrefUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager

@RunWith(RobolectricTestRunner::class)
class BatteryOptimizationHelperTest {

    private lateinit var context: Context
    private lateinit var shadowPowerManager: ShadowPowerManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PrefUtils.removeFromPrefs(context, PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED)
        PrefUtils.removeFromPrefs(context, PrefKeys.IS_MAN_AUTO_START_ACCEPTED)
        PrefUtils.removeFromPrefs(context, PrefKeys.IS_MAN_BATTERY_OPTIMIZATION_ACCEPTED)

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowPowerManager = shadowOf(pm)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q])
    fun dozeStep_deniedDozeNeverAcceptsViaAutoStartOrBackgroundRestriction() {
        shadowPowerManager.setIgnoringBatteryOptimizations(context.packageName, false)

        val accepted = BatteryOptimizationHelper.verifyAndPersistStep(
            context,
            BatteryOptimizationHelper.VerificationStep.DOZE
        )

        assertFalse(accepted)
        assertEquals(
            false,
            PrefUtils.getFromPrefs(context, PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED, true)
        )
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q])
    fun dozeStep_acceptedDozePersistsTrue() {
        shadowPowerManager.setIgnoringBatteryOptimizations(context.packageName, true)

        val accepted = BatteryOptimizationHelper.verifyAndPersistStep(
            context,
            BatteryOptimizationHelper.VerificationStep.DOZE
        )

        assertTrue(accepted)
        assertEquals(
            true,
            PrefUtils.getFromPrefs(context, PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED, false)
        )
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q])
    fun nullPendingStep_returnsFalse() {
        shadowPowerManager.setIgnoringBatteryOptimizations(context.packageName, true)

        val accepted = BatteryOptimizationHelper.verifyAndPersistStep(context, null)

        assertFalse(accepted)
    }
}
