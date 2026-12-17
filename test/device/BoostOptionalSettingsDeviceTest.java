/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.preference.EditTextPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import android.view.View;
import android.view.ViewGroup;

/** Installed-package resource/UI check; a diagnostic46 APK is never represented as the final release. */
@SuppressWarnings("deprecation")
public final class BoostOptionalSettingsDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        boolean included = !"false".equals(args.getString("included"));
        String scenario = included ? "08-optional-settings-present" : "08-optional-settings-absent-not-final";
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, scenario)) {
            java.util.concurrent.atomic.AtomicReference<View> privacy = new java.util.concurrent.atomic.AtomicReference<>();
            scope.register(new Application.ActivityLifecycleCallbacks() {
                public void onActivityCreated(Activity a, Bundle b) {
                    if (!a.getClass().getName().endsWith(".MorpheSettingsActivity")) return;
                    View cover = new View(a); cover.setBackgroundColor(android.graphics.Color.WHITE);
                    cover.setElevation(200000f);
                    ((ViewGroup) a.getWindow().getDecorView()).addView(cover, new ViewGroup.LayoutParams(-1, -1));
                    privacy.set(cover);
                }
                public void onActivityStarted(Activity a) {}
                public void onActivityResumed(Activity a) {}
                public void onActivityPaused(Activity a) {}
                public void onActivityStopped(Activity a) {}
                public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                public void onActivityDestroyed(Activity a) {}
            });
            Activity host = scope.publicHost(included ? "Final all47 build · optional settings presence"
                    : "DIAGNOSTIC46 PATCHES · NOT FINAL\nOnly Readable Boost flair labels omitted; authentication selection/options unchanged");
            scope.recordingReady();
            BoostNativeUiSupport.onMain(() -> {
                host.startActivity(new Intent().setClassName(context,
                        "app.morphe.extension.shared.settings.MorpheSettingsActivity")
                        .putExtra("morphe_screen", "morphe_category_feed"));
                return null;
            });
            BoostNativeUiSupport.await(() -> scope.activity(".MorpheSettingsActivity") != null,
                    "Actual optional-patch Feed settings did not open", 10000);
            PreferenceActivity settings = (PreferenceActivity) scope.activity(".MorpheSettingsActivity");
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(settings::hasWindowFocus),
                    "Actual optional-patch settings did not focus", 10000);
            BoostNativeUiSupport.onMain(() -> {
                PreferenceGroup group = settings.getPreferenceScreen();
                BoostNativeUiSupport.check(group != null && group.getPreferenceCount() > 0,
                        "Other native Feed settings disappeared");
                redact(group);
                Preference flair = settings.findPreference("morphe_patch_readable_boost_flair_labels");
                BoostNativeUiSupport.check((flair != null) == included,
                        "Actual installed optional flair preference presence differs from selected patch set");
                Preference caption = new Preference(settings);
                caption.setTitle(included ? "Final all47: flair setting included" : "Diagnostic46 — NOT FINAL: omitted flair has no dead entry");
                caption.setOrder(-100); group.addPreference(caption);
                View cover = privacy.get();
                if (cover != null && cover.getParent() instanceof ViewGroup)
                    ((ViewGroup) cover.getParent()).removeView(cover);
                return null;
            });
            scope.event("actual-native-selected-settings-entry-present=" + included + " other-feed-controls-usable");
            if (scope.record) Thread.sleep(2500);
        }
    }

    private static void redact(PreferenceGroup group) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference preference = group.getPreference(i);
            if (preference instanceof EditTextPreference) preference.setSummary("Private saved value excluded");
            if (preference instanceof PreferenceGroup) redact((PreferenceGroup) preference);
        }
    }
}
