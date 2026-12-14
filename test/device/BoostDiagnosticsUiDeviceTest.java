/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.app.Application;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import android.view.View;
import android.view.ViewGroup;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Native diagnostics controls with an owned nonfatal store; real fatal-list content is always covered/detached. */
@SuppressWarnings("deprecation")
public final class BoostDiagnosticsUiDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        File directory = new File(context.getNoBackupFilesDir(), "patcheddit_owned_diagnostics_" + java.util.UUID.randomUUID());
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "25-native-diagnostics")) {
            Class<?> hook = scope.loader.loadClass("app.morphe.extension.shared.debug.ExceptionHook");
            var destination = BoostNativeUiSupport.field(hook, "store");
            Object originalStore = destination.get(null);
            Class<?> storeType = scope.loader.loadClass("app.morphe.extension.shared.debug.ExceptionLogStore");
            Object store = storeType.getConstructor(File.class).newInstance(directory);
            storeType.getMethod("append", Throwable.class, String.class).invoke(store,
                    new java.io.IOException("Owned nonfatal report · Authorization: Bearer synthetic-native-diagnostic"),
                    "owned native diagnostics fixture");
            String redacted = (String) storeType.getMethod("read").invoke(store);
            BoostNativeUiSupport.check(redacted.contains("[redacted]") && !redacted.contains("synthetic-native-diagnostic"),
                    "Owned native diagnostics input was not redacted");
            Class<?> base = scope.loader.loadClass("app.morphe.extension.shared.settings.BaseSettings");
            Object level = BoostNativeUiSupport.field(base, "DEBUG_LEVEL").get(null);
            Object originalLevel = level.getClass().getMethod("get").invoke(level);
            Class<?> setting = scope.loader.loadClass("app.morphe.extension.shared.settings.Setting");
            Object category = BoostNativeUiSupport.field(setting, "preferences").get(null);
            scope.preserveNamedPreferences((String) BoostNativeUiSupport.field(category.getClass(), "name").get(category));
            String levelKey = (String) BoostNativeUiSupport.field(setting, "key").get(level);
            List<String> originalFatal = fatalEntries(scope);
            AtomicReference<View> cover = new AtomicReference<>();
            scope.register(new Application.ActivityLifecycleCallbacks() {
                public void onActivityCreated(Activity a, Bundle b) {
                    if (!a.getClass().getName().endsWith(".MorpheSettingsActivity")) return;
                    View mask = new View(a); mask.setBackgroundColor(android.graphics.Color.BLACK); mask.setElevation(200000f);
                    ((ViewGroup) a.getWindow().getDecorView()).addView(mask, new ViewGroup.LayoutParams(-1, -1)); cover.set(mask);
                }
                public void onActivityStarted(Activity a) {}
                public void onActivityResumed(Activity a) {}
                public void onActivityPaused(Activity a) {}
                public void onActivityStopped(Activity a) {}
                public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                public void onActivityDestroyed(Activity a) {}
            });
            try {
                destination.set(null, store);
                Activity host = scope.publicHost("Native diagnostics · owned redacted report only\nReal reports never previewed/deleted; all destructive confirmations disabled/cancelled");
                scope.recordingReady();
                PreferenceActivity exceptions = open(scope, host, "morphe_exception_log");
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                exceptions.getPreferenceScreen().getPreferenceCount() > 0),
                        "Owned native exception screen did not bind", 10000);
                if (scope.record) Thread.sleep(800);
                BoostNativeUiSupport.onMain(() -> {
                    // This screen reads only the temporarily selected owned ExceptionHook store.
                    View mask = cover.get(); if (mask != null && mask.getParent() instanceof ViewGroup)
                        ((ViewGroup) mask.getParent()).removeView(mask);
                    return null;
                });
                scope.event("actual-native-nonfatal-browser-owned-redacted-report");
                if (scope.record) Thread.sleep(2200);
                cancelClear(scope, exceptions);
                BoostNativeUiSupport.check(((List<?>) storeType.getMethod("reports").invoke(store)).size() == 1,
                        "Cancel changed the owned nonfatal report store");
                BoostNativeUiSupport.onMain(() -> { exceptions.finish(); return null; });
                PreferenceActivity fatal = open(scope, host, "morphe_fatal_crash_logs");
                BoostNativeUiSupport.onMain(() -> {
                    PreferenceGroup root = fatal.getPreferenceScreen();
                    ListPreference control = (ListPreference) fatal.findPreference(levelKey);
                    Preference clear = fatal.findPreference("morphe_log_clear");
                    BoostNativeUiSupport.check(control != null && clear != null, "Native level/clear controls missing");
                    root.removeAll(); root.addPreference(control); root.addPreference(clear);
                    fatal.setTitle("Owned native logging controls · private report rows excluded");
                    View mask = cover.get(); if (mask != null && mask.getParent() instanceof ViewGroup)
                        ((ViewGroup) mask.getParent()).removeView(mask);
                    return null;
                });
                ListPreference control = (ListPreference) fatal.findPreference(levelKey);
                for (String value : new String[]{"DISABLED", "DEBUG", "VERBOSE"}) {
                    BoostNativeUiSupport.onMain(() -> {
                        BoostNativeUiSupport.check(control.getOnPreferenceChangeListener().onPreferenceChange(control, value),
                                "Native logging-level listener rejected valid level");
                        control.setValue(value);
                        return null;
                    });
                    BoostNativeUiSupport.check(((Enum<?>) level.getClass().getMethod("get").invoke(level)).name().equals(value),
                            "Native logging-level UI did not update its real setting");
                    scope.event("actual-native-logging-level-updated=" + value);
                    if (scope.record) Thread.sleep(1500);
                }
                cancelClear(scope, fatal);
                BoostNativeUiSupport.check(originalFatal.equals(fatalEntries(scope)),
                        "Cancelling native fatal-log confirmation changed existing report identities");
                scope.event("actual-native-fatal-and-nonfatal-clear-confirmations-cancelled-no-report-deletion");
            } finally {
                destination.set(null, originalStore);
                BoostNativeUiSupport.field(setting, "value").set(level, originalLevel);
            }
        } finally { removeOwned(directory); }
    }

    private static PreferenceActivity open(BoostNativeUiSupport scope, Activity host, String screen) throws Exception {
        int before = scope.activities.size();
        BoostNativeUiSupport.onMain(() -> {
            host.startActivity(new Intent().setClassName(scope.context,
                    "app.morphe.extension.shared.settings.MorpheSettingsActivity").putExtra("morphe_screen", screen));
            return null;
        });
        BoostNativeUiSupport.await(() -> scope.activities.size() > before && scope.activity(".MorpheSettingsActivity") != null,
                "Actual native diagnostics screen did not open", 10000);
        PreferenceActivity activity = (PreferenceActivity) scope.activity(".MorpheSettingsActivity");
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(activity::hasWindowFocus),
                "Native diagnostics screen did not focus", 10000);
        return activity;
    }
    private static void cancelClear(BoostNativeUiSupport scope, PreferenceActivity activity) throws Exception {
        AlertDialog dialog = BoostNativeUiSupport.onMain(() -> {
            Preference clear = activity.findPreference("morphe_log_clear");
            BoostNativeUiSupport.check(clear != null && clear.getOnPreferenceClickListener().onPreferenceClick(clear),
                    "Native clear confirmation action missing");
            AlertDialog shown = (AlertDialog) BoostNativeUiSupport.field(activity.getClass(), "visibleDialog").get(activity);
            BoostNativeUiSupport.check(shown != null && shown.isShowing(), "Native clear confirmation absent");
            shown.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            return shown;
        });
        scope.event("actual-native-destructive-report-confirmation-positive-disabled");
        if (scope.record) Thread.sleep(1500);
        BoostNativeUiSupport.onMain(() -> { dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); return null; });
        BoostNativeUiSupport.await(() -> !dialog.isShowing(), "Native report cancellation did not dismiss", 5000);
    }
    private static List<String> fatalEntries(BoostNativeUiSupport scope) throws Exception {
        Class<?> type = scope.loader.loadClass("app.morphe.extension.shared.debug.FatalCrashLogs");
        Object listing = type.getMethod("list", Context.class).invoke(null, scope.context);
        List<String> identities = new ArrayList<>();
        for (Object entry : (List<?>) listing.getClass().getField("entries").get(listing))
            identities.add(String.valueOf(entry.getClass().getField("uri").get(entry)));
        java.util.Collections.sort(identities);
        return identities;
    }

    private static void removeOwned(File file) {
        if (!file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) removeOwned(child);
        if (!file.delete()) throw new AssertionError("Owned diagnostics fixture file not removed");
    }
}
