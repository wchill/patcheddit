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
import android.graphics.Color;
import android.os.Bundle;
import android.os.Parcelable;
import android.view.View;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Real GalleryActivity, actual pager/fragment lifecycle and native media player. */
public final class BoostGalleryLifecycleDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "04-native-gallery-lifecycle")) {
            scope.isolateHistory();
            scope.preferences.edit().putBoolean("morphe_patch_animate_media_in_boost_gallery_previews", true)
                    .putString("pref_autoplay_swipe", "0").putBoolean("pref_reduce_mobile", false)
                    .putBoolean("pref_reduce_wifi", false).commit();
            BoostInlineMediaDeviceTest.installTransport(context);
            Activity host = scope.publicHost("Actual native gallery pages, background/resume and corrupt media\n"
                    + "All images and clips are generated; no saved user media loaded");
            ArrayList<Parcelable> models = new ArrayList<>();
            Class<?> type = scope.loader.loadClass("com.rubenmayayo.reddit.models.generic.ImageModel");
            for (int i = 0; i < 3; i++) {
                Object model = type.getConstructor().newInstance();
                type.getMethod("setContentType", int.class).invoke(model, type.getField("COMMENT").getInt(null));
                type.getMethod("setAnimated", boolean.class).invoke(model, true);
                type.getMethod("setId", String.class).invoke(model, "fixture_gallery_" + i);
                type.getMethod("setTitle", String.class).invoke(model, "Controlled gallery page " + i);
                type.getMethod("setType", String.class).invoke(model, "image/gif");
                type.getMethod("setWidth", int.class).invoke(model, 80);
                type.getMethod("setHeight", int.class).invoke(model, 40);
                type.getMethod("setLink", String.class).invoke(model, "http://127.0.0.1:18765/media/dash/fixture.png");
                type.getMethod("setPreview", String.class).invoke(model, "http://127.0.0.1:18765/media/dash/fixture.png");
                type.getMethod("setMp4", String.class).invoke(model, "http://127.0.0.1:18765/media/"
                        + (i == 2 ? "dash/corrupt.mp4" : "inline-video.mp4"));
                models.add((Parcelable) model);
            }
            scope.recordingReady();
            BoostNativeUiSupport.onMain(() -> {
                host.startActivity(new Intent().setClassName(context, "com.rubenmayayo.reddit.ui.activities.GalleryCommentsActivity")
                        .putParcelableArrayListExtra("images_list", models));
                return null;
            });
            BoostNativeUiSupport.await(() -> scope.activity(".GalleryCommentsActivity") != null,
                    "Actual native GalleryActivity did not open", 10000);
            Activity gallery = scope.activity(".GalleryCommentsActivity");
            Class<?> previews = scope.loader.loadClass("app.morphe.extension.boost.gallery.GalleryAnimatedPreview");
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> ready(previews, 0)),
                    "Actual native gallery page zero did not reach ready state", 20000);
            BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> playing(previews, 0)),
                    "Selected actual native gallery player is not playing");
            scope.event("actual-native-gallery-first-page-decoded-and-playing");
            if (scope.record) Thread.sleep(2000);
            Application app = (Application) context.getApplicationContext();
            java.util.concurrent.atomic.AtomicBoolean stopped = new java.util.concurrent.atomic.AtomicBoolean();
            Application.ActivityLifecycleCallbacks cover = new Application.ActivityLifecycleCallbacks() {
                public void onActivityCreated(Activity a, Bundle b) {
                    if (!a.getClass().getName().endsWith(".SettingsActivityCompat")) return;
                    TextView text = new TextView(a);
                    text.setText("Public fixture: 04-native-gallery-lifecycle\nGallery Activity is now paused/stopped behind this controlled native screen");
                    text.setTextSize(20); text.setPadding(24, 80, 24, 24);
                    text.setBackgroundColor(Color.WHITE); text.setTextColor(Color.BLACK); a.setContentView(text);
                }
                public void onActivityStarted(Activity a) {}
                public void onActivityResumed(Activity a) {}
                public void onActivityPaused(Activity a) {}
                public void onActivityStopped(Activity a) { if (a == gallery) stopped.set(true); }
                public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                public void onActivityDestroyed(Activity a) {}
            };
            app.registerActivityLifecycleCallbacks(cover);
            List<String> failures = new ArrayList<>();
            try {
                BoostNativeUiSupport.onMain(() -> {
                    gallery.startActivity(new Intent().setClassName(context,
                            "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat"));
                    return null;
                });
                BoostNativeUiSupport.await(() -> stopped.get() && BoostNativeUiSupport.onMain(() -> !gallery.hasWindowFocus()),
                        "Actual native gallery did not leave foreground", 8000);
                Thread.sleep(600);
                boolean backgroundPlaying = BoostNativeUiSupport.onMain(() -> playing(previews, 0));
                scope.event("actual-gallery-background-player-playing=" + backgroundPlaying);
                if (backgroundPlaying) failures.add("Actual native gallery preview continues playing while stopped");
                if (scope.record) Thread.sleep(1800);
                Activity overlay = scope.activity(".SettingsActivityCompat");
                BoostNativeUiSupport.onMain(() -> { overlay.finish(); return null; });
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(gallery::hasWindowFocus),
                        "Actual native gallery did not resume", 10000);
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> ready(previews, 0)
                                && playing(previews, 0)),
                        "Actual native gallery did not resume selected preview", 12000);
                scope.event("actual-native-gallery-resume-selected-page-playing");
            } finally { app.unregisterActivityLifecycleCallbacks(cover); }
            View decor = gallery.getWindow().getDecorView();
            float w = decor.getWidth(), h = decor.getHeight();
            BoostNativeUiSupport.swipe(w * .85f, h * .5f, w * .15f, h * .5f, 450, null);
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> ready(previews, 1)),
                    "Physical native gallery page swipe did not select page one", 15000);
            BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> !playing(previews, 0) && playing(previews, 1)),
                    "Two actual native gallery previews play simultaneously");
            scope.event("physical-native-gallery-page-change-releases-old-player");
            if (scope.record) Thread.sleep(2000);
            BoostNativeUiSupport.swipe(w * .85f, h * .5f, w * .15f, h * .5f, 350, null);
            Thread.sleep(1800);
            BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> !ready(previews, 2)),
                    "Corrupt native gallery clip claimed readiness");
            scope.event("actual-native-corrupt-media-does-not-claim-ready");
            BoostNativeUiSupport.swipe(w * .15f, h * .5f, w * .85f, h * .5f, 300, null);
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> ready(previews, 1)),
                    "Returning from corrupt native page did not recover", 12000);
            scope.event("actual-native-return-from-corrupt-page-recovers");
            if (scope.record) Thread.sleep(1800);
            for (int repeat = 0; repeat < 6; repeat++) {
                boolean back = repeat % 2 == 0;
                BoostNativeUiSupport.swipe(w * (back ? .15f : .85f), h * .5f,
                        w * (back ? .85f : .15f), h * .5f, 130, null);
                Thread.sleep(80);
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() ->
                                (playing(previews, 0) ? 1 : 0) + (playing(previews, 1) ? 1 : 0)
                                        + (playing(previews, 2) ? 1 : 0) <= 1),
                        "Rapid physical gallery changes started multiple preview players");
            }
            scope.event("six-rapid-physical-gallery-gestures-never-play-two-pages");
            BoostNativeUiSupport.onMain(() -> { gallery.finish(); return null; });
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                    ((Map<?, ?>) BoostNativeUiSupport.field(previews, "PAGES").get(null)).isEmpty()),
                    "Leaving actual native gallery retained page/player bindings", 10000);
            scope.event("actual-native-gallery-destroy-releases-page-bindings");
            BoostNativeUiSupport.check(failures.isEmpty(), String.join("; ", failures));
        }
    }

    private static Object page(Class<?> previews, int position) throws Exception {
        for (Object value : ((Map<?, ?>) BoostNativeUiSupport.field(previews, "PAGES").get(null)).values()) {
            if (BoostNativeUiSupport.field(value.getClass(), "position").getInt(value) == position) return value;
        }
        return null;
    }
    private static boolean ready(Class<?> previews, int position) throws Exception {
        Object page = page(previews, position);
        return page != null && BoostNativeUiSupport.field(page.getClass(), "inlineReady").getBoolean(page);
    }
    private static boolean playing(Class<?> previews, int position) throws Exception {
        Object page = page(previews, position);
        if (page == null) return false;
        Object wrapper = BoostNativeUiSupport.field(page.getClass(), "inlinePlayer").get(page);
        if (wrapper == null) return false;
        Object player = BoostNativeUiSupport.field(wrapper.getClass(), "player").get(wrapper);
        // Native e() reads PlaybackInfo.playWhenReady; verified against the real
        // ExoPlayer implementation and asserted true while the selected page plays.
        return (Boolean) player.getClass().getMethod("e").invoke(player);
    }
}
