package disable_battery_optimizations.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.provider.Settings;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowPackageManager;

import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
public class ActionsUtilsTest {

    @Test
    public void forActivityResult_handlesNull() {
        assertNull(ActionsUtils.forActivityResult(null));
    }

    @Test
    public void forActivityResult_clearsNewTaskWithoutMutatingOriginal() {
        Intent original = ActionsUtils.createIntent()
                .setAction(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY);

        assertTrue((original.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        Intent sanitized = ActionsUtils.forActivityResult(original);
        assertNotNull(sanitized);
        assertNotSame(original, sanitized);

        // Original keeps FLAG_ACTIVITY_NEW_TASK
        assertTrue((original.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        // Sanitized clears FLAG_ACTIVITY_NEW_TASK while preserving other flags & action
        assertFalse((sanitized.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertTrue((sanitized.getFlags() & Intent.FLAG_ACTIVITY_NO_HISTORY) != 0);
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, sanitized.getAction());
    }

    @Test
    public void isIntentAvailable_rejectsNonExportedAndMissingPermissionActivities() {
        Context context = ApplicationProvider.getApplicationContext();
        ShadowPackageManager spm = shadowOf(context.getPackageManager());

        String actionPrivate = "com.example.PRIVATE_ACTION";
        ResolveInfo privateInfo = new ResolveInfo();
        privateInfo.activityInfo = new ActivityInfo();
        privateInfo.activityInfo.packageName = "com.oem.settings";
        privateInfo.activityInfo.name = "PrivateActivity";
        privateInfo.activityInfo.exported = false;
        spm.addResolveInfoForIntent(ActionsUtils.createIntent().setAction(actionPrivate), privateInfo);
        assertFalse(ActionsUtils.isIntentAvailable(context, actionPrivate));

        String actionGuarded = "com.example.GUARDED_ACTION";
        ResolveInfo guardedInfo = new ResolveInfo();
        guardedInfo.activityInfo = new ActivityInfo();
        guardedInfo.activityInfo.packageName = "com.oem.settings";
        guardedInfo.activityInfo.name = "GuardedActivity";
        guardedInfo.activityInfo.exported = true;
        guardedInfo.activityInfo.permission = "com.oem.permission.INTERNAL_ONLY";
        spm.addResolveInfoForIntent(ActionsUtils.createIntent().setAction(actionGuarded), guardedInfo);
        assertFalse(ActionsUtils.isIntentAvailable(context, actionGuarded));

        String actionPublic = "com.example.PUBLIC_ACTION";
        ResolveInfo publicInfo = new ResolveInfo();
        publicInfo.activityInfo = new ActivityInfo();
        publicInfo.activityInfo.packageName = "com.oem.settings";
        publicInfo.activityInfo.name = "PublicActivity";
        publicInfo.activityInfo.exported = true;
        spm.addResolveInfoForIntent(ActionsUtils.createIntent().setAction(actionPublic), publicInfo);
        assertTrue(ActionsUtils.isIntentAvailable(context, actionPublic));
    }
}
