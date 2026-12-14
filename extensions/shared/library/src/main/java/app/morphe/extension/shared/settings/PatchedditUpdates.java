/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.settings;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import app.morphe.extension.shared.Utils;

final class PatchedditUpdates implements Application.ActivityLifecycleCallbacks {
    private static final String TAG = "PatchedditUpdates";
    private static final String BOOST_PACKAGE = "com.rubenmayayo.reddit";
    private static final String BOOST_MAIN = BOOST_PACKAGE + ".ui.submissions.subreddit.MainActivity";
    private static final String MANAGER_PACKAGE = "app.morphe.manager";
    private static final String MIN_MANAGER_VERSION = "2.7.0";
    private static final long CHECK_INTERVAL = TimeUnit.DAYS.toMillis(1);
    private static final int MORPHE_REQUEST = 7406;

    static final String MODE_KEY = "morphe_update_mode";
    static final String OFF = "off";
    static final String NOTIFY = "notify";
    static final String OPEN_MORPHE = "open_morphe";

    private static PatchedditUpdates instance;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final SharedPreferences settings;
    private final SharedPreferences checks;
    private final String installed = Utils.getPatchesReleaseVersion();
    private String latest;
    private boolean checking;
    private boolean failed;
    private Activity foreground;
    private Runnable statusChanged;

    private PatchedditUpdates(Application application) {
        settings = PatchSettings.preferences(application);
        checks = application.getSharedPreferences("patcheddit_update_checks", Context.MODE_PRIVATE);
        if (installed != null && installed.equals(checks.getString("checked_build", null))) {
            latest = checks.getString("latest_release", null);
            failed = latest == null;
        }
    }

    static boolean isIncluded(Context context) {
        return context.getResources().getIdentifier("morphe_boost_updates", "xml",
                context.getPackageName()) != 0;
    }

    static void initialize(Application application) {
        if (instance != null || !isIncluded(application)) return;
        instance = new PatchedditUpdates(application);
        application.registerActivityLifecycleCallbacks(instance);
    }

    static PatchedditUpdates get() {
        return instance;
    }

    void observe(Runnable listener) {
        statusChanged = listener;
        if (listener != null) listener.run();
    }

    void checkNow() {
        check();
    }

    String statusTitle() {
        if (checking) return "morphe_about_checking";
        if (failed) return "morphe_about_check_failed";
        if (latest == null) return "morphe_update_status";
        return updateAvailable() ? "morphe_about_update" : "morphe_about_current";
    }

    String versionSummary(Context context) {
        String version = installed == null || installed.isEmpty()
                ? text(context, "morphe_update_unknown") : installed;
        return latest == null ? text(context, "morphe_about_installed", version)
                : text(context, "morphe_about_versions", version, latest);
    }

    boolean updateAvailable() {
        return !checking && !failed && latest != null && PatchedditRelease.compare(latest, installed) > 0;
    }

    private String mode() {
        return settings.getString(MODE_KEY, NOTIFY);
    }

    static boolean checkDue(long now, long lastCheck, String installed, String checkedBuild) {
        return lastCheck <= 0 || !java.util.Objects.equals(installed, checkedBuild) || now < lastCheck
                || now - lastCheck >= CHECK_INTERVAL;
    }

    private void check() {
        if (checking) return;
        checking = true;
        notifyObserver();
        long startedAt = System.currentTimeMillis();
        worker.execute(() -> {
            String release = null;
            try {
                if (installed == null) throw new IllegalArgumentException("Missing installed patch version");
                release = PatchedditRelease.latest(installed);
                PatchedditRelease.compare(release, installed);
            } catch (IOException | IllegalArgumentException | SecurityException failure) {
                release = null;
                Log.w(TAG, "Could not check the latest Patcheddit release.", failure);
            }
            String result = release;
            main.post(() -> finishCheck(startedAt, result));
        });
    }

    private void finishCheck(long startedAt, String result) {
        checking = false;
        latest = result;
        failed = result == null;
        checks.edit().putString("checked_build", installed).putLong("last_check", startedAt)
                .putString("latest_release", latest).apply();
        notifyObserver();
        offerUpdate();
    }

    private void notifyObserver() {
        if (statusChanged != null) statusChanged.run();
    }

    private void onForeground(Activity activity) {
        if (foreground != activity || OFF.equals(mode())) return;
        if (checkDue(System.currentTimeMillis(), checks.getLong("last_check", 0),
                installed, checks.getString("checked_build", null))) {
            check();
        } else {
            offerUpdate();
        }
    }

    static boolean isNewOffer(String candidate, String previous) {
        return previous == null || PatchedditRelease.compare(candidate, previous) > 0;
    }

    private void offerUpdate() {
        Activity activity = foreground;
        String mode = mode();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || OFF.equals(mode) || !updateAvailable()) return;
        if (OPEN_MORPHE.equals(mode) && isNewOffer(latest, checks.getString("last_handoff", null))) {
            checks.edit().putString("last_handoff", latest).putString("last_notice", latest).apply();
            openMorphe(activity);
        } else if (isNewOffer(latest, checks.getString("last_notice", null))) {
            checks.edit().putString("last_notice", latest).apply();
            new AlertDialog.Builder(activity)
                    .setTitle(text(activity, "morphe_about_update"))
                    .setMessage(versionSummary(activity))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(text(activity, "morphe_update_open"), (dialog, which) -> openMorphe(activity))
                    .show();
        }
    }

    void openMorphe(Activity activity) {
        if (!updateAvailable()) return;
        if (!BOOST_PACKAGE.equals(activity.getPackageName())) {
            showHelp(activity, "morphe_update_renamed");
            return;
        }
        try {
            String managerVersion = activity.getPackageManager().getPackageInfo(MANAGER_PACKAGE, 0).versionName;
            if (managerVersion == null || PatchedditRelease.compare(managerVersion, MIN_MANAGER_VERSION) < 0) {
                showHelp(activity, "morphe_update_manager_required");
                return;
            }
            Intent intent = new Intent("app.morphe.manager.action.BATCH_PATCH")
                    .setClassName(MANAGER_PACKAGE, MANAGER_PACKAGE + ".MainActivity")
                    .putExtra("packages", new String[]{BOOST_PACKAGE});
            // The caller identity is for Morphe's trust dialog, not an installation result.
            activity.startActivityForResult(intent, MORPHE_REQUEST);
        } catch (PackageManager.NameNotFoundException | IllegalArgumentException | ActivityNotFoundException
                 | SecurityException failure) {
            Log.w(TAG, "Could not open Morphe for patching.", failure);
            showHelp(activity, "morphe_update_manager_required");
        }
    }

    private static void showHelp(Activity activity, String message) {
        new AlertDialog.Builder(activity)
                .setTitle(text(activity, "morphe_update_open"))
                .setMessage(text(activity, message))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    static String text(Context context, String name, Object... args) {
        return context.getString(MorpheSettings.resourceId(context, "string", name), args);
    }

    @Override public void onActivityResumed(Activity activity) {
        if (!BOOST_MAIN.equals(activity.getClass().getName())) return;
        foreground = activity;
        main.post(() -> onForeground(activity));
    }

    @Override public void onActivityPaused(Activity activity) {
        if (foreground == activity) foreground = null;
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
