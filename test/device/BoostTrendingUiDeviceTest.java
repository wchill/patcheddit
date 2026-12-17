/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Real attached TrendingTodayFragment/adapter, with controlled native Reddit responses. */
public final class BoostTrendingUiDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "34-native-trending-sidebar")) {
            scope.preferences.edit().putBoolean("morphe_patch_restore_boost_sidebar_trending_today", true)
                    .putBoolean("morphe_boost_reddit_undelete_enabled", false).commit();
            AtomicInteger mode = new AtomicInteger(1);
            AtomicInteger listingRequests = new AtomicInteger();
            AtomicInteger nativeRequests = new AtomicInteger();
            JSONArray posts = new JSONArray();
            for (int i = 0; i < 7; i++) {
                int id = i == 6 ? 0 : i;
                posts.put(new JSONObject().put("kind", "t3").put("data",
                        BoostHistorySwipeDeviceTest.post("zptrend" + id)
                                .put("title", "Fixture trending " + id + (id == 5
                                        ? " long title retained safely across the real native sidebar card layout without clipping navigation" : ""))
                                .put("subreddit", "fixture_trending").put("selftext", "Controlled native trending content")
                                .put("selftext_html", "<p>Controlled native trending content</p>")));
            }
            String good = BoostHistorySwipeDeviceTest.listing(posts).toString();
            scope.installReadOnlyRoutes(request -> {
                String path = java.net.URI.create(scope.url(request)).getPath();
                if (path.contains("trending")) {
                    nativeRequests.incrementAndGet();
                    return scope.response(request, 200, "{\"subreddit_names\":[],\"trending_searches\":[],\"data\":[]}");
                }
                if (path.startsWith("/r/popular/") || path.startsWith("/r/all/")) {
                    listingRequests.incrementAndGet();
                    if (mode.get() == 0) return scope.response(request, 503, "{\"error\":503}");
                    return scope.response(request, 200, mode.get() == 2
                            ? BoostHistorySwipeDeviceTest.listing(new JSONArray()).toString() : good);
                }
                return null;
            });
            Class<?> helper = scope.loader.loadClass("app.morphe.extension.boost.sidebar.SidebarTrendingPosts");
            List<Object[]> saved = new ArrayList<>();
            for (String name : new String[]{"cachedFallback", "cachedFallbackAtMs"}) {
                Field field = BoostNativeUiSupport.field(helper, name); saved.add(new Object[]{field, field.get(null)});
                field.set(null, name.equals("cachedFallback") ? new ArrayList<>() : 0L);
            }
            try {
                Activity host = scope.publicHost("Actual native Trending today sidebar fragment\n"
                        + "Owned native posts, duplicate/long-title/cache/failure/empty and retry");
                scope.recordingReady();
                int containerId = View.generateViewId();
                Object fragment = scope.loader.loadClass("com.rubenmayayo.reddit.ui.sidebar.today.TrendingTodayFragment")
                        .getConstructor().newInstance();
                BoostNativeUiSupport.onMain(() -> {
                    FrameLayout container = new FrameLayout(host); container.setId(containerId);
                    container.setBackgroundColor(android.graphics.Color.rgb(18, 19, 23));
                    host.setContentView(container);
                    Object manager = host.getClass().getMethod("getSupportFragmentManager").invoke(host);
                    Class<?> transaction = scope.loader.loadClass("androidx.fragment.app.a");
                    var constructor = transaction.getDeclaredConstructor(scope.loader.loadClass("androidx.fragment.app.FragmentManager"));
                    constructor.setAccessible(true);
                    Object change = constructor.newInstance(manager);
                    var add = transaction.getDeclaredMethod("d", int.class, scope.loader.loadClass("androidx.fragment.app.Fragment"),
                            String.class, int.class);
                    add.setAccessible(true); add.invoke(change, container.getId(), fragment, "fixture-native-trending", 1);
                    var commit = transaction.getDeclaredMethod("g", boolean.class);
                    commit.setAccessible(true); commit.invoke(change, false);
                    return null;
                });
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                        BoostNativeUiSupport.text(host.getWindow().getDecorView(), "Fixture trending 0") != null),
                        "Actual native trending fragment did not render controlled row", 20000);
                Object adapter = BoostNativeUiSupport.field(fragment.getClass(), "c").get(fragment);
                List<?> rows = (List<?>) BoostNativeUiSupport.field(adapter.getClass(), "b").get(adapter);
                BoostNativeUiSupport.check(rows.size() == 6, "Native trending did not deduplicate owned submission IDs");
                scope.event("actual-native-trending-fragment-six-rendered-deduplicated-groups");
                if (scope.record) Thread.sleep(2500);
                List<String> destinations = new ArrayList<>();
                Instrumentation.ActivityMonitor routes = new Instrumentation.ActivityMonitor() {
                    @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                        destinations.add(intent.getComponent() == null ? intent.getAction() : intent.getComponent().getClassName());
                        return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
                    }
                };
                PatchedditInstrumentation.instance.addMonitor(routes);
                try {
                    View target = BoostNativeUiSupport.onMain(() -> BoostNativeUiSupport.text(
                            host.getWindow().getDecorView(), "Fixture trending 0"));
                    BoostNativeUiSupport.tap(target);
                    BoostNativeUiSupport.await(() -> destinations.size() > 0,
                            "Native trending click callback did not dispatch", 4000);
                    BoostNativeUiSupport.check(destinations.size() == 1, "Native trending row did not route exactly one destination");
                } finally { PatchedditInstrumentation.instance.removeMonitor(routes); }
                scope.event("actual-native-trending-row-click-routing-captured");
                View list = (View) BoostNativeUiSupport.field(fragment.getClass(), "mRecyclerView").get(fragment);
                BoostNativeUiSupport.onMain(() -> { list.scrollBy(0, 4000); return null; });
                Thread.sleep(350);
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() ->
                        BoostNativeUiSupport.text(host.getWindow().getDecorView(), "Fixture trending 5") != null),
                        "Long native trending row was not retained at end");
                scope.event("actual-native-trending-long-row-scroll-end");
                if (scope.record) Thread.sleep(2000);
                mode.set(0);
                BoostNativeUiSupport.field(helper, "cachedFallback").set(null, new ArrayList<>());
                BoostNativeUiSupport.field(helper, "cachedFallbackAtMs").setLong(null, 0);
                reload(helper, fragment);
                BoostNativeUiSupport.await(() -> rowCount(adapter) == 0,
                        "Actual native trending failure was not delivered to its empty-state adapter", 12000);
                BoostNativeUiSupport.check(!host.isFinishing(), "Native trending failure closed its host");
                scope.event("actual-native-trending-network-failure-host-remains-usable");
                if (scope.record) Thread.sleep(1500);
                mode.set(1);
                reload(helper, fragment);
                BoostNativeUiSupport.await(() -> rowCount(adapter) == 6,
                        "Actual native trending failed-request retry was not delivered", 15000);
                scope.event("actual-native-trending-failed-request-retry-delivered-six-rows");
                mode.set(2);
                BoostNativeUiSupport.field(helper, "cachedFallback").set(null, new ArrayList<>());
                BoostNativeUiSupport.field(helper, "cachedFallbackAtMs").setLong(null, 0);
                int beforeEmpty = listingRequests.get();
                reload(helper, fragment);
                BoostNativeUiSupport.await(() -> listingRequests.get() >= beforeEmpty + 2 && rowCount(adapter) == 0,
                        "Actual empty popular/all responses were not delivered to the native adapter", 12000);
                BoostNativeUiSupport.check(!host.isFinishing(), "Native empty trending result closed host");
                scope.event("actual-native-trending-empty-result-safe");
                if (scope.record) Thread.sleep(1500);
                mode.set(1);
                reload(helper, fragment);
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                        ((List<?>) BoostNativeUiSupport.field(adapter.getClass(), "b").get(adapter)).size() == 6),
                        "Native trending retry did not repopulate sidebar", 15000);
                scope.event("actual-native-trending-retry-repopulates-sidebar");
                if (scope.record) Thread.sleep(2000);
                Object oldRows = BoostNativeUiSupport.field(adapter.getClass(), "b").get(adapter);
                int beforeCache = listingRequests.get();
                reload(helper, fragment);
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                BoostNativeUiSupport.field(adapter.getClass(), "b").get(adapter) != oldRows)
                                && rowCount(adapter) == 6,
                        "Actual native trending cache delivery did not replace its adapter rows", 12000);
                BoostNativeUiSupport.check(listingRequests.get() == beforeCache, "Native cached sidebar fetched a listing again");
                scope.event("actual-native-trending-cache-reload-delivered-without-listing-request");
                scope.preferences.edit().putBoolean("morphe_patch_restore_boost_sidebar_trending_today", false).commit();
                BoostNativeUiSupport.field(helper, "cachedFallback").set(null, new ArrayList<>());
                BoostNativeUiSupport.field(helper, "cachedFallbackAtMs").setLong(null, 0);
                int beforeNative = nativeRequests.get();
                reload(helper, fragment);
                BoostNativeUiSupport.await(() -> nativeRequests.get() > beforeNative,
                        "Disabled sidebar did not invoke its retained native endpoint path", 12000);
                Thread.sleep(250);
                BoostNativeUiSupport.check(((List<?>) BoostNativeUiSupport.field(helper, "cachedFallback").get(null)).isEmpty()
                                && BoostNativeUiSupport.field(helper, "cachedFallbackAtMs").getLong(null) == 0,
                        "Disabled native sidebar still mutated the extension fallback cache");
                BoostNativeUiSupport.check(!host.isFinishing(), "Disabled sidebar closed native host");
                scope.event("actual-disabled-native-trending-keeps-host-usable");
                scope.preferences.edit().putBoolean("morphe_patch_restore_boost_sidebar_trending_today", true).commit();
                reload(helper, fragment);
                BoostNativeUiSupport.await(() -> rowCount(adapter) == 6, "Native sidebar could not re-enable", 12000);
                scope.register(new Application.ActivityLifecycleCallbacks() {
                    public void onActivityCreated(Activity a, Bundle b) {}
                    @Override public void onActivityPostCreated(Activity a, Bundle b) {
                        if (b == null || !a.getClass().getName().endsWith(".SettingsActivityCompat")) return;
                        FrameLayout container = new FrameLayout(a); container.setId(containerId);
                        container.setBackgroundColor(android.graphics.Color.rgb(18, 19, 23)); a.setContentView(container);
                    }
                    public void onActivityStarted(Activity a) {}
                    public void onActivityResumed(Activity a) {}
                    public void onActivityPaused(Activity a) {}
                    public void onActivityStopped(Activity a) {}
                    public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                    public void onActivityDestroyed(Activity a) {}
                });
                BoostNativeUiSupport.onMain(() -> { host.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE); return null; });
                BoostNativeUiSupport.await(() -> {
                    Activity rotated = scope.activity(".SettingsActivityCompat");
                    return rotated != null && BoostNativeUiSupport.onMain(() ->
                            rotated.getWindow().getDecorView().getWidth() > rotated.getWindow().getDecorView().getHeight()
                                    && BoostNativeUiSupport.text(rotated.getWindow().getDecorView(), "Fixture trending 0") != null);
                }, "Actual native sidebar rows did not survive host rotation/recreation", 12000);
                scope.event("actual-native-trending-rotation-recreates-rendered-owned-rows");
                Activity rotated = scope.activity(".SettingsActivityCompat");
                View rotatedList = BoostNativeUiSupport.onMain(() -> findRecycler(rotated.getWindow().getDecorView()));
                BoostNativeUiSupport.check(rotatedList != null, "Rotated native sidebar lost its RecyclerView");
                boolean scrollable = BoostNativeUiSupport.onMain(() -> rotatedList.canScrollVertically(1));
                for (int i = 0; i < 5 && BoostNativeUiSupport.onMain(() -> rotatedList.canScrollVertically(1)); i++) {
                    android.graphics.Rect rect = BoostNativeUiSupport.windowBounds(rotated, rotatedList);
                    BoostNativeUiSupport.swipe(rect.exactCenterX(), rect.top + rect.height() * .8f,
                            rect.exactCenterX(), rect.top + rect.height() * .2f, 300, null);
                }
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> {
                    View last = BoostNativeUiSupport.text(rotated.getWindow().getDecorView(), "Fixture trending 5");
                    android.graphics.Rect row = new android.graphics.Rect(), visible = new android.graphics.Rect();
                    rotated.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
                    return last != null && last.getGlobalVisibleRect(row) && row.bottom <= visible.bottom + 1
                            && row.right <= visible.right + 1;
                }), "Actual rotated sidebar last long row overlaps system controls");
                scope.event("actual-native-sidebar-landscape-final-row-clear-physical-scroll-needed=" + scrollable);
                if (scope.record) Thread.sleep(1800);
            } finally { for (Object[] item : saved) ((Field) item[0]).set(null, item[1]); }
        }
    }

    private static int rowCount(Object adapter) throws Exception {
        return BoostNativeUiSupport.onMain(() ->
                ((List<?>) BoostNativeUiSupport.field(adapter.getClass(), "b").get(adapter)).size());
    }
    private static void reload(Class<?> helper, Object fragment) throws Exception {
        BoostNativeUiSupport.onMain(() -> { helper.getMethod("triggerLoad", Object.class).invoke(null, fragment); return null; });
    }
    private static View findRecycler(View view) {
        if (view.getClass().getName().equals("androidx.recyclerview.widget.RecyclerView")) return view;
        if (view instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) view).getChildCount(); i++) {
            View child = findRecycler(((android.view.ViewGroup) view).getChildAt(i)); if (child != null) return child;
        }
        return null;
    }
}
