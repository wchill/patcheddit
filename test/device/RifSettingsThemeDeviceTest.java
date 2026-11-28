/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.preference.PreferenceActivity;
import android.util.TypedValue;

import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

@SuppressWarnings("deprecation")
public final class RifSettingsThemeDeviceTest {
    private static final String NATIVE_SETTINGS = "com.andrewshu.android.reddit.settings.RifSettingsActivity";
    private static final String PATCH_SETTINGS = "app.morphe.extension.shared.settings.MorpheSettingsActivity";

    public static void run(Context context, Bundle arguments) throws Exception {
        for (String name : new String[]{"Reddit_Light", "Reddit_Dark"}) {
            int theme = context.getResources().getIdentifier(name, "style", context.getPackageName());
            check(theme != 0, "Missing RIF theme " + name);
            Activity nativeSettings = launch(context, NATIVE_SETTINGS);
            try {
                int expectedColor = onMain(() -> {
                    // Set the theme inherited by the pause callback without editing saved preferences.
                    nativeSettings.getTheme().applyStyle(theme, true);
                    return resolveColor(nativeSettings, android.R.attr.textColorLink);
                });
                PreferenceActivity settings = (PreferenceActivity) launch(context, PATCH_SETTINGS);
                try {
                    onMain(() -> {
                        check(settings.getListView().getCount() > 0, "Patcheddit preferences did not render");
                        check(settings.getActionBar() != null, "Patcheddit lost its action bar");
                        check(resolveColor(settings, android.R.attr.textColorLink) == expectedColor,
                                "Patcheddit did not inherit RIF's link color for " + name);
                        return null;
                    });
                } finally {
                    finish(settings);
                }
            } finally {
                finish(nativeSettings);
            }
        }
    }

    private static Activity launch(Context context, String component) {
        return PatchedditInstrumentation.instance.startActivitySync(new Intent()
                .setClassName(context, component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private static void finish(Activity activity) throws Exception {
        onMain(() -> { activity.finish(); return null; });
        PatchedditInstrumentation.instance.waitForIdleSync();
    }

    private static int resolveColor(Activity activity, int attr) {
        TypedValue value = new TypedValue();
        check(activity.getTheme().resolveAttribute(attr, value, true)
                        && value.type >= TypedValue.TYPE_FIRST_COLOR_INT
                        && value.type <= TypedValue.TYPE_LAST_COLOR_INT,
                "Unresolved color attribute: 0x" + Integer.toHexString(attr));
        return value.data;
    }

    private static <T> T onMain(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
