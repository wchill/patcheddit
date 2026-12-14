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
import android.graphics.Color;
import android.os.Bundle;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.FutureTask;

/** Separate native preference wrapper; never changes the real API overrides or active session. */
public final class BoostSpoofDefaultsDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        ClassLoader loader = context.getClassLoader();
        Class<?> wrapper = loader.loadClass("ms2");
        Object singleton = wrapper.getMethod("n").invoke(null);
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field singletonField = java.util.Arrays.stream(unsafeType.getDeclaredFields())
                .filter(field -> java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        && field.getType() == unsafeType).findFirst().orElseThrow();
        singletonField.setAccessible(true);
        Object allocator = singletonField.get(null);
        Object own = unsafeType.getMethod("allocateInstance", Class.class).invoke(allocator, singleton.getClass());
        check(own != singleton, "Refusing to modify native preferences singleton");
        String name = "patcheddit_spoof_defaults_fixture";
        SharedPreferences prefs = context.getSharedPreferences(name, 0);
        check(prefs.getAll().isEmpty(), "Owned fixture preferences are not empty");
        Field storage = wrapper.getDeclaredField("a"); storage.setAccessible(true); storage.set(own, prefs);
        Method get = wrapper.getMethod("h", String.class);
        String[] keys = {"pref_dev_reddit_client_id", "pref_dev_reddit_redirect_url", "pref_dev_reddit_user_agent"};
        String[] custom = {"fixture-owned-client", "fixture-callback://oauth/complete", "android:fixture-owned:1"};
        Activity activity = null;
        try {
            if ("true".equals(args.getString("record"))) {
                activity = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                        .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                show(activity, "Public fixture: 38-spoof-defaults\nActual patched native API getter on an owned wrapper\nReal account, native singleton and API settings untouched");
                Thread.sleep(8000);
            }
            String[] defaults = new String[3];
            for (int i = 0; i < keys.length; i++) {
                defaults[i] = (String) get.invoke(own, keys[i]);
                check(defaults[i] != null && !defaults[i].isBlank(), "Missing compiled native API default");
            }
            if (activity != null) show(activity, "Public fixture: 38-spoof-defaults\nPASS fresh-state compiled defaults for all three native API getters\nDefault credential values intentionally not displayed");
            SharedPreferences.Editor edit = prefs.edit();
            for (int i = 0; i < keys.length; i++) edit.putString(keys[i], "  " + custom[i] + "  ");
            check(edit.commit(), "Could not set isolated overrides");
            for (int i = 0; i < keys.length; i++) check(custom[i].equals(get.invoke(own, keys[i])),
                    "Native getter did not normalize and preserve an explicit override");
            java.net.URL redirect = (java.net.URL) loader.loadClass("app.morphe.extension.shared.archive.HttpUtils")
                    .getMethod("createUrl", String.class).invoke(null, custom[1]);
            check(redirect.toString().equals(custom[1]), "Custom redirect URI scheme was not retained");
            for (String key : keys) prefs.edit().putString(key, "   ").commit();
            for (int i = 0; i < keys.length; i++) check(defaults[i].equals(get.invoke(own, keys[i])),
                    "Blank override did not fall back to compiled default");
            check(get.invoke(own, "patcheddit_unrecognized_api_option") == null, "Unknown API key gained a default");
            check(singleton == wrapper.getMethod("n").invoke(null), "Real native preferences singleton changed");
            if (activity != null) {
                show(activity, "Public fixture: 38-spoof-defaults\nPASS compiled defaults, blank fallback, explicit override normalization\nPASS custom redirect URI scheme; unknown key remains null\nOwned wrapper only; existing authenticated live r/all read recorded in test log");
                Thread.sleep(5000);
            }
            Bundle result = new Bundle();
            result.putString("stream", "PASS actual native spoof-default getter: fresh/blank/custom/unknown values and custom URI scheme; singleton untouched\n");
            PatchedditInstrumentation.instance.sendStatus(0, result);
        } finally {
            if (activity != null) {
                Activity host = activity;
                FutureTask<Void> finish = new FutureTask<>(() -> { host.finish(); return null; });
                PatchedditInstrumentation.instance.runOnMainSync(finish); finish.get();
            }
            context.deleteSharedPreferences(name);
        }
    }

    private static void show(Activity activity, String message) throws Exception {
        FutureTask<Void> display = new FutureTask<>(() -> {
            TextView view = new TextView(activity);
            view.setTextColor(Color.BLACK); view.setBackgroundColor(Color.WHITE);
            view.setTextSize(20); view.setPadding(24, 70, 24, 24);
            view.setText(message); activity.setContentView(view); return null;
        });
        PatchedditInstrumentation.instance.runOnMainSync(display); display.get();
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
