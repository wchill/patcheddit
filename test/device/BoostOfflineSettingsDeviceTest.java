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
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.ConnectivityManager;
import android.os.Bundle;
import android.preference.PreferenceActivity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Actual offline cold Application/Main startup and actual shared settings theme/rotation rendering. */
@SuppressWarnings("deprecation")
public final class BoostOfflineSettingsDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        ConnectivityManager connectivity = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        BoostNativeUiSupport.check(connectivity.getActiveNetwork() == null,
                "Offline test requires actual Wi-Fi and mobile data disconnected");
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "08-11-offline-settings")) {
            scope.preferences.edit().putInt("pref_saved_version", context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionCode).commit();
            Application app = (Application) context.getApplicationContext();
            Class<?> style = scope.loader.loadClass("app.morphe.extension.shared.settings.MorpheSettingsStyle");
            List<Object[]> original = new ArrayList<>();
            for (String name : new String[]{"nativeTheme", "nativeNightOverride", "nativeLightTheme",
                    "toolbarBackground", "titleColor"}) {
                Field field = BoostNativeUiSupport.field(style, name);
                original.add(new Object[]{field, field.get(null)});
            }
            AtomicBoolean dark = new AtomicBoolean(false);
            Application.ActivityLifecycleCallbacks safety = new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityPreCreated(Activity a, Bundle state) {
                    if (!a.getClass().getName().equals("app.morphe.extension.shared.settings.MorpheSettingsActivity")) return;
                    try {
                        var theme = a.getResources().newTheme();
                        theme.applyStyle(dark.get() ? android.R.style.Theme_Material : android.R.style.Theme_Material_Light, true);
                        BoostNativeUiSupport.field(style, "nativeTheme").set(null, theme);
                        BoostNativeUiSupport.field(style, "nativeNightOverride").setInt(null,
                                dark.get() ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
                        BoostNativeUiSupport.field(style, "nativeLightTheme").setBoolean(null, !dark.get());
                        BoostNativeUiSupport.field(style, "toolbarBackground").set(null,
                                new ColorDrawable(dark.get() ? Color.BLACK : Color.WHITE).getConstantState());
                        BoostNativeUiSupport.field(style, "titleColor").setInt(null, dark.get() ? Color.WHITE : Color.BLACK);
                    } catch (Exception failure) { throw new RuntimeException("Controlled settings theme failed", failure); }
                }
                public void onActivityCreated(Activity a, Bundle b) {
                    if (!a.getClass().getName().endsWith(".MainActivity")) return;
                    TextView cover = new TextView(a);
                    cover.setText("Public fixture: 08-11-offline-settings\nActual cold native Home is running offline\nPrivate cached feed/account content excluded from capture");
                    cover.setTextColor(Color.BLACK); cover.setBackgroundColor(Color.WHITE);
                    cover.setTextSize(20); cover.setPadding(24, 80, 24, 24);
                    ((ViewGroup) a.getWindow().getDecorView()).addView(cover, new ViewGroup.LayoutParams(-1, -1));
                    cover.setElevation(200000f);
                }
                public void onActivityStarted(Activity a) {}
                public void onActivityResumed(Activity a) {}
                public void onActivityPaused(Activity a) {}
                public void onActivityStopped(Activity a) {}
                public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                public void onActivityDestroyed(Activity a) {}
            };
            app.registerActivityLifecycleCallbacks(safety);
            try {
                BoostNativeUiSupport.onMain(() -> {
                    context.startActivity(new Intent().setClassName(context,
                            "com.rubenmayayo.reddit.ui.submissions.subreddit.MainActivity")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                    return null;
                });
                BoostNativeUiSupport.await(() -> scope.activity(".MainActivity") != null,
                        "Actual offline cold native Home did not start", 15000);
                Activity home = scope.activity(".MainActivity");
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(home::hasWindowFocus),
                        "Offline native Home did not become usable", 15000);
                Thread.sleep(2500);
                BoostNativeUiSupport.check(!home.isFinishing() && connectivity.getActiveNetwork() == null,
                        "Offline native startup failed or network reconnected");
                scope.event("actual-cold-application-and-native-main-startup-offline-no-dependency-crash");
                scope.recordingReady();
                for (boolean night : new boolean[]{false, true}) {
                    dark.set(night);
                    int before = scope.activities.size();
                    BoostNativeUiSupport.onMain(() -> {
                        home.startActivity(new Intent().setClassName(context,
                                "app.morphe.extension.shared.settings.MorpheSettingsActivity"));
                        return null;
                    });
                    BoostNativeUiSupport.await(() -> scope.activities.size() > before
                                    && scope.activity(".MorpheSettingsActivity") != null,
                            "Actual offline Credits screen did not open", 10000);
                    Activity credits = scope.activity(".MorpheSettingsActivity");
                    BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(credits::hasWindowFocus),
                            "Actual Credits screen did not receive focus", 10000);
                    BoostNativeUiSupport.check(credits instanceof PreferenceActivity, "Expected real settings activity");
                    BoostNativeUiSupport.check(((PreferenceActivity) credits).getPreferenceScreen().getPreferenceCount() > 0,
                            "Offline Credits/license screen empty");
                    android.util.TypedValue value = new android.util.TypedValue();
                    credits.getTheme().resolveAttribute(android.R.attr.colorBackground, value, true);
                    int background = value.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                            && value.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT ? value.data
                            : credits.getResources().getColor(value.resourceId, credits.getTheme());
                    int brightness = Color.red(background) + Color.green(background) + Color.blue(background);
                    BoostNativeUiSupport.check(night ? brightness < 384 : brightness > 384,
                            "Actual settings did not render the selected native-host theme");
                    scope.event("actual-offline-settings-credits-rendered night=" + night);
                    BoostNativeUiSupport.onMain(() -> {
                        android.preference.Preference about = ((PreferenceActivity) credits).findPreference("morphe_about");
                        BoostNativeUiSupport.check(about != null && about.getOnPreferenceClickListener() != null,
                                "Actual native About action absent");
                        about.getOnPreferenceClickListener().onPreferenceClick(about);
                        return null;
                    });
                    clickWindowText(context, "morphe_about_credits");
                    scope.event("actual-offline-about-credits-dialog night=" + night);
                    if (scope.record) Thread.sleep(1500);
                    clickWindowText(context, "morphe_about_licenses");
                    Class<?> creditsModel = scope.loader.loadClass("app.morphe.extension.shared.settings.PatchedditCredits");
                    var parseNotices = creditsModel.getDeclaredMethod("notices", java.io.InputStream.class);
                    parseNotices.setAccessible(true);
                    Object notice;
                    try (var input = context.getResources().openRawResource(
                            context.getResources().getIdentifier("patcheddit_licenses", "raw", context.getPackageName()))) {
                        List<?> notices = (List<?>) parseNotices.invoke(null, input);
                        BoostNativeUiSupport.check(!notices.isEmpty(), "Bundled native license notices empty");
                        notice = notices.get(0);
                    }
                    String noticeTitle = (String) BoostNativeUiSupport.field(notice.getClass(), "name").get(notice);
                    String noticeText = (String) BoostNativeUiSupport.field(notice.getClass(), "text").get(notice);
                    try {
                        clickWindowTextValue(noticeTitle, 30000);
                    } catch (AssertionError failure) {
                        scope.event("offline-license-public-diagnostic " + BoostNativeUiSupport.onMain(() -> {
                            android.app.Dialog dialog = (android.app.Dialog) BoostNativeUiSupport.field(
                                    credits.getClass(), "visibleDialog").get(credits);
                            View decor = dialog.getWindow().getDecorView();
                            String result = "expected-owned-notice=" + noticeTitle
                                    + " loading=" + (BoostNativeUiSupport.text(decor, context.getString(context.getResources()
                                            .getIdentifier("morphe_licenses_loading", "string", context.getPackageName()))) != null)
                                    + " failed=" + (BoostNativeUiSupport.text(decor, context.getString(context.getResources()
                                            .getIdentifier("morphe_licenses_failed", "string", context.getPackageName()))) != null);
                            for (java.lang.reflect.Field field : dialog.getClass().getDeclaredFields())
                                if (field.getType().getName().endsWith(".MorpheAboutDialog")) {
                                    field.setAccessible(true); Object owner = field.get(dialog);
                                    java.util.concurrent.Future<?> request = (java.util.concurrent.Future<?>)
                                            BoostNativeUiSupport.field(owner.getClass(), "request").get(owner);
                                    Object notices = BoostNativeUiSupport.field(owner.getClass(), "notices").get(owner);
                                    result += " page=" + BoostNativeUiSupport.field(owner.getClass(), "page").get(owner)
                                            + " closed=" + BoostNativeUiSupport.field(owner.getClass(), "closed").get(owner)
                                            + " future-done=" + (request != null && request.isDone())
                                            + " future-cancelled=" + (request != null && request.isCancelled())
                                            + " notices-loaded=" + (notices != null);
                                }
                            return result;
                        }));
                        throw failure;
                    }
                    BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                        android.app.Dialog dialog = (android.app.Dialog) BoostNativeUiSupport.field(
                                credits.getClass(), "visibleDialog").get(credits);
                        return dialog != null && dialog.isShowing()
                                && BoostNativeUiSupport.text(dialog.getWindow().getDecorView(), noticeText) != null;
                    }), "Actual offline license notice body did not render", 10000);
                    scope.event("actual-offline-bundled-license-list-and-notice-body-rendered night=" + night);
                    scope.event("actual-offline-license-notices-dialog night=" + night);
                    if (scope.record) Thread.sleep(2500);
                    BoostNativeUiSupport.onMain(() -> {
                        android.app.Dialog dialog = (android.app.Dialog) BoostNativeUiSupport.field(
                                credits.getClass(), "visibleDialog").get(credits);
                        BoostNativeUiSupport.check(dialog != null && dialog.isShowing(), "Owned About dialog disappeared");
                        dialog.dismiss();
                        return null;
                    });
                    if (scope.record) Thread.sleep(2000);
                    BoostNativeUiSupport.onMain(() -> { credits.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE); return null; });
                    try {
                        BoostNativeUiSupport.await(() -> {
                            Activity current = scope.activity(".MorpheSettingsActivity");
                            return current != null && BoostNativeUiSupport.onMain(() ->
                                    current.getWindow().getDecorView().getWidth() > current.getWindow().getDecorView().getHeight());
                        }, "Actual settings did not rotate", 12000);
                    } catch (AssertionError failure) {
                        Activity current = scope.activity(".MorpheSettingsActivity");
                        scope.event("rotation-technical-state " + BoostNativeUiSupport.onMain(() ->
                                current == null ? "missing" : "requested=" + current.getRequestedOrientation()
                                        + " config=" + current.getResources().getConfiguration().orientation
                                        + " width=" + current.getWindow().getDecorView().getWidth()
                                        + " height=" + current.getWindow().getDecorView().getHeight()
                                        + " focus=" + current.hasWindowFocus()));
                        throw failure;
                    }
                    Activity landscape = scope.activity(".MorpheSettingsActivity");
                    BoostNativeUiSupport.check(((PreferenceActivity) landscape).getPreferenceScreen().getPreferenceCount() > 0,
                            "Native settings lost credits after rotation");
                    scope.event("actual-offline-settings-rotation-keeps-credits night=" + night);
                    if (scope.record) Thread.sleep(1600);
                    BoostNativeUiSupport.onMain(() -> { landscape.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); return null; });
                    BoostNativeUiSupport.await(() -> {
                        Activity current = scope.activity(".MorpheSettingsActivity");
                        return current != null && BoostNativeUiSupport.onMain(() -> current.hasWindowFocus()
                                && current.getWindow().getDecorView().getWidth() < current.getWindow().getDecorView().getHeight());
                    }, "Actual settings did not return to portrait", 12000);
                    Activity portrait = scope.activity(".MorpheSettingsActivity");
                    BoostNativeUiSupport.onMain(() -> { portrait.finish(); return null; });
                    BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(home::hasWindowFocus),
                            "Native settings Back did not leave Home intact", 10000);
                }
            } finally {
                app.unregisterActivityLifecycleCallbacks(safety);
                for (Object[] item : original) ((Field) item[0]).set(null, item[1]);
            }

        }
    }

    private static void clickWindowText(Context context, String resource) throws Exception {
        String title = context.getString(context.getResources().getIdentifier(resource, "string", context.getPackageName()));
        clickWindowTextValue(title, 8000);
    }

    private static void clickWindowTextValue(String title, long timeout) throws Exception {
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
            Class<?> type = Class.forName("android.view.WindowManagerGlobal");
            Object manager = type.getMethod("getInstance").invoke(null);
            List<?> windows = (List<?>) BoostNativeUiSupport.field(type, "mViews").get(manager);
            for (int i = windows.size() - 1; i >= 0; i--) {
                View text = exactText((View) windows.get(i), title);
                for (View target = text; target != null;
                     target = target.getParent() instanceof View ? (View) target.getParent() : null) {
                    if (target.hasOnClickListeners() && target.performClick()) return true;
                }
            }
            return false;
        }), "Actual offline owned dialog action absent", timeout);
    }

    private static View exactText(View root, String value) {
        if (root instanceof TextView && ((TextView) root).getText().toString().equals(value)) return root;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            View result = exactText(((ViewGroup) root).getChildAt(i), value);
            if (result != null) return result;
        }
        return null;
    }
}
