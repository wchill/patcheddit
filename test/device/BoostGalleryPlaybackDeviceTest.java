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
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Real native gallery preview players, owned fragments/models, loopback-only synthetic media. */
@SuppressWarnings("deprecation")
public final class BoostGalleryPlaybackDeviceTest {
    private static final String PATCH = "morphe_patch_animate_media_in_boost_gallery_previews";
    private Activity activity;
    private ClassLoader loader;
    private Class<?> gallery;
    private LinearLayout rows;
    private boolean record;
    private final List<Object> fragments = new ArrayList<>();

    public static void run(Context context, Bundle args) throws Exception {
        new BoostGalleryPlaybackDeviceTest().verify(context, args);
    }

    private void verify(Context context, Bundle args) throws Exception {
        loader = context.getClassLoader();
        gallery = loader.loadClass("app.morphe.extension.boost.gallery.GalleryAnimatedPreview");
        record = "true".equals(args.getString("record"));
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        Map<String, ?> before = prefs.getAll();
        String[] keys = {PATCH, "pref_autoplay_swipe", "pref_reduce_mobile", "pref_reduce_wifi"};
        try {
            check(prefs.edit().putBoolean(PATCH, true).putInt(keys[1], 0)
                    .putBoolean(keys[2], false).putBoolean(keys[3], false).commit(), "Could not set gallery fixture policy");
            activity = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                    .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            onMain(() -> {
                ScrollView scroll = new ScrollView(activity);
                rows = new LinearLayout(activity);
                rows.setOrientation(LinearLayout.VERTICAL);
                rows.setPadding(24, 16, 24, 16);
                rows.setBackgroundColor(Color.WHITE);
                scroll.addView(rows);
                activity.setContentView(scroll);
                label("Public fixture: 04-gallery-playback");
                label("Native gallery preview lifecycle and progressive transport bridge");
                return null;
            });
            pause(8000);
            Object first = onMain(() -> page(0, "http://127.0.0.1:18765/media/inline-video.mp4"));
            Object second = onMain(() -> page(1, "http://127.0.0.1:18765/media/inline-video.mp4"));
            await(() -> onMain(() -> ready(first)), "First native gallery video did not reach ready state");
            check(onMain(() -> field(pageState(second), "inlinePlayer").get(pageState(second)) == null),
                    "Unselected gallery page started a player");
            onMain(() -> { label("Happy: first native preview plays; second page stays a poster"); return null; });
            pause(2500);
            check(prefs.edit().putInt(keys[1], 2).commit(), "Could not select Never autoplay");
            onMain(() -> {
                gallery.getMethod("selectPage", Object.class, int.class).invoke(null, activity, 1);
                check(field(pageState(first), "inlinePlayer").get(pageState(first)) == null,
                        "Changing pages retained the first player");
                check(field(pageState(second), "inlinePlayer").get(pageState(second)) == null,
                        "Never autoplay started the second player");
                label("Sad: Never autoplay preserves the poster and releases the previous player");
                return null;
            });
            pause(2000);
            check(prefs.edit().putInt(keys[1], 0).commit(), "Could not restore Always autoplay");
            onMain(() -> { gallery.getMethod("selectPage", Object.class, int.class).invoke(null, activity, 1); return null; });
            await(() -> onMain(() -> ready(second)), "Second selected native gallery video did not start");
            onMain(() -> { label("Happy/edge: second selected preview plays after page change"); return null; });
            pause(2500);
            onMain(() -> {
                gallery.getMethod("unbindPage", Object.class).invoke(null, first);
                gallery.getMethod("unbindPage", Object.class).invoke(null, second);
                check(pageState(first) == null && pageState(second) == null, "Unbound gallery page retained state");
                label("Edge: both pages unbound and their native players released");
                return null;
            });
            Object missing = onMain(() -> page(2, "http://127.0.0.1:18765/media/missing.mp4"));
            onMain(() -> { gallery.getMethod("selectPage", Object.class, int.class).invoke(null, activity, 2); return null; });
            Thread.sleep(1200);
            check(onMain(() -> !ready(missing)), "Unavailable synthetic clip became ready");
            onMain(() -> {
                gallery.getMethod("unbindPage", Object.class).invoke(null, missing);
                label("Sad: unavailable clip did not claim readiness; cleanup remains safe");
                return null;
            });
            check(prefs.edit().putInt(keys[1], 2).commit(), "Could not isolate disabled selection");
            Object disabled = onMain(() -> page(3, "http://127.0.0.1:18765/media/inline-video.mp4"));
            check(prefs.edit().putBoolean(PATCH, false).putInt(keys[1], 0).commit(),
                    "Could not disable gallery preview patch");
            onMain(() -> {
                gallery.getMethod("selectPage", Object.class, int.class).invoke(null, activity, 3);
                check(field(pageState(disabled), "inlinePlayer").get(pageState(disabled)) == null,
                        "Disabled selection started a native preview player");
                label("Disabled selection: poster remains, no inline player");
                return null;
            });
            pause(2500);
            Bundle result = new Bundle();
            result.putString("stream", "PASS native progressive gallery playback, selected-page ownership, "
                    + "Never/off policies, unavailable media and player teardown; no native auth/session replaced\n");
            PatchedditInstrumentation.instance.sendStatus(0, result);
        } finally {
            if (activity != null) onMain(() -> {
                for (Object fragment : fragments) gallery.getMethod("unbindPage", Object.class).invoke(null, fragment);
                activity.finish();
                return null;
            });
            SharedPreferences.Editor restore = prefs.edit();
            for (String key : keys) {
                Object value = before.get(key);
                if (value == null) restore.remove(key);
                else if (value instanceof Boolean) restore.putBoolean(key, (Boolean) value);
                else if (value instanceof Integer) restore.putInt(key, (Integer) value);
                else restore.putString(key, (String) value);
            }
            check(restore.commit(), "Could not restore gallery preferences");
        }
    }

    private Object page(int position, String url) throws Exception {
        Class<?> modelType = loader.loadClass("com.rubenmayayo.reddit.models.generic.ImageModel");
        Object model = modelType.getConstructor().newInstance();
        field(model, "animated").setBoolean(model, true);
        modelType.getMethod("setMp4", String.class).invoke(model, url);
        modelType.getMethod("setLink", String.class).invoke(model, url);
        Object fragment = loader.loadClass("com.rubenmayayo.reddit.ui.fragments.imagemodel.a")
                .getConstructor().newInstance();
        field(fragment, "z").set(fragment, model);
        Class<?> photoType = loader.loadClass("com.rubenmayayo.reddit.ui.customviews.CustomPhotoView");
        ImageView poster;
        try {
            poster = (ImageView) photoType.getConstructor(Context.class).newInstance(activity);
        } catch (NoSuchMethodException absent) {
            poster = (ImageView) photoType.getConstructor(Context.class, android.util.AttributeSet.class)
                    .newInstance(activity, null);
        }
        poster.setBackgroundColor(position % 2 == 0 ? Color.RED : Color.BLUE);
        field(fragment, "photoView").set(fragment, poster);
        ImageButton play = new ImageButton(activity);
        play.setContentDescription("Synthetic native gallery play fallback");
        play.setImageResource(android.R.drawable.ic_media_play);
        field(fragment, "playButton").set(fragment, play);
        FrameLayout root = new FrameLayout(activity);
        root.addView(poster, new FrameLayout.LayoutParams(-1, -1));
        root.addView(play, new FrameLayout.LayoutParams(100, 100, android.view.Gravity.CENTER));
        label("Synthetic native gallery page " + position);
        rows.addView(root, new LinearLayout.LayoutParams(-1, 420));
        fragments.add(fragment);
        gallery.getMethod("beginPage", Object.class, int.class).invoke(null, activity, position);
        gallery.getMethod("registerPage", Object.class, Object.class).invoke(null, activity, fragment);
        gallery.getMethod("bindPage", Object.class, View.class).invoke(null, fragment, root);
        return fragment;
    }

    private Object pageState(Object fragment) throws Exception {
        Field pages = gallery.getDeclaredField("PAGES");
        pages.setAccessible(true);
        return ((Map<?, ?>) pages.get(null)).get(fragment);
    }
    private boolean ready(Object fragment) throws Exception {
        Object page = pageState(fragment);
        return page != null && field(page, "inlineReady").getBoolean(page);
    }
    private static Field field(Object object, String name) throws Exception {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }
    private void label(String text) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextColor(Color.BLACK);
        view.setTextSize(17);
        rows.addView(view);
    }
    private void pause(long duration) throws InterruptedException { if (record) Thread.sleep(duration); }
    private static void await(Callable<Boolean> value, String error) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 20000;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (value.call()) return;
            Thread.sleep(75);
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
