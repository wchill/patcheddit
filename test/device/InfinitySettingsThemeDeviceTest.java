/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.preference.PreferenceActivity;
import android.preference.PreferenceManager;
import android.util.TypedValue;

import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

@SuppressWarnings("deprecation")
public final class InfinitySettingsThemeDeviceTest {
    private static final String NATIVE_SETTINGS = "ml.docilealligator.infinityforreddit.activities.SettingsActivity";
    private static final String PATCH_SETTINGS = "app.morphe.extension.shared.settings.MorpheSettingsActivity";

    public static void run(Context context, Bundle arguments) throws Exception {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String oldTheme = prefs.getString("theme", null);
        boolean hadAmoled = prefs.contains("amoled_dark");
        boolean oldAmoled = prefs.getBoolean("amoled_dark", false);
        try {
            check(nightMode(context) == Configuration.UI_MODE_NIGHT_NO,
                    "Run this fixture with system Dark theme off");
            verifyForcedDark(context, prefs, false);
            verifyForcedDark(context, prefs, true);
        } finally {
            SharedPreferences.Editor restore = prefs.edit();
            if (oldTheme == null) restore.remove("theme"); else restore.putString("theme", oldTheme);
            if (hadAmoled) restore.putBoolean("amoled_dark", oldAmoled); else restore.remove("amoled_dark");
            check(restore.commit(), "Could not restore Infinity's theme preferences");
        }
    }

    private static void verifyForcedDark(Context context, SharedPreferences prefs, boolean amoled) throws Exception {
        check(prefs.edit().putString("theme", "1").putBoolean("amoled_dark", amoled).commit(),
                "Could not select Infinity's forced dark theme");

        Activity nativeSettings = launch(new Intent().setClassName(context, NATIVE_SETTINGS));
        try {
            int background = context.getResources().getIdentifier("backgroundColor", "attr", context.getPackageName());
            int link = onMain(() -> {
                check(nightMode(nativeSettings) == Configuration.UI_MODE_NIGHT_YES,
                        "Infinity did not apply forced night mode");
                return resolveColor(nativeSettings, android.R.attr.textColorLink);
            });
            int surface = onMain(() -> resolveColor(nativeSettings, background));
            check(amoled ? surface == Color.BLACK : surface != Color.BLACK, "Wrong native dark palette");
            PreferenceActivity settings = (PreferenceActivity) launch(new Intent().setClassName(context, PATCH_SETTINGS));
            try {
                Intent section = onMain(() -> {
                    checkPalette(settings, link, surface);
                    android.preference.Preference login = settings.findPreference("morphe_category_login_api");
                    check(login != null && login.getIntent() != null, "Missing Patcheddit Login & API section");
                    return new Intent(login.getIntent());
                });
                PreferenceActivity child = (PreferenceActivity) launch(section);
                try {
                    onMain(() -> { checkPalette(child, link, surface); return null; });
                } finally {
                    finish(child);
                }
            } finally {
                finish(settings);
            }
        } finally {
            finish(nativeSettings);
        }
    }

    private static Activity launch(Intent intent) {
        return PatchedditInstrumentation.instance.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private static void finish(Activity activity) throws Exception {
        onMain(() -> { activity.finish(); return null; });
    }

    private static void checkPalette(PreferenceActivity activity, int link, int surface) {
        check(nightMode(activity) == Configuration.UI_MODE_NIGHT_YES, "Patcheddit lost Infinity's forced night mode");
        check(resolveColor(activity, android.R.attr.textColorLink) == link, "Patcheddit lost Infinity's link color");
        check(resolveColor(activity, android.R.attr.windowBackground) == surface,
                "Patcheddit did not inherit Infinity's window background");
        Drawable listBackground = activity.getListView().getBackground();
        check(listBackground instanceof ColorDrawable && ((ColorDrawable) listBackground).getColor() == surface,
                "Patcheddit preferences painted over Infinity's background");
        check(activity.getListView().getCount() > 0, "Patcheddit preferences did not render");
        check(activity.getActionBar() != null, "Patcheddit lost its action bar");
    }

    private static int nightMode(Context context) {
        return context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
    }

    private static int resolveColor(Activity activity, int attribute) {
        TypedValue value = new TypedValue();
        check(activity.getTheme().resolveAttribute(attribute, value, true)
                        && value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT,
                "Unresolved color attribute: 0x" + Integer.toHexString(attribute));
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
