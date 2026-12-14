/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Actual native drawer adapter/last-row/footer and native feed hide-on-scroll behavior. */
public final class BoostDrawerInteractionDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "14-native-drawer-scroll")) {
            scope.preferences.edit().putBoolean("pref_bottom_navigation", true)
                    .putBoolean("pref_bottom_navigation_hide_on_scroll", !"true".equals(args.getString("footer-only")))
                    .putBoolean("pref_subscriptions_drawer", true).putBoolean("pref_subscriptions_only_casual", false)
                    .putBoolean("morphe_boost_reddit_undelete_enabled", false)
                    .putBoolean("morphe_boost_imgur_undelete_enabled", false)
                    .putInt("pref_saved_version", context.getPackageManager()
                            .getPackageInfo(context.getPackageName(), 0).versionCode).commit();
            JSONArray posts = new JSONArray();
            for (int i = 0; i < 50; i++) posts.put(new JSONObject().put("kind", "t3").put("data",
                    BoostHistorySwipeDeviceTest.post("zpf" + i).put("title", "Fixture feed row " + i)
                            .put("selftext", "Controlled native scrolling row").put("selftext_html", "<p>Controlled native scrolling row</p>")));
            boolean feedEnd = "true".equals(args.getString("feed-end"));
            int filteredPages = Integer.parseInt(args.getString("filtered-pages", "0"));
            boolean autoAdvance = !"false".equals(args.getString("auto-advance"));
            AtomicInteger listingCalls = new AtomicInteger();
            if (filteredPages > 0) {
                var rules = scope.preferences.edit();
                for (String key : scope.preferences.getAll().keySet()) if (key.startsWith("morphe_feed_filter_")) rules.remove(key);
                rules.putString("morphe_feed_filter_post_title", "Fixture filtered page")
                        .putBoolean("morphe_patch_auto_load_next_page_after_filtered_results", autoAdvance).commit();
            }
            JSONObject page = BoostHistorySwipeDeviceTest.listing(posts);
            if (feedEnd) page.getJSONObject("data").put("after", "fixture_next");
            String listing = page.toString();
            scope.installReadOnlyRoutes(request -> {
                String path = java.net.URI.create(scope.url(request)).getPath();
                if (path.contains("/hot") || path.contains("/best") || path.contains("/new")
                        || path.contains("/top") || path.equals("/") || path.equals("/.json")) {
                    if (filteredPages > 0 && !path.contains("/r/fixture_drawer_00/"))
                        return scope.response(request, 200, BoostHistorySwipeDeviceTest.listing(new JSONArray()).toString());
                    int number = listingCalls.incrementAndGet();
                    if (number <= filteredPages) {
                        JSONArray hidden = new JSONArray();
                        for (int i = 0; i < 10; i++) hidden.put(new JSONObject().put("kind", "t3").put("data",
                                BoostHistorySwipeDeviceTest.post("zpfilter" + number + i)
                                        .put("title", "Fixture filtered page " + number + " row " + i)));
                        JSONObject skipped = BoostHistorySwipeDeviceTest.listing(hidden);
                        skipped.getJSONObject("data").put("after", "true".equals(args.getString("end-filtered"))
                                ? JSONObject.NULL : "true".equals(args.getString("duplicate-cursor"))
                                ? "fixture_same" : "fixture_filtered_" + number);
                        return scope.response(request, 200, skipped.toString());
                    }
                    return scope.response(request, 200, feedEnd && scope.url(request).contains("after=fixture_next")
                            ? BoostHistorySwipeDeviceTest.listing(new JSONArray()).toString() : listing);
                }
                if (path.contains("/subreddits/") || path.contains("/subscriptions")) {
                    return scope.response(request, 200, BoostHistorySwipeDeviceTest.listing(new JSONArray()).toString());
                }
                return null;
            });
            BoostNativeUiSupport.onMain(() -> {
                context.startActivity(new Intent().setClassName(context,
                        "com.rubenmayayo.reddit.ui.submissions.subreddit.MainActivity")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                return null;
            });
            BoostNativeUiSupport.await(() -> scope.activity(".MainActivity") != null, "Native root Home absent", 15000);
            Activity home = scope.activity(".MainActivity");
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                            byId(home, "material_drawer_recycler_view") != null && byId(home, "bottom_navigation_view") != null),
                    "Native drawer/bar did not initialize", 15000);
            ArrayList<Object> own = new ArrayList<>();
            Class<?> model = scope.loader.loadClass("com.rubenmayayo.reddit.models.reddit.SubscriptionViewModel");
            for (int i = 0; i < 50; i++) own.add(model.getConstructor(String.class)
                    .newInstance(String.format(java.util.Locale.ROOT, "fixture_drawer_%02d", i)));
            View list = BoostNativeUiSupport.onMain(() -> byId(home, "material_drawer_recycler_view"));
            View drawer = BoostNativeUiSupport.onMain(() -> drawerRoot(scope, list));
            View footer = BoostNativeUiSupport.onMain(() -> {
                View existing = byId(home, "material_drawer_sticky_footer");
                if (existing != null) return existing;
                Object nativeDrawer = BoostNativeUiSupport.field(home.getClass(), "c").get(home);
                Object builder = BoostNativeUiSupport.field(nativeDrawer.getClass(), "a").get(nativeDrawer);
                Object ownModel = model.getConstructor(String.class).newInstance("fixture_sticky_footer");
                java.lang.reflect.Method item = scope.loader.loadClass("ij0")
                        .getDeclaredMethod("l1", model, int.class, boolean.class);
                item.setAccessible(true);
                Object nativeItem = item.invoke(home, ownModel, 0, false);
                BoostNativeUiSupport.field(builder.getClass(), "L").set(builder, new ArrayList<>(java.util.List.of(nativeItem)));
                java.lang.reflect.Method build = scope.loader.loadClass("hk0")
                        .getDeclaredMethod("d", builder.getClass(), View.OnClickListener.class);
                build.setAccessible(true);
                build.invoke(null, builder, (View.OnClickListener) view -> {});
                return byId(home, "material_drawer_sticky_footer");
            });
            scope.event("native-drawer-structure list=" + list.getClass().getName()
                    + " drawer=" + (drawer == null ? "missing" : drawer.getClass().getName())
                    + " footer=" + (footer == null ? "missing" : footer.getClass().getName()));
            BoostNativeUiSupport.check(drawer != null && footer != null, "Native drawer/footer containers missing");
            Set<View> sanitizedImages = java.util.Collections.newSetFromMap(new WeakHashMap<>());
            BoostNativeUiSupport.onMain(() -> {
                home.getClass().getMethod("U1", ArrayList.class).invoke(home, own);
                drawer.getViewTreeObserver().addOnPreDrawListener(() -> {
                    try {
                        if (BoostNativeUiSupport.field(home.getClass(), "a").get(home) != own) {
                            home.getClass().getMethod("U1", ArrayList.class).invoke(home, own);
                        }
                        sanitize(drawer, sanitizedImages);
                    } catch (Exception failure) { throw new RuntimeException("Owned drawer UI lock failed", failure); }
                    return true;
                });
                footer.setVisibility(View.VISIBLE);
                return null;
            });
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(home::hasWindowFocus),
                    "Native Home did not get focus", 10000);
            if ("true".equals(args.getString("paging-boundary"))) {
                BoostNativeUiSupport.await(() -> listingCalls.get() >= 1, "Owned native filtered page was not requested", 10000);
                Thread.sleep(2500);
                int requests = listingCalls.get();
                Thread.sleep(600);
                BoostNativeUiSupport.check(requests == listingCalls.get() && requests <= 6,
                        "Native all-filtered pagination did not stabilize within its five-advance budget");
                if (!autoAdvance || "true".equals(args.getString("end-filtered")))
                    BoostNativeUiSupport.check(requests == 1, "Disabled/end-cursor native feed auto-advanced");
                scope.event("actual-native-filtered-page-boundary-stable requests=" + requests
                        + " auto=" + autoAdvance + " exhausted=" + args.getString("end-filtered", "false")
                        + " duplicate=" + args.getString("duplicate-cursor", "false"));
                return;
            }
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                            BoostNativeUiSupport.text(home.getWindow().getDecorView(), "Fixture feed row 0") != null),
                    "Native feed did not render its accepted controlled page", 20000);
            if (filteredPages > 0) scope.event("actual-native-all-filtered-pages-auto-advanced-without-user-scroll pages="
                    + filteredPages + " requests=" + listingCalls.get());
            scope.recordingReady();
            View bar = BoostNativeUiSupport.onMain(() -> byId(home, "bottom_navigation_view"));
            scope.event("actual-native-home-with-controlled-feed");
            float width = home.getWindow().getDecorView().getWidth();
            float height = home.getWindow().getDecorView().getHeight();
            if ("true".equals(args.getString("footer-only"))) {
                verifyFeedEnd(scope, home, bar, width, height);
                return;
            }
            for (int i = 0; i < 3; i++) {
                BoostNativeUiSupport.swipe(width * .5f, height * .78f, width * .5f, height * .28f, 450, null);
            }
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> hidden(bar)),
                    "Actual native hide-on-scroll did not hide bottom navigation", 8000);
            scope.event("actual-physical-feed-scroll-hides-navigation");
            BoostNativeUiSupport.swipe(width * .5f, height * .3f, width * .5f, height * .8f, 650, null);
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> !hidden(bar)),
                    "Reverse physical scroll did not show native navigation", 8000);
            scope.event("actual-reverse-feed-scroll-shows-navigation");
            Thread.sleep(400);
            AtomicInteger reselectionRoutes = new AtomicInteger();
            android.app.Instrumentation.ActivityMonitor reselection = new android.app.Instrumentation.ActivityMonitor() {
                @Override public android.app.Instrumentation.ActivityResult onStartActivity(Intent intent) {
                    reselectionRoutes.incrementAndGet();
                    return new android.app.Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
                }
            };
            PatchedditInstrumentation.instance.addMonitor(reselection);
            try {
                View homeItem = BoostNativeUiSupport.onMain(() -> byId(home, "item_home"));
                BoostNativeUiSupport.check(homeItem != null, "Actual native Home item absent");
                BoostNativeUiSupport.tap(homeItem);
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                visibleText(home.getWindow().getDecorView(), "Fixture feed row 0") != null),
                        "Physical native Home reselection did not return feed to top", 10000);
                BoostNativeUiSupport.check(reselectionRoutes.get() == 0, "Home reselection launched a duplicate activity");
                scope.event("physical-native-home-reselection-scrolls-top-without-duplicate-activity");
            } finally { PatchedditInstrumentation.instance.removeMonitor(reselection); }
            BoostNativeUiSupport.onMain(() -> {
                home.startActivity(new Intent().setClassName(context,
                        "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat"));
                return null;
            });
            BoostNativeUiSupport.await(() -> scope.activity(".SettingsActivityCompat") != null,
                    "Actual native public settings overlay did not open", 10000);
            Activity overlay = scope.activity(".SettingsActivityCompat");
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(overlay::hasWindowFocus),
                    "Native public overlay did not receive focus", 10000);
            BoostNativeUiSupport.onMain(() -> { overlay.finish(); return null; });
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> home.hasWindowFocus() && !hidden(bar)),
                    "Actual native Home did not resume with navigation after another host", 10000);
            scope.event("actual-native-home-resume-after-public-host-retains-single-navigation");
            if (feedEnd) verifyFeedEnd(scope, home, bar, width, height);
            for (int i = 0; i < 12; i++) {
                BoostNativeUiSupport.swipe(width * .5f, height * .3f, width * .5f, height * .85f, 180, null);
            }

            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> !hidden(bar)),
                    "Returning to top retained hidden navigation", 8000);
            scope.event("native-top-return-navigation-visible");
            if (scope.record) Thread.sleep(1500);
            BoostNativeUiSupport.onMain(() -> {
                Object controller = BoostNativeUiSupport.field(home.getClass(), "c").get(home);
                controller.getClass().getMethod("d").invoke(controller);
                return null;
            });
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                        Rect visible = new Rect();
                        return list.isShown() && list.getGlobalVisibleRect(visible)
                                && visible.width() >= list.getWidth() * .95f;
                    }),
                    "Actual native drawer did not open", 8000);
            scope.event("actual-native-drawer-open-owned-subscriptions");
            BoostNativeUiSupport.onMain(() -> {
                Object input = BoostNativeUiSupport.field(home.getClass(), "E").get(home);
                if (input instanceof android.widget.EditText) {
                    ((android.widget.EditText) input).setShowSoftInputOnFocus(false);
                    ((android.widget.EditText) input).clearFocus();
                }
                ((android.view.inputmethod.InputMethodManager) home.getSystemService(Context.INPUT_METHOD_SERVICE))
                        .hideSoftInputFromWindow(home.getWindow().getDecorView().getWindowToken(), 0);
                return null;
            });
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                WindowInsets insets = home.getWindow().getDecorView().getRootWindowInsets();
                return insets == null || !insets.isVisible(WindowInsets.Type.ime());
            }), "Native drawer IME did not hide before physical list scroll", 8000);
            for (int i = 0; i < 22 && BoostNativeUiSupport.onMain(() -> list.canScrollVertically(1)); i++) {
                Rect rect = BoostNativeUiSupport.onMain(() -> {
                    Rect visible = new Rect(); list.getGlobalVisibleRect(visible);
                    visible.intersect(1, 1, Math.round(width) - 1, Math.round(height) - 100);
                    return visible;
                });
                BoostNativeUiSupport.swipe(rect.exactCenterX(), rect.top + rect.height() * .78f,
                        rect.exactCenterX(), rect.top + rect.height() * .23f, 220, null);
            }
            View last = BoostNativeUiSupport.onMain(() -> BoostNativeUiSupport.text(drawer, "fixture_drawer_49"));
            BoostNativeUiSupport.check(last != null, "Native drawer did not scroll to actual final controlled row");
            Thread.sleep(350);
            Rect lastRect = BoostNativeUiSupport.windowBounds(home, last);
            Rect footerRect = BoostNativeUiSupport.windowBounds(home, footer);
            int systemInset = BoostNativeUiSupport.onMain(() -> home.getWindow().getDecorView()
                    .getRootWindowInsets().getInsets(WindowInsets.Type.navigationBars()).bottom);
            int bottom = home.getWindow().getDecorView().getHeight() - systemInset;
            BoostNativeUiSupport.check(footerRect.bottom <= bottom + 2, "Native sticky footer overlaps system navigation");
            BoostNativeUiSupport.check(lastRect.bottom <= Math.min(bottom, footerRect.top) + 2,
                    "Final actual drawer row overlaps sticky footer/navigation");
            AtomicInteger clicked = new AtomicInteger();
            BoostNativeUiSupport.onMain(() -> { ((ViewGroup) footer).getChildAt(0).setOnClickListener(v -> clicked.incrementAndGet()); return null; });
            BoostNativeUiSupport.tap(((ViewGroup) footer).getChildAt(0));
            BoostNativeUiSupport.await(() -> clicked.get() == 1, "Native footer click callback not dispatched", 3000);
            BoostNativeUiSupport.check(clicked.get() == 1, "Actual native sticky footer safe target was not tappable");
            scope.event("actual-drawer-final-row-and-sticky-footer-clear-and-tappable");
            if (scope.record) Thread.sleep(2800);
            scope.preferences.edit().putBoolean("pref_bottom_navigation", false).commit();
            BoostNativeUiSupport.onMain(() -> {
                home.getClass().getMethod("Y1", boolean.class).invoke(home, false);
                return null;
            });
            Thread.sleep(350);
            BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> hidden(bar)), "Disabled native bar remained visible");
            scope.event("drawer-with-native-navigation-disabled-no-orphan-bar");
            if (scope.record) Thread.sleep(2200);
        }
    }

    private static void verifyFeedEnd(BoostNativeUiSupport scope, Activity home, View bar, float width, float height) throws Exception {
        View decor = home.getWindow().getDecorView();
        for (int i = 0; i < 16; i++) {
            View end = BoostNativeUiSupport.onMain(() -> visibleText(decor, "You've reached the end"));
            if (end != null && BoostNativeUiSupport.onMain(end::isShown)) break;
            BoostNativeUiSupport.swipe(width * .5f, height * .8f, width * .5f, height * .24f, 260, null);
        }
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
            View end = visibleText(decor, "You've reached the end");
            return end != null && end.isShown() && end.getGlobalVisibleRect(new Rect());
        }), "Actual native exhausted-list footer did not become visible", 12000);
        scope.event("actual-native-paginator-exhaustion-renders-end-footer");
        scope.preferences.edit().putBoolean("pref_bottom_navigation_hide_on_scroll", false).commit();
        BoostNativeUiSupport.onMain(() -> {
            scope.loader.loadClass("app.morphe.extension.boost.navigation.BoostNativeNavigation")
                    .getMethod("applyHideOnScroll", View.class, boolean.class).invoke(null, bar, true);
            return null;
        });
        Thread.sleep(500);
        BoostNativeUiSupport.swipe(width * .5f, height * .8f, width * .5f, height * .3f, 500, null);
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
            View label = visibleText(decor, "You've reached the end");
            return !hidden(bar) && bar.getTranslationY() == 0f && label != null && label.isShown();
        }), "Actual native footer/bar were not both visible with hide-on-scroll disabled", 8000);
        View end = BoostNativeUiSupport.onMain(() -> visibleText(decor, "You've reached the end"));
        Rect endRect = BoostNativeUiSupport.windowBounds(home, end);
        Rect barRect = BoostNativeUiSupport.windowBounds(home, bar);
        scope.event("native-end-footer-geometry message=" + endRect.flattenToString()
                + " bar=" + barRect.flattenToString() + " bar-height=" + bar.getHeight()
                + " translation=" + bar.getTranslationY() + " message-visible=" + end.isShown());
        if (endRect.bottom > barRect.top + 1) {
            android.graphics.Bitmap image = BoostNativeUiSupport.window(home);
            try (var output = new java.io.FileOutputStream(new java.io.File(scope.context.getExternalFilesDir(null),
                    "patcheddit-native-footer-overlap.png"))) {
                image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
            } finally { image.recycle(); }
        }
        BoostNativeUiSupport.check(endRect.bottom <= barRect.top + 1,
                "Actual native feed footer overlaps visible bottom navigation");
        View lastPost = BoostNativeUiSupport.onMain(() -> visibleText(decor, "Fixture feed row 49"));
        BoostNativeUiSupport.check(lastPost != null
                        && BoostNativeUiSupport.windowBounds(home, lastPost).bottom <= endRect.top,
                "Actual final feed row is not visibly above its native end footer");
        scope.event("actual-native-end-footer-clears-visible-single-navigation-bar");
        View feedList = BoostNativeUiSupport.onMain(() -> {
            Class<?> type = scope.loader.loadClass("app.morphe.extension.boost.utils.BoostFeedEndFooter");
            var entries = (java.util.Map<?, ?>) BoostNativeUiSupport.field(type, "FOOTERS").get(null);
            for (var entry : entries.entrySet()) {
                Object footer = ((java.lang.ref.WeakReference<?>) entry.getValue()).get();
                if (footer == null) continue;
                View row = (View) BoostNativeUiSupport.field(footer.getClass(), "row").get(footer);
                for (View current = end; current != null;
                     current = current.getParent() instanceof View ? (View) current.getParent() : null)
                    if (current == row) return (View) entry.getKey();
            }
            throw new AssertionError("Native displayed footer lost its list owner");
        });
        int visiblePadding = feedList.getPaddingBottom();
        int visibleListHeight = feedList.getHeight();
        scope.preferences.edit().putBoolean("pref_bottom_navigation", false).commit();
        BoostNativeUiSupport.onMain(() -> {
            scope.loader.loadClass("app.morphe.extension.boost.utils.BoostSearchBottomNavigation")
                    .getMethod("enforceMaterialOnlyVisibility", Activity.class, boolean.class).invoke(null, home, false);
            return null;
        });
        Thread.sleep(500);
        BoostNativeUiSupport.check(!bar.isShown(), "Native end-footer navigation did not hide");
        BoostNativeUiSupport.check(feedList.getPaddingBottom() < visiblePadding || feedList.getHeight() > visibleListHeight,
                "Hidden native navigation left its old content clearance reserved");
        scope.event("actual-native-hidden-bar-releases-clearance padding=" + feedList.getPaddingBottom()
                + " height=" + feedList.getHeight());
        scope.preferences.edit().putBoolean("pref_bottom_navigation", true).commit();
        BoostNativeUiSupport.onMain(() -> {
            scope.loader.loadClass("app.morphe.extension.boost.utils.BoostSearchBottomNavigation")
                    .getMethod("enforceMaterialOnlyVisibility", Activity.class, boolean.class).invoke(null, home, true);
            return null;
        });
        Thread.sleep(500);
        BoostNativeUiSupport.swipe(width * .5f, height * .8f, width * .5f, height * .3f, 450, null);
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                        bar.isShown() && visibleText(decor, "You've reached the end") != null
                                && feedList.getPaddingBottom() == visiblePadding),
                "Native footer/nav hide-show accumulated duplicate bottom clearance", 10000);
        scope.event("actual-native-footer-navigation-hide-show-restores-exact-single-padding=" + visiblePadding);
        if (scope.record) Thread.sleep(1800);
        View refresh = BoostNativeUiSupport.onMain(() -> visibleText(decor, "Refresh"));
        BoostNativeUiSupport.check(refresh != null, "Actual exhausted-feed Refresh control absent");
        BoostNativeUiSupport.tap(refresh);
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
            View label = visibleText(decor, "You've reached the end");
            return label == null || !label.isShown();
        }), "Actual native refresh left stale exhausted-feed footer", 12000);
        scope.event("actual-native-footer-refresh-removes-stale-end-state");
        scope.preferences.edit().putBoolean("pref_bottom_navigation_hide_on_scroll", true).commit();
        BoostNativeUiSupport.onMain(() -> {
            scope.loader.loadClass("app.morphe.extension.boost.navigation.BoostNativeNavigation")
                    .getMethod("applyHideOnScroll", View.class, boolean.class).invoke(null, bar, true);
            return null;
        });
    }

    private static View visibleText(View root, String text) {
        if (root instanceof TextView && ((TextView) root).getText().toString().contains(text)
                && root.isShown() && root.getGlobalVisibleRect(new Rect())) return root;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            View child = visibleText(((ViewGroup) root).getChildAt(i), text); if (child != null) return child;
        }
        return null;
    }

    private static View byId(Activity activity, String name) {
        return activity.findViewById(activity.getResources().getIdentifier(name, "id", activity.getPackageName()));
    }
    private static View drawerRoot(BoostNativeUiSupport scope, View child) throws Exception {
        Class<?> drawer = scope.loader.loadClass("androidx.drawerlayout/widget/DrawerLayout".replace('/', '.'));
        View current = child;
        while (current.getParent() instanceof View) {
            if (drawer.isInstance(current.getParent())) return current;
            current = (View) current.getParent();
        }
        return null;
    }
    private static void sanitize(View root, Set<View> images) {
        if (root instanceof TextView) {
            TextView label = (TextView) root;
            String text = label.getText().toString();
            if (!text.isBlank() && !text.contains("fixture_") && !text.startsWith("Fixture sticky")
                    && !Set.of("Home", "All", "Popular", "History", "Saved", "Settings", "Subscriptions",
                    "Favorites", "Multireddits", "Search", "Profile", "Messages", "Patcheddit").contains(text)) {
                label.setText("Private header excluded");
            }
        }
        if (root instanceof ImageView && images.add(root)) ((ImageView) root).setImageDrawable(
                new android.graphics.drawable.ColorDrawable(Color.GRAY));
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            sanitize(((ViewGroup) root).getChildAt(i), images);
        }
    }
    private static View navigationButton(View root) {
        if (root instanceof ImageButton && root.getContentDescription() != null
                && root.getContentDescription().toString().toLowerCase(java.util.Locale.ROOT).contains("drawer")) return root;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            View result = navigationButton(((ViewGroup) root).getChildAt(i)); if (result != null) return result;
        }
        return null;
    }
    private static boolean hidden(View view) {
        Rect rect = new Rect();
        return view.getVisibility() != View.VISIBLE || !view.getGlobalVisibleRect(rect) || rect.height() < 5
                || view.getTranslationY() >= view.getHeight() - 2;
    }
}
