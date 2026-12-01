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
import android.preference.Preference;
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
                int linkColor = onMain(() -> {
                    // Set the theme inherited by the pause callback without editing saved preferences.
                    nativeSettings.getTheme().applyStyle(theme, true);
                    return resolveColor(nativeSettings, android.R.attr.textColorLink);
                });
                PreferenceActivity settings = (PreferenceActivity) launch(context, PATCH_SETTINGS);
                try {
                    verifyScreen(settings, linkColor);
                    verifySubmenu(settings, "morphe_category_feed", linkColor);
                    verifySubmenu(settings, "morphe_category_content_filtering", linkColor);
                    verifySubmenu(settings, "morphe_category_media", linkColor);
                    verifySubmenu(settings, "morphe_category_diagnostics", linkColor,
                            "morphe_exception_log", "morphe_crash_logs");
                } finally {
                    finish(settings);
                }
            } finally {
                finish(nativeSettings);
            }
        }
    }

    private static void verifySubmenu(PreferenceActivity parent, String key, int linkColor, String... children)
            throws Exception {
        var instrumentation = PatchedditInstrumentation.instance;
        var monitor = instrumentation.addMonitor(PATCH_SETTINGS, null, false);
        PreferenceActivity submenu;
        try {
            onMain(() -> {
                Preference preference = parent.findPreference(key);
                check(preference != null, "Missing settings entry: " + key);
                var click = preference.getOnPreferenceClickListener();
                if (click != null) {
                    check(click.onPreferenceClick(preference), "Could not open settings entry: " + key);
                } else {
                    check(preference.getIntent() != null, "Missing intent for settings entry: " + key);
                    parent.startActivity(preference.getIntent());
                }
                return null;
            });
            submenu = (PreferenceActivity) monitor.waitForActivityWithTimeout(5_000);
            check(submenu != null, "Settings did not open: " + key);
        } finally {
            instrumentation.removeMonitor(monitor);
        }
        try {
            verifyScreen(submenu, linkColor);
            for (String child : children) verifySubmenu(submenu, child, linkColor);
        } finally {
            finish(submenu);
        }
    }

    private static void verifyScreen(PreferenceActivity activity, int linkColor) throws Exception {
        PatchedditInstrumentation.instance.waitForIdleSync();
        onMain(() -> {
            var list = activity.getListView();
            var adapter = list.getAdapter();
            check(adapter.getCount() > 0, "Patcheddit preferences did not render");
            check(activity.getActionBar() != null, "Patcheddit lost its action bar");
            check(resolveColor(activity, android.R.attr.textColorLink) == linkColor,
                    "Patcheddit did not inherit RIF's link color");
            check(resolveColor(activity, android.R.attr.colorAccent) == linkColor,
                    "Patcheddit's framework accent did not resolve to RIF's link color");
            // Crash-prone category headers may start offscreen.
            for (int i = 0; i < adapter.getCount(); i++) adapter.getView(i, null, list);
            return null;
        });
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
