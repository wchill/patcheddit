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
import android.os.Bundle;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Counts actual Glide exchanges for each native loading policy without replacing Reddit sessions. */
@SuppressWarnings("deprecation")
public final class BoostInlineModesDeviceTest {
    private static final String MODE = "pref_comments_inline_media_mode";
    private static final String PATCH = "morphe_patch_load_all_inline_media";
    private static final String INLINE = "app.morphe.extension.boost.media.InlineMedia";
    private Activity activity;
    private ClassLoader loader;
    private LinearLayout rows;
    private SharedPreferences prefs;
    private boolean record;

    public static void run(Context context, Bundle args) throws Exception {
        new BoostInlineModesDeviceTest().verify(context, args);
    }

    private void verify(Context context, Bundle args) throws Exception {
        loader = context.getClassLoader();
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        Map<String, ?> before = prefs.getAll();
        record = "true".equals(args.getString("record"));
        String[] keys = {MODE, PATCH, "morphe_boost_inline_keep_urls", "morphe_inline_width_percent",
                "morphe_inline_alignment"};
        try {
            check(prefs.edit().putBoolean(PATCH, true).putBoolean(keys[2], true)
                    .putString(keys[3], "40").putString(keys[4], "left").commit(), "Could not configure inline modes");
            BoostInlineMediaDeviceTest.installTransport(context);
            activity = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                    .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            onMain(() -> {
                ScrollView scroll = new ScrollView(activity);
                rows = new LinearLayout(activity);
                rows.setOrientation(LinearLayout.VERTICAL);
                rows.setPadding(24, 16, 24, 16);
                rows.setBackgroundColor(android.graphics.Color.WHITE);
                scroll.addView(rows);
                activity.setContentView(scroll);
                label("Public fixture: 24-inline-media-modes");
                label("Two native inline previews · no real Reddit session replacement");
                return null;
            });
            pause(8000);
            mode("always", true);
            mode("tap", false);
            check(prefs.edit().putString(MODE, "wifi").commit(), "Could not select Wi-Fi mode");
            boolean allowed = (Boolean) loader.loadClass("app.morphe.extension.boost.media.MediaNativeBindings")
                    .getMethod("inlineMediaAutoLoad", Context.class).invoke(null, context);
            String expected = args.getString("wifi-expected");
            if (expected != null) check(allowed == Boolean.parseBoolean(expected), "Actual Wi-Fi state differs from requested test");
            status("WIFI_AUTOLOAD_ALLOWED=" + allowed);
            mode("wifi", allowed);
            check(prefs.edit().putString(MODE, "never").commit(), "Could not select Never");
            onMain(() -> {
                LinearLayout body = body("never");
                check(previews(body).isEmpty(), "Never mode inserted a preview");
                label("Never: zero inline previews; links retained");
                return null;
            });
            pause(2000);
            check(prefs.edit().putBoolean(PATCH, false).commit(), "Could not disable inline patch");
            String nativeMode = (String) loader.loadClass(INLINE).getMethod("useNativePreview", String.class)
                    .invoke(null, "wifi");
            check("wifi".equals(nativeMode), "Disabled patch did not preserve the native first-preview policy");
            onMain(() -> {
                check(previews(body("disabled")).isEmpty(), "Disabled patch still inserted previews");
                label("Disabled: stock Wi-Fi policy preserved; no patched previews");
                return null;
            });
            status("PASS Always/Tap/Wi-Fi/Never/disabled policies and independent pre-tap request counts");
            pause(3000);
        } finally {
            if (activity != null) onMain(() -> { rows.removeAllViews(); activity.finish(); return null; });
            SharedPreferences.Editor restore = prefs.edit();
            for (String key : keys) {
                Object value = before.get(key);
                if (value == null) restore.remove(key);
                else if (value instanceof Boolean) restore.putBoolean(key, (Boolean) value);
                else restore.putString(key, (String) value);
            }
            check(restore.commit(), "Could not restore inline mode preferences");
        }
    }

    private void mode(String mode, boolean auto) throws Exception {
        check(prefs.edit().putString(MODE, mode).commit(), "Could not select inline mode");
        LinearLayout body = onMain(() -> body(mode));
        List<ImageView> previews = onMain(() -> previews(body));
        check(previews.size() == 2, "Native body did not create both previews for " + mode);
        String[] urls = (String[]) body.getTag();
        if (auto) {
            await(() -> requests(urls[0]) == 1 && requests(urls[1]) == 1
                    && onMain(() -> active(previews.get(0)) && active(previews.get(1))),
                    mode + " did not load both previews automatically");
            onMain(() -> { label(mode + ": both images auto-loaded (one request each)"); return null; });
        } else {
            Thread.sleep(700);
            check(requests(urls[0]) == 0 && requests(urls[1]) == 0,
                    mode + " downloaded before an individual preview was tapped");
            onMain(() -> { label(mode + ": zero requests before either tap"); return null; });
            pause(1500);
            onMain(() -> { previews.get(0).performClick(); return null; });
            await(() -> requests(urls[0]) == 1 && onMain(() -> active(previews.get(0))),
                    mode + " first preview did not load after tap");
            check(requests(urls[1]) == 0, "Tapping first preview downloaded the second");
            onMain(() -> { label(mode + ": first loaded; second still has zero requests"); return null; });
            pause(1500);
            onMain(() -> { previews.get(1).performClick(); return null; });
            await(() -> requests(urls[1]) == 1 && onMain(() -> active(previews.get(1))),
                    mode + " second preview did not load after its own tap");
            onMain(() -> { label(mode + ": second loaded only after its own tap"); return null; });
        }
        pause(1500);
        onMain(() -> { rows.removeView(body); return null; });
    }

    private LinearLayout body(String mode) throws Exception {
        String suffix = "?mode=" + mode + "-" + UUID.randomUUID();
        String[] urls = {"http://patcheddit.fixture/one.png" + suffix,
                "http://patcheddit.fixture/two.png" + suffix};
        LinearLayout body = (LinearLayout) loader.loadClass("com.rubenmayayo.reddit.ui.customviews.TableTextView")
                .getConstructor(Context.class, android.util.AttributeSet.class).newInstance(activity, null);
        body.setTag(urls);
        rows.addView(body, new LinearLayout.LayoutParams(-1, -2));
        body.getClass().getMethod("setTextHtml", String.class).invoke(body,
                "<p><a href=\"" + urls[0] + "\">First synthetic image</a></p>"
                        + "<p><a href=\"" + urls[1] + "\">Second synthetic image</a></p>");
        loader.loadClass(INLINE).getMethod("bind", LinearLayout.class, Object.class).invoke(null, body, null);
        return body;
    }

    private static boolean active(ImageView image) throws Exception {
        var field = image.getClass().getDeclaredField("active");
        field.setAccessible(true);
        if (!field.getBoolean(image)
                || !(image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable)) return false;
        android.graphics.Bitmap bitmap = ((android.graphics.drawable.BitmapDrawable) image.getDrawable()).getBitmap();
        android.graphics.Bitmap readable = bitmap.getConfig() == android.graphics.Bitmap.Config.HARDWARE
                ? bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false) : bitmap;
        try {
            int color = readable.getPixel(readable.getWidth() / 2, readable.getHeight() / 2);
            return color == android.graphics.Color.RED || color == android.graphics.Color.BLUE;
        } finally { if (readable != bitmap) readable.recycle(); }
    }
    private static int requests(String url) {
        return BoostInlineMediaDeviceTest.REQUESTS.getOrDefault(url, 0);
    }
    private static List<ImageView> previews(LinearLayout body) {
        List<ImageView> result = new ArrayList<>();
        for (int i = 0; i < body.getChildCount(); i++) {
            View child = body.getChildAt(i);
            if (child.getClass().getName().equals(INLINE + "$MediaImage")) result.add((ImageView) child);
        }
        return result;
    }
    private void label(String text) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextColor(android.graphics.Color.BLACK);
        view.setTextSize(17);
        view.setPadding(0, 0, 0, 12);
        rows.addView(view);
    }
    private void pause(long duration) throws InterruptedException { if (record) Thread.sleep(duration); }
    private static void status(String text) {
        Bundle result = new Bundle();
        result.putString("stream", text + "\n");
        PatchedditInstrumentation.instance.sendStatus(0, result);
    }
    private static void await(Callable<Boolean> condition, String error) throws Exception {
        long end = SystemClock.elapsedRealtime() + 15000;
        while (SystemClock.elapsedRealtime() < end) {
            if (condition.call()) return;
            Thread.sleep(40);
        }
        throw new AssertionError(error);
    }
    private static <T> T onMain(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get(20, TimeUnit.SECONDS);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
