/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.EditText;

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
            verifyTokenSelection(activity);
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

    private static void verifyTokenSelection(PreferenceActivity activity) throws Exception {
        EditText readyEditor = null;
        for (int attempt = 0; attempt < 100 && readyEditor == null; attempt++) {
            readyEditor = onMain(() -> {
                EditText view = activity.findViewById(android.R.id.edit);
                return view != null && view.isShown() && view.hasWindowFocus() && view.isEnabled() ? view : null;
            });
            if (readyEditor == null) SystemClock.sleep(50);
        }
        check(readyEditor != null, "OAuth token editor was not ready");
        EditText editor = readyEditor;

        String word = "fixturetoken";
        int[] point = onMain(() -> {
            editor.setText(word + " remainder");
            int[] location = new int[2];
            editor.getLocationOnScreen(location);
            location[0] += editor.getTotalPaddingLeft() + (int) editor.getPaint().measureText("fixture");
            location[1] += editor.getTotalPaddingTop() + editor.getLineHeight() / 2;
            return location;
        });
        long downTime = SystemClock.uptimeMillis();
        sendTouch(downTime, MotionEvent.ACTION_DOWN, point);
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout() + 100L);
        sendTouch(downTime, MotionEvent.ACTION_UP, point);

        onMain(() -> { editor.requestLayout(); return null; });
        PatchedditInstrumentation.instance.waitForIdleSync();
        ClipboardManager clipboard = activity.getSystemService(ClipboardManager.class);
        onMain(() -> {
            check(editor.hasFocus() && editor.getSelectionStart() == 0
                    && editor.getSelectionEnd() == word.length(), "Long-press selection was lost after layout");
            editor.onTextContextMenuItem(android.R.id.copy);
            check(clipboard.hasPrimaryClip()
                    && word.contentEquals(clipboard.getPrimaryClip().getItemAt(0).getText()),
                    "Copy did not use the selected text");
            editor.onTextContextMenuItem(android.R.id.selectAll);
            editor.onTextContextMenuItem(android.R.id.paste);
            check(word.contentEquals(editor.getText()), "Paste did not replace the selected text");
            if (Build.VERSION.SDK_INT >= 28) clipboard.clearPrimaryClip();
            return null;
        });
    }

    private static void sendTouch(long downTime, int action, int[] point) {
        MotionEvent event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, point[0], point[1], 0);
        try {
            PatchedditInstrumentation.instance.sendPointerSync(event);
        } finally {
            event.recycle();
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
