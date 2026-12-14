/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.view.WindowManager;

import java.lang.reflect.Field;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public final class MorpheSettingsSecureWindowDeviceTest {
    private static final String ACTIVITY = "app.morphe.extension.shared.settings.MorpheSettingsActivity";

    public static void run(Context context, Bundle arguments) throws Exception {
        verifyScreen(context, "morphe_exception_log");
        verifyScreen(context, "morphe_fatal_crash_logs");
        verifyBoostTokens(context);
    }

    private static void verifyScreen(Context context, String screen) throws Exception {
        var instrumentation = PatchedditInstrumentation.instance;
        var monitor = instrumentation.addMonitor(ACTIVITY, null, false);
        PreferenceActivity activity;
        try {
            context.startActivity(new Intent().setClassName(context, ACTIVITY)
                    .putExtra("morphe_screen", screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            activity = (PreferenceActivity) monitor.waitForActivityWithTimeout(15_000);
            check(activity != null, "Diagnostics screen did not start: " + screen);
        } finally {
            instrumentation.removeMonitor(monitor);
        }
        try {
            check(!onMain(() -> isSecure(activity.getWindow().getAttributes().flags)),
                    "Activity is FLAG_SECURE for " + screen);
            Field visibleDialog = activity.getClass().getDeclaredField("visibleDialog");
            visibleDialog.setAccessible(true);
            boolean opened = false;
            for (int attempt = 0; attempt < 100 && !opened; attempt++) {
                opened = onMain(() -> {
                    Preference clear = activity.findPreference("morphe_log_clear");
                    if (clear == null || !clear.isEnabled()) return false;
                    return clear.getOnPreferenceClickListener().onPreferenceClick(clear);
                });
                if (!opened) SystemClock.sleep(50);
            }
            check(opened, "Clear confirmation was unavailable for " + screen);
            check(onMain(() -> {
                AlertDialog dialog = (AlertDialog) visibleDialog.get(activity);
                return dialog != null && dialog.isShowing()
                        && !isSecure(dialog.getWindow().getAttributes().flags);
            }), "Dialog is FLAG_SECURE for " + screen);
        } finally {
            onMain(() -> { activity.finish(); return null; });
        }
    }

    private static void verifyBoostTokens(Context context) throws Exception {
        String activityName = "app.morphe.extension.boost.settings.BoostSettingsActivity";
        var instrumentation = PatchedditInstrumentation.instance;
        var monitor = instrumentation.addMonitor(activityName, null, false);
        PreferenceActivity activity;
        try {
            context.startActivity(new Intent().setClassName(context, activityName)
                    .putExtra("morphe_screen", "oauth_tokens").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            activity = (PreferenceActivity) monitor.waitForActivityWithTimeout(15_000);
            check(activity != null, "OAuth tokens screen did not start");
        } finally {
            instrumentation.removeMonitor(monitor);
        }
        try {
            Field visibleDialog = activity.getClass().getDeclaredField("visibleDialog");
            visibleDialog.setAccessible(true);
            var error = activity.getClass().getDeclaredMethod("error", String.class);
            error.setAccessible(true);
            check(onMain(() -> {
                if (isSecure(activity.getWindow().getAttributes().flags)) return false;
                error.invoke(activity, "Test");
                AlertDialog dialog = (AlertDialog) visibleDialog.get(activity);
                return dialog != null && dialog.isShowing()
                        && !isSecure(dialog.getWindow().getAttributes().flags);
            }), "OAuth tokens activity or dialog is FLAG_SECURE");
        } finally {
            onMain(() -> { activity.finish(); return null; });
        }
    }

    private static boolean isSecure(int flags) {
        return (flags & WindowManager.LayoutParams.FLAG_SECURE) != 0;
    }

    private static <T> T onMain(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get(10, TimeUnit.SECONDS);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
