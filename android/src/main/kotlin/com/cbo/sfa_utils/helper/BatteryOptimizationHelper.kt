package com.cbo.sfa_utils.helper

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import disable_battery_optimizations.managers.BatteryOptimizationManager
import disable_battery_optimizations.managers.KillerManager
import disable_battery_optimizations.models.OptimizationVerificationStatus
import disable_battery_optimizations.utils.ActionsUtils
import disable_battery_optimizations.utils.BatteryOptimizationUtil
import disable_battery_optimizations.utils.LogUtils
import disable_battery_optimizations.utils.PrefKeys
import disable_battery_optimizations.utils.PrefUtils
import java.lang.ref.WeakReference

/**
 * Modernized BatteryOptimizationHelper.
 * Displays interactive text-based guides in the native flow to replace outdated images.
 * 
 * IMPORTANT: Must call initSetup() once during activity initialization for proper
 * ActivityResult handling. If not called, falls back to lifecycle observer method.
 */
object BatteryOptimizationHelper {

    enum class VerificationStep {
        DOZE,
        AUTO_START,
        BACKGROUND_RESTRICTION
    }

    private var batteryLauncher: ActivityResultLauncher<Intent?>? = null
    private var batteryLauncherCallback: BatteryOptimizationUtil.OnOptimizationActionCallback? = null
    @Volatile
    private var pendingStep: VerificationStep? = null
    @Volatile
    private var pendingLifecycleObserver: DefaultLifecycleObserver? = null
    @Volatile
    private var pendingLifecycleOwner: WeakReference<ComponentActivity>? = null

    fun initSetup(activity: ComponentActivity) {
        try {
            batteryLauncher = activity.registerForActivityResult(StartActivityForResult()) {
                handleVerificationResult(activity)
            }
            LogUtils.i("BatteryOptHelper", "✅ ActivityResult launcher initialized")
        } catch (e: Exception) {
            LogUtils.e("BatteryOptHelper", "Failed to initialize ActivityResult launcher: ${e.message}")
            e.printStackTrace()
        }
    }

    fun clearActivity() {
        removePendingLifecycleObserver()
        batteryLauncher = null
        batteryLauncherCallback = null
        pendingStep = null
        LogUtils.i("BatteryOptHelper", "Activity cleared")
    }

    private fun removePendingLifecycleObserver() {
        val observer = pendingLifecycleObserver
        val owner = pendingLifecycleOwner?.get()
        pendingLifecycleObserver = null
        pendingLifecycleOwner = null
        if (observer != null && owner != null) {
            owner.lifecycle.removeObserver(observer)
        }
    }

    // --- Check APIs ---

    /**
     * Battery optimization (Doze) is the MOST CRITICAL setting.
     * Must be explicitly disabled for background work.
     * Only skip if VERIFIED (actually disabled) or USER_CONFIRMED (manual device, user visited settings).
     * If NOT_SUPPORTED on pre-Android 6, that's OK (no Doze mode).
     *
     * Delegates to BatteryOptimizationManager which handles both OEM-specific and stock Android paths.
     */
    fun isBatteryOptimizationDisabled(context: Context): Boolean {
        return BatteryOptimizationManager.getInstance(context).isBatteryOptimizationDisabled()
    }

    /**
     * Auto-start is MEDIUM priority (app survives device reboot).
     * If NOT_SUPPORTED on this device, that's OK (auto-start is default behavior).
     * Only skip if VERIFIED, USER_CONFIRMED, or NOT_SUPPORTED.
     */
    fun isAutoStartEnabled(context: Context): Boolean {
        val manager = BatteryOptimizationManager.getInstance(context)
        val status = manager.currentDevice?.checkAutoStartStatus(context)
                ?: return true
        // If not supported, assume enabled by default (Android default behavior)
        return status.isAutoStartEnabled()
    }

    /**
     * Background restriction is LOW priority (helps with foreground execution).
     * If NOT_SUPPORTED, that's OK (uses standard Android behavior).
     * Only skip if VERIFIED, USER_CONFIRMED, or NOT_SUPPORTED.
     */
    fun isManBatteryOptimizationDisabled(context: Context): Boolean {
        val manager = BatteryOptimizationManager.getInstance(context)
        val status = manager.checkBackgroundRestrictionStatus()
        // If not supported, assume unrestricted by default
        return status.isBackgroundRestrictionDisabled()
    }

    // --- Action APIs (Displaying Interactive Text Guides) ---

    fun showDisableBatteryOptimization(
        activity: ComponentActivity,
        callback: BatteryOptimizationUtil.OnOptimizationActionCallback
    ) {
        if (isBatteryOptimizationDisabled(activity)) {
            LogUtils.i("BatteryOptHelper", "✅ Battery optimization already disabled, skipping dialog")
            callback.onAccepted()
            return
        }

        // Step 1: Try programmatic Doze exemption first (Android 6.0+ / API 23+)
        if (tryRequestIgnoreBatteryOptimizationsProgrammatically(activity, callback)) {
            LogUtils.i("BatteryOptHelper", "✅ Battery optimization exemption requested programmatically")
            return
        }

        // Step 2: Programmatic not available, fall back to manual dialog
        LogUtils.i("BatteryOptHelper", "Programmatic approach not available, falling back to manual dialog")
        showBatteryOptimizationDialog(activity, callback)
    }

    private fun hasRequestIgnoreBatteryOptimizationsPermission(context: Context): Boolean {
        return try {
            val pm = context.packageManager
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            }
            packageInfo.requestedPermissions?.contains(
                Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
            ) == true
        } catch (e: Exception) {
            LogUtils.e("BatteryOptHelper", "Failed to check REQUEST_IGNORE_BATTERY_OPTIMIZATIONS permission: ${e.message}")
            false
        }
    }

    private fun tryRequestIgnoreBatteryOptimizationsProgrammatically(
        activity: ComponentActivity,
        callback: BatteryOptimizationUtil.OnOptimizationActionCallback
    ): Boolean {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                hasRequestIgnoreBatteryOptimizationsPermission(activity)
            ) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${activity.packageName}")
                }
                if (intent.resolveActivity(activity.packageManager) != null) {
                    LogUtils.i("BatteryOptHelper", "🚀 Requesting battery optimization exemption programmatically (API ${Build.VERSION.SDK_INT})")
                    launchIntentAndVerify(
                        activity,
                        intent,
                        callback,
                        "doze-programmatic",
                        VerificationStep.DOZE
                    )
                    return true
                }
            }
        } catch (e: Exception) {
            LogUtils.e("BatteryOptHelper", "Failed to request battery optimization exemption: ${e.message}")
        }
        return false
    }

    private fun launchIntentAndVerify(
        activity: ComponentActivity,
        intent: Intent?,
        callback: BatteryOptimizationUtil.OnOptimizationActionCallback,
        intentName: String,
        step: VerificationStep
    ) {
        if (intent == null) {
            LogUtils.i("BatteryOptHelper", "$intentName intent is null, calling onCanceled")
            callback.onCanceled()
            return
        }

        pendingStep = step
        batteryLauncherCallback = callback
        try {
            val launcher = batteryLauncher
            if (launcher != null) {
                LogUtils.i("BatteryOptHelper", "🚀 Launching $intentName via ActivityResult")
                launcher.launch(ActionsUtils.forActivityResult(intent))
            } else {
                LogUtils.i("BatteryOptHelper", "🚀 Launching $intentName via startActivity (fallback)")
                attachLifecycleObserver(activity)
                activity.startActivity(intent)
            }
        } catch (e: ActivityNotFoundException) {
            LogUtils.e("BatteryOptHelper", "Activity not found for $intentName: ${e.message}")
            removePendingLifecycleObserver()
            pendingStep = null
            batteryLauncherCallback = null
            callback.onCanceled()
        } catch (e: SecurityException) {
            LogUtils.e("BatteryOptHelper", "Permission denied launching $intentName: ${e.message}")
            removePendingLifecycleObserver()
            pendingStep = null
            batteryLauncherCallback = null
            callback.onCanceled()
        }
    }

    private fun showBatteryOptimizationDialog(
        activity: ComponentActivity,
        callback: BatteryOptimizationUtil.OnOptimizationActionCallback
    ) {
        if (batteryLauncher == null) {
            LogUtils.i("BatteryOptHelper", "initSetup() was not called, using lifecycle observer fallback")
        }

        // Display the native text-based guide dialog before opening settings
        BatteryOptimizationUtil.showBatteryOptimizationDialog(
            activity,
            KillerManager.Actions.ACTION_POWERSAVING,
            "Battery Optimization Guide",
            object : BatteryOptimizationUtil.OnOptimizationActionCallback {
                override fun onAccepted() {
                    val intent = BatteryOptimizationManager.getInstance(activity).dozeIntent
                            ?: BatteryOptimizationUtil.getAppSettingsIntent(activity)
                    launchIntentAndVerify(activity, intent, callback, "doze", VerificationStep.DOZE)
                }
                override fun onCanceled() = callback.onCanceled()
            }
        )
    }

    fun showEnableAutoStart(
        activity: ComponentActivity,
        callback: BatteryOptimizationUtil.OnOptimizationActionCallback
    ) {
        val manager = BatteryOptimizationManager.getInstance(activity)
        if (manager.autoStartIntent == null) {
            LogUtils.i("BatteryOptHelper", "✅ Auto-start not supported on this device, skipping")
            callback.onAccepted()
            return
        }

        BatteryOptimizationUtil.showBatteryOptimizationDialog(
            activity,
            KillerManager.Actions.ACTION_AUTOSTART,
            "Auto Start Guide",
            object : BatteryOptimizationUtil.OnOptimizationActionCallback {
                override fun onAccepted() {
                    launchIntentAndVerify(activity, manager.autoStartIntent, callback, "auto-start", VerificationStep.AUTO_START)
                }
                override fun onCanceled() = callback.onCanceled()
            }
        )
    }

    fun showDisableManBatteryOptimization(
        activity: ComponentActivity,
        callback: BatteryOptimizationUtil.OnOptimizationActionCallback
    ) {
        val manager = BatteryOptimizationManager.getInstance(activity)
        if (manager.backgroundRestrictionIntent == null) {
            LogUtils.i("BatteryOptHelper", "✅ Background restriction not supported on this device, skipping")
            callback.onAccepted()
            return
        }

        BatteryOptimizationUtil.showBatteryOptimizationDialog(
            activity,
            KillerManager.Actions.ACTION_POWERSAVING,
            "Background Performance Guide",
            object : BatteryOptimizationUtil.OnOptimizationActionCallback {
                override fun onAccepted() {
                    launchIntentAndVerify(
                        activity,
                        manager.backgroundRestrictionIntent,
                        callback,
                        "background-restriction",
                        VerificationStep.BACKGROUND_RESTRICTION
                    )
                }
                override fun onCanceled() = callback.onCanceled()
            }
        )
    }

    fun disableAllOptimizations(
        activity: ComponentActivity,
        callback: BatteryOptimizationUtil.OnOptimizationActionCallback
    ) {
        LogUtils.i("BatteryOptHelper", "Starting comprehensive optimization disable flow (PRIORITY: Doze → Background → AutoStart)")

        // Step 3: Auto-start (lowest priority - app survives reboot)
        val nextStepAutoStart = object : BatteryOptimizationUtil.OnOptimizationActionCallback {
            override fun onAccepted() {
                if (!isAutoStartEnabled(activity)) {
                    LogUtils.i("BatteryOptHelper", "→ Step 3: Moving to auto-start configuration")
                    showEnableAutoStart(activity, callback)
                } else {
                    LogUtils.i("BatteryOptHelper", "✅ Step 3: Auto-start already configured")
                    callback.onAccepted()
                }
            }
            override fun onCanceled() {
                LogUtils.i("BatteryOptHelper", "→ Step 3: User skipped auto-start, still attempting final callback")
                callback.onCanceled()
            }
        }

        // Step 2: Background restriction (medium priority - prevents background kills)
        val nextStepBackground = object : BatteryOptimizationUtil.OnOptimizationActionCallback {
            override fun onAccepted() {
                if (!isManBatteryOptimizationDisabled(activity)) {
                    LogUtils.i("BatteryOptHelper", "→ Step 2: Moving to background restriction configuration")
                    showDisableManBatteryOptimization(activity, nextStepAutoStart)
                } else {
                    LogUtils.i("BatteryOptHelper", "✅ Step 2: Background restriction already configured")
                    nextStepAutoStart.onAccepted()
                }
            }
            override fun onCanceled() {
                LogUtils.i("BatteryOptHelper", "❌ Step 1: Critical Doze optimization canceled/not disabled, aborting")
                callback.onCanceled()
            }
        }

        // Step 1: Battery optimization/Doze (HIGHEST PRIORITY - prevents app from sleeping)
        if (!isBatteryOptimizationDisabled(activity)) {
            LogUtils.i("BatteryOptHelper", "→ Step 1: Starting with battery optimization (CRITICAL)")
            showDisableBatteryOptimization(activity, nextStepBackground)
        } else {
            LogUtils.i("BatteryOptHelper", "✅ Step 1: Battery optimization already configured")
            nextStepBackground.onAccepted()
        }
    }

    /**
     * Verifies the result after returning from settings activity.
     *
     * This is called after ANY settings activity returns (doze, auto-start, or background restriction).
     *
     * Logic:
     * 1. Check which specific setting was just requested (via preference key check)
     * 2. Verify ONLY that setting (not all three)
     * 3. Persist the result if successful
     * 4. For manual-confirmation devices: accept after user visits settings once
     */
    private fun handleVerificationResult(activity: ComponentActivity) {
        val callback = batteryLauncherCallback
        val step = pendingStep
        batteryLauncherCallback = null
        pendingStep = null

        LogUtils.i("BatteryOptHelper", "Verifying optimization settings after user returns (step=$step)")
        val accepted = verifyAndPersistStep(activity, step)
        if (accepted) {
            callback?.onAccepted()
        } else {
            callback?.onCanceled()
        }
    }

    @VisibleForTesting
    internal fun verifyAndPersistStep(context: Context, step: VerificationStep?): Boolean {
        return when (step) {
            VerificationStep.DOZE -> {
                val disabled = isBatteryOptimizationDisabled(context)
                PrefUtils.saveToPrefs(context, PrefKeys.IS_BATTERY_OPTIMIZATION_ACCEPTED, disabled)
                if (disabled) {
                    LogUtils.i("BatteryOptHelper", "✅ Doze verification SUCCESS")
                } else {
                    LogUtils.i("BatteryOptHelper", "❌ Doze verification FAILED")
                }
                disabled
            }

            VerificationStep.AUTO_START -> {
                val manager = BatteryOptimizationManager.getInstance(context)
                when (manager.checkAutoStartStatus()) {
                    OptimizationVerificationStatus.UNRESTRICTED,
                    OptimizationVerificationStatus.NOT_SUPPORTED -> {
                        LogUtils.i("BatteryOptHelper", "✅ Auto-start verification SUCCESS")
                        true
                    }
                    OptimizationVerificationStatus.UNKNOWN -> {
                        PrefUtils.saveToPrefs(context, PrefKeys.IS_MAN_AUTO_START_ACCEPTED, true)
                        val enabled = isAutoStartEnabled(context)
                        LogUtils.i("BatteryOptHelper", "✅ Auto-start manual confirmation saved (enabled=$enabled)")
                        enabled
                    }
                    OptimizationVerificationStatus.RESTRICTED -> {
                        LogUtils.i("BatteryOptHelper", "❌ Auto-start verification FAILED")
                        false
                    }
                }
            }

            VerificationStep.BACKGROUND_RESTRICTION -> {
                val manager = BatteryOptimizationManager.getInstance(context)
                when (manager.checkBackgroundRestrictionStatus()) {
                    OptimizationVerificationStatus.UNRESTRICTED,
                    OptimizationVerificationStatus.NOT_SUPPORTED -> {
                        PrefUtils.saveToPrefs(context, PrefKeys.IS_MAN_BATTERY_OPTIMIZATION_ACCEPTED, true)
                        LogUtils.i("BatteryOptHelper", "✅ Background restriction verification SUCCESS")
                        true
                    }
                    OptimizationVerificationStatus.RESTRICTED -> {
                        PrefUtils.saveToPrefs(context, PrefKeys.IS_MAN_BATTERY_OPTIMIZATION_ACCEPTED, false)
                        LogUtils.i("BatteryOptHelper", "❌ Background restriction verification FAILED (system restricted)")
                        false
                    }
                    OptimizationVerificationStatus.UNKNOWN -> {
                        PrefUtils.saveToPrefs(context, PrefKeys.IS_MAN_BATTERY_OPTIMIZATION_ACCEPTED, true)
                        LogUtils.i("BatteryOptHelper", "✅ Background restriction manual confirmation saved")
                        true
                    }
                }
            }

            null -> {
                LogUtils.i("BatteryOptHelper", "❌ Verification FAILED: No pending step")
                false
            }
        }
    }

    private fun attachLifecycleObserver(activity: ComponentActivity) {
        removePendingLifecycleObserver()
        val observer = object : DefaultLifecycleObserver {
            private var hasPaused = false

            override fun onPause(owner: LifecycleOwner) {
                hasPaused = true
            }

            override fun onResume(owner: LifecycleOwner) {
                if (!hasPaused) return
                LogUtils.i("BatteryOptHelper", "↩️ Activity resumed after pause, verifying optimization status")
                owner.lifecycle.removeObserver(this)
                if (pendingLifecycleObserver === this) {
                    pendingLifecycleObserver = null
                    pendingLifecycleOwner = null
                }
                handleVerificationResult(activity)
            }
        }
        pendingLifecycleObserver = observer
        pendingLifecycleOwner = WeakReference(activity)
        activity.lifecycle.addObserver(observer)
    }

    fun isAllOptimizationsDisabled(context: Context): Boolean {
        val batteryDisabled = isBatteryOptimizationDisabled(context)
        val autoStartEnabled = isAutoStartEnabled(context)
        val bgRestrictionDisabled = isManBatteryOptimizationDisabled(context)
        
        val allDisabled = batteryDisabled && autoStartEnabled && bgRestrictionDisabled
        LogUtils.i("BatteryOptHelper", "isAllOptimizationsDisabled: " +
                "battery=$batteryDisabled, autoStart=$autoStartEnabled, bgRestriction=$bgRestrictionDisabled → $allDisabled")
        
        return allDisabled
    }
}
