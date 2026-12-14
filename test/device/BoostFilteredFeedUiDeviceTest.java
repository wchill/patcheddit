/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** One explicitly owned native SubredditActivity/paginator, never mixed Home/drawer refresh counters. */
public final class BoostFilteredFeedUiDeviceTest {
    private static final String COMMUNITY = "fixture_native_feed";
    public static void run(Context context, Bundle args) throws Exception {
        String mode = args.getString("mode", "happy");
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "05-native-filtered-feed")) {
            scope.isolateHistory();
            var edit = scope.preferences.edit();
            for (String key : scope.preferences.getAll().keySet())
                if (key.startsWith("morphe_feed_filter_") || key.startsWith("pref_filter_")) edit.remove(key);
            edit.putBoolean("pref_self", false).putBoolean("pref_link", true).putBoolean("pref_image", true)
                    .putBoolean("pref_video", true).putBoolean("pref_album", true).putBoolean("pref_gif", true)
                    .putBoolean("pref_show_subreddit_header", "true".equals(args.getString("header")))
                    .putBoolean("morphe_boost_reddit_undelete_enabled", false)
                    .putBoolean("morphe_boost_imgur_undelete_enabled", false)
                    .putBoolean("morphe_patch_auto_load_next_page_after_filtered_results", !mode.equals("off")).commit();
            Class<?> nativePreferences = scope.loader.loadClass("ms2");
            nativePreferences.getMethod("k0").invoke(nativePreferences.getMethod("n").invoke(null));
            AtomicInteger initial = new AtomicInteger(), continued = new AtomicInteger();
            ConcurrentHashMap<String, AtomicInteger> chains = new ConcurrentHashMap<>();
            scope.installReadOnlyRoutes(request -> {
                var uri = java.net.URI.create(scope.url(request));
                String path = uri.getPath();
                if (path.startsWith("/subreddits/")) return scope.response(request, 200,
                        BoostHistorySwipeDeviceTest.listing(new JSONArray()).toString());
                if (!path.startsWith("/r/" + COMMUNITY + "/")) return null;
                if (path.contains("/about")) return scope.response(request, 200, new JSONObject()
                        .put("kind", "t5").put("data", new JSONObject().put("display_name", COMMUNITY)
                                .put("title", "Owned native filtered feed").put("id", "zpfeed")
                                .put("name", "t5_zpfeed").put("subreddit_type", "public").put("over18", false)
                                .put("public_description", "Owned fixture").put("subscribers", 10)
                                .put("user_is_subscriber", false).put("user_is_moderator", false)
                                .put("user_is_banned", false).put("user_can_flair_in_sr", false)
                                .put("created_utc", 1577836800L).put("icon_img", "").put("banner_img", "")).toString());
                Object nativeUrl = scope.loader.loadClass("okhttp3.Request").getMethod("url").invoke(request);
                String after = (String) nativeUrl.getClass().getMethod("queryParameter", String.class).invoke(nativeUrl, "after");
                int page = 0;
                String chain;
                if (after == null) chain = "fixture_chain_" + initial.incrementAndGet();
                else {
                    int requestNumber = continued.incrementAndGet();
                    if (mode.equals("trace") && requestNumber == 3) {
                        StringBuilder frames = new StringBuilder("OWNED_AFTER_CURSOR_STACK_STATIC_FRAMES_ONLY\n");
                        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) frames.append("at ").append(frame).append('\n');
                        Bundle status = new Bundle(); status.putString("stream", frames.toString());
                        PatchedditInstrumentation.instance.sendStatus(0, status);
                    }
                    int marker = after.indexOf("_page_");
                    chain = marker < 0 ? after : after.substring(0, marker);
                    page = marker < 0 ? 1 : Integer.parseInt(after.substring(marker + 6));
                    chains.computeIfAbsent(chain, ignored -> new AtomicInteger()).incrementAndGet();
                }
                boolean accepted = mode.equals("mixed") || mode.equals("surfaces") || (mode.equals("happy") || mode.equals("off")) && page >= 2
                        || mode.equals("trace") && page >= 3;
                JSONArray posts = new JSONArray();
                for (int i = 0; i < 5; i++) {
                    boolean visible = accepted && i == 0;
                    posts.put(new JSONObject().put("kind", "t3").put("data",
                            BoostHistorySwipeDeviceTest.post("zp" + page + i).put("subreddit", COMMUNITY)
                                    .put("title", visible ? "Owned accepted visible post" : "Owned filtered row " + page + "-" + i)
                                    .put("is_self", !visible).put("post_hint", visible ? "link" : "self")
                                    .put("url", visible ? "https://example.com/owned-native-filter-fixture" : "https://www.reddit.com/r/" + COMMUNITY + "/comments/zp" + page + i)
                                    .put("selftext", "Owned controlled listing").put("selftext_html", "<p>Owned controlled listing</p>")));
                }
                JSONObject listing = BoostHistorySwipeDeviceTest.listing(posts);
                Object next = mode.equals("end") || accepted ? JSONObject.NULL
                        : chain + "_page_" + (mode.equals("duplicate") ? 1 : page + 1);
                listing.getJSONObject("data").put("after", next);
                return scope.response(request, 200, listing.toString());
            });
            Activity host = scope.publicHost("One actual owned native subreddit paginator · " + mode);
            scope.recordingReady();
            BoostNativeUiSupport.onMain(() -> {
                Class<?> subscription = scope.loader.loadClass("com.rubenmayayo.reddit.models.reddit.SubscriptionViewModel");
                scope.loader.loadClass("xy1").getMethod("H", Context.class, subscription)
                        .invoke(null, host, subscription.getConstructor(String.class).newInstance(COMMUNITY));
                return null;
            });
            BoostNativeUiSupport.await(() -> scope.activity(".SubredditActivity") != null && initial.get() > 0,
                    "Explicit native owned subreddit was not requested", 15000);
            Activity feed = scope.activity(".SubredditActivity");
            if (mode.equals("surfaces")) {
                exerciseSurfaces(scope, feed);
                return;
            }
            if (mode.equals("happy") || mode.equals("mixed")) {
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                BoostNativeUiSupport.text(feed.getWindow().getDecorView(), "Owned accepted visible post") != null),
                        "Actual native filtered feed did not render accepted content", 20000);
                if (mode.equals("happy")) BoostNativeUiSupport.check(continued.get() >= 2,
                        "Accepted page appeared without the two owned after-cursor continuations");
                scope.event("actual-native-" + mode + "-accepted-post-visible initial=" + initial.get()
                        + " after-cursor-requests=" + continued.get());
                if (scope.record) Thread.sleep(2500);
            } else {
                Thread.sleep(2500);
                int count = continued.get();
                Thread.sleep(700);
                Class<?> patchSettings = scope.loader.loadClass("app.morphe.extension.shared.settings.PatchSettings");
                Object enabled = patchSettings.getMethod("isEnabled_morphe_patch_auto_load_next_page_after_filtered_results").invoke(null);
                Class<?> helper = scope.loader.loadClass("app.morphe.extension.boost.utils.BoostFilteredPageAutoLoad");
                var streaks = (java.util.Map<?, ?>) BoostNativeUiSupport.field(helper, "STREAKS").get(null);
                scope.event("native-filtered-diagnostic mode=" + mode + " gate=" + enabled + " initial=" + initial.get()
                        + " after=" + continued.get() + " streak-counts="
                        + BoostNativeUiSupport.onMain(() ->
                        streaks.values().stream().map(value -> ((long[]) value)[0]).toList()));
                BoostNativeUiSupport.check(count == continued.get(), "Owned native pagination did not stabilize");
                if (mode.equals("off") || mode.equals("end")) BoostNativeUiSupport.check(count == 0,
                        "Disabled/exhausted native paginator sent an after-cursor request");
                for (var entry : chains.entrySet()) BoostNativeUiSupport.check(entry.getValue().get() <= 5,
                        "One native paginator exceeded its five automatic-advance budget");
                scope.event("actual-native-paging-boundary mode=" + mode + " initial=" + initial.get()
                        + " after-cursor-requests=" + count + " per-chain=" + chains.values().stream().map(AtomicInteger::get).toList());
                if ((mode.equals("budget") || mode.equals("duplicate")) && "true".equals(args.getString("manual-reset"))) {
                    View action = BoostNativeUiSupport.onMain(() -> BoostNativeUiSupport.text(
                            feed.getWindow().getDecorView(), "Load next"));
                    BoostNativeUiSupport.check(action != null && action.isShown(),
                            "Exhausted native auto-load budget did not retain manual continuation");
                    BoostNativeUiSupport.tap(action);
                    BoostNativeUiSupport.await(() -> continued.get() > count,
                            "Displayed manual next action did not re-arm native continuation", 10000);
                    Thread.sleep(1500);
                    int afterManual = continued.get();
                    Thread.sleep(700);
                    BoostNativeUiSupport.check(afterManual == continued.get() && afterManual <= count + 6,
                            "Manual native continuation did not retain a fresh bounded automatic budget");
                    scope.event("physical-native-manual-next-rearms-only-one-new-bounded-budget old=" + count
                            + " new=" + afterManual);
                }
                if (mode.equals("off")) {
                    View previous = null;
                    for (int page = 1; page <= 2; page++) {
                        View lastAction = previous;
                        View[] shownAction = {null};
                        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                            View action = BoostNativeUiSupport.text(feed.getWindow().getDecorView(), "Load next");
                            if (action == null || action == lastAction || !action.isShown()) return false;
                            shownAction[0] = action;
                            return true;
                        }), "Disabled auto-load did not expose native manual Load next", 8000);
                        View action = shownAction[0];
                        BoostNativeUiSupport.tap(action);
                        previous = action;
                        int expected = page;
                        BoostNativeUiSupport.await(() -> continued.get() >= expected,
                                "Native manual next action did not request its owned continuation", 10000);
                        Thread.sleep(250);
                    }
                    BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                    BoostNativeUiSupport.text(feed.getWindow().getDecorView(), "Owned accepted visible post") != null),
                            "Manual native continuation did not render accepted content", 12000);
                    scope.event("actual-disabled-native-manual-next-actions-render-accepted-post");
                }
                if (scope.record) Thread.sleep(2000);
            }
        }
    }

    private static void exerciseSurfaces(BoostNativeUiSupport scope, Activity feed) throws Exception {
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> feed.hasWindowFocus()
                            && BoostNativeUiSupport.text(feed.getWindow().getDecorView(), "Owned accepted visible post") != null),
                    "Owned native subreddit surface fixture did not bind", 12000);
            assertStatusSurface(scope, feed);
            android.widget.EditText input = BoostNativeUiSupport.onMain(() -> {
                android.widget.EditText edit = new android.widget.EditText(feed);
                edit.setText("Owned subreddit inset fixture"); edit.setTextColor(android.graphics.Color.BLACK);
                edit.setBackgroundColor(android.graphics.Color.WHITE); edit.setElevation(200000f);
                android.widget.FrameLayout.LayoutParams layout = new android.widget.FrameLayout.LayoutParams(-1, 150);
                layout.topMargin = 350;
                ((android.view.ViewGroup) feed.getWindow().getDecorView()).addView(edit, layout);
                edit.requestFocus(); return edit;
            });
            Thread.sleep(350);
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                ((android.view.inputmethod.InputMethodManager) feed.getSystemService(Context.INPUT_METHOD_SERVICE))
                        .showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_FORCED);
                return feed.getWindow().getDecorView().getRootWindowInsets().isVisible(android.view.WindowInsets.Type.ime());
            }), "Owned native subreddit keyboard did not open", 10000);
            assertStatusSurface(scope, feed);
            scope.event("actual-native-owned-subreddit-status-surface-remains-opaque-with-real-ime");
            if (scope.record) Thread.sleep(1800);
            BoostNativeUiSupport.onMain(() -> {
                ((android.view.inputmethod.InputMethodManager) feed.getSystemService(Context.INPUT_METHOD_SERVICE))
                        .hideSoftInputFromWindow(input.getWindowToken(), 0);
                ((android.view.ViewGroup) input.getParent()).removeView(input);
                feed.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                return null;
            });
            BoostNativeUiSupport.await(() -> {
                Activity current = scope.activity(".SubredditActivity");
                return current != null && BoostNativeUiSupport.onMain(() -> current.getWindow().getDecorView().getWidth()
                        > current.getWindow().getDecorView().getHeight());
            }, "Actual owned native subreddit did not rotate", 12000);
            Activity rotated = scope.activity(".SubredditActivity");
            assertStatusSurface(scope, rotated);
            scope.event("actual-native-owned-subreddit-rotation-keeps-opaque-native-status-surface");
            if (scope.record) Thread.sleep(1800);
        }

    private static void assertStatusSurface(BoostNativeUiSupport scope, Activity activity) throws Exception {
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                View decor = activity.getWindow().getDecorView();
                int inset = decor.getRootWindowInsets().getInsets(android.view.WindowInsets.Type.statusBars()).top;
                if (inset == 0) return true;
                View surface = decor.findViewWithTag("MORPHE_BOOST_COMMENTS_SYSTEM_BAR_SURFACE_V1");
                if (surface == null || !surface.isShown() || surface.getHeight() == 0 || surface.getAlpha() < .99f
                        || surface.getBackground() == null) return false;
                android.graphics.Bitmap pixel = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.drawable.Drawable background = surface.getBackground();
                android.graphics.Rect bounds = new android.graphics.Rect(background.getBounds());
                background.setBounds(0, 0, 1, 1); background.draw(new android.graphics.Canvas(pixel)); background.setBounds(bounds);
                boolean opaque = android.graphics.Color.alpha(pixel.getPixel(0, 0)) == 255; pixel.recycle();
                return opaque;
            }), "Actual native subreddit status surface is not opaque", 10000);
        }
}
