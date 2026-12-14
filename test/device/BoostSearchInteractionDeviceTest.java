/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Actual native discovery list and dictionary-free system IME under controlled read-only replies. */
public final class BoostSearchInteractionDeviceTest {
    private static final String ONE = "fixture_active_one";
    private static final String TWO = "fixture_active_two";

    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "09-native-search-interactions")) {
            scope.preserveNamedPreferences("morphe_search_active_subreddits_v5l");
            context.getSharedPreferences("morphe_search_active_subreddits_v5l", 0).edit().clear().commit();
            scope.preferences.edit().putBoolean("pref_search_history_save", false)
                    .putBoolean("morphe_patch_boost_search_default_discovery", true)
                    .putBoolean("morphe_boost_search_show_active_subreddits", true)
                    .putBoolean("morphe_patch_add_boost_search_bottom_navigation", true)
                    .putBoolean("pref_bottom_navigation", true)
                    .putBoolean("pref_bottom_navigation_hide_on_scroll", false)
                    .putBoolean("morphe_boost_search_open_keyboard_on_entry", false)
                    .putInt("pref_saved_version", context.getPackageManager()
                            .getPackageInfo(context.getPackageName(), 0).versionCode).commit();
            Class<?> explore = scope.loader.loadClass("app.morphe.extension.boost.search.SearchExploreRows");
            List<Object[]> saved = new ArrayList<>();
            for (String name : new String[]{"cachedRows", "cachedEntries", "inFlight"}) {
                Field field = BoostNativeUiSupport.field(explore, name);
                saved.add(new Object[]{field, field.get(null)});
                field.set(null, name.equals("inFlight") ? false : null);
            }
            AtomicInteger mode = new AtomicInteger(0), requests = new AtomicInteger();
            CountDownLatch slowEntered = new CountDownLatch(1), slowRelease = new CountDownLatch(1);
            try {
                scope.installReadOnlyRoutes(request -> {
                    String path = java.net.URI.create(scope.url(request)).getPath();
                    if (path.startsWith("/r/popular/")) {
                        requests.incrementAndGet();
                        if (mode.get() == 0) return scope.response(request, 503, "{\"message\":\"Owned discovery failure\",\"error\":503}");
                        if (mode.get() == 2) {
                            slowEntered.countDown();
                            BoostNativeUiSupport.check(slowRelease.await(20, TimeUnit.SECONDS), "Owned slow discovery timed out");
                        }
                        return scope.response(request, 200, popular().toString());
                    }
                    if (path.startsWith("/r/" + ONE + "/about") || path.startsWith("/r/" + TWO + "/about")) {
                        return scope.response(request, 200, about(path.contains(ONE) ? ONE : TWO).toString());
                    }
                    if (path.startsWith("/r/" + ONE + "/") || path.startsWith("/r/" + TWO + "/")) {
                        return scope.response(request, 200, popular().toString());
                    }
                    if (path.contains("/search") || path.contains("autocomplete")) {
                        return scope.response(request, 200, listing(new JSONArray()).toString());
                    }
                    return null;
                });
                Activity host = scope.publicHost("Actual native Search discovery: failed retry, stale async query, cache and keyboard/rotation\n"
                        + "Fixture keyboard has no personal dictionary; search history saving disabled");
                scope.recordingReady();
                Activity caller = nativeGoTo(scope, host);
                BoostNativeUiSupport.onMain(() -> {
                    caller.startActivity(new Intent().setClassName(context,
                            "com.rubenmayayo.reddit.ui.search.SearchGenericActivity"));
                    return null;
                });
                BoostNativeUiSupport.await(() -> scope.activity(".SearchGenericActivity") != null,
                        "Actual native Search did not open", 15000);
                Activity search = scope.activity(".SearchGenericActivity");
                EditText edit = BoostNativeUiSupport.onMain(() -> (EditText)
                        BoostNativeUiSupport.field(search.getClass(), "searchEditText").get(search));
                BoostNativeUiSupport.await(() -> requests.get() > 0
                                && !(Boolean) BoostNativeUiSupport.field(explore, "inFlight").get(null),
                        "Failed discovery did not complete recoverably", 20000);
                scope.event("actual-native-discovery-failure-recoverable");
                mode.set(1);
                BoostNativeUiSupport.onMain(() -> { edit.setText("fixture"); edit.setText(""); return null; });
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                BoostNativeUiSupport.text(search.getWindow().getDecorView(), ONE) != null),
                        "Clearing query did not retry and render actual native discovery rows", 20000);
                scope.event("actual-native-active-community-rows-rendered-after-retry");
                if (scope.record) Thread.sleep(2200);
                if (scope.record) Thread.sleep(2500);
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(search::hasWindowFocus),
                        "Native Search never obtained window focus", 10000);
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                            edit.requestFocus();
                            ((InputMethodManager) search.getSystemService(Context.INPUT_METHOD_SERVICE))
                                    .showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT);
                            WindowInsets insets = search.getWindow().getDecorView().getRootWindowInsets();
                            return insets != null && insets.isVisible(WindowInsets.Type.ime());
                        }),
                        "Actual fixture system keyboard did not appear", 10000);
                scope.event("actual-safe-system-ime-visible");
                mode.set(2);
                BoostNativeUiSupport.field(explore, "cachedRows").set(null, null);
                BoostNativeUiSupport.field(explore, "cachedEntries").set(null, null);
                context.getSharedPreferences("morphe_search_active_subreddits_v5l", 0).edit().clear().commit();
                BoostNativeUiSupport.onMain(() -> { edit.setText("fixture"); edit.setText(""); return null; });
                BoostNativeUiSupport.check(slowEntered.await(15, TimeUnit.SECONDS), "Slow native fetch did not start");
                keyboard("fixture");
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> edit.getText().toString().equals("fixture")),
                        "Actual IME commit did not reach native Search input", 10000);
                slowRelease.countDown();
                BoostNativeUiSupport.await(() -> !(Boolean) BoostNativeUiSupport.field(explore, "inFlight").get(null),
                        "Slow discovery did not finish", 15000);
                BoostNativeUiSupport.onMain(() -> null);
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() ->
                                BoostNativeUiSupport.text(search.getWindow().getDecorView(), "Active subreddits") == null),
                        "A stale empty-query fetch overwrote the typed native query");
                scope.event("actual-ime-query-commit-and-stale-empty-result-rejection");
                if (scope.record) Thread.sleep(2000);
                mode.set(1);
                keyboard("Clear");
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                BoostNativeUiSupport.text(search.getWindow().getDecorView(), ONE) != null),
                        "Actual clear-key did not restore cached native discovery", 15000);
                scope.event("actual-ime-clear-restores-cached-native-rows");
                if (scope.record) Thread.sleep(1800);
                scope.preferences.edit().putBoolean("morphe_boost_search_show_active_subreddits", false).commit();
                BoostNativeUiSupport.onMain(() -> { edit.setText("fixture"); edit.setText(""); return null; });
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                BoostNativeUiSupport.text(search.getWindow().getDecorView(), ONE) == null),
                        "Disabled discovery remained in the native list", 8000);
                scope.event("disabled-native-discovery-restores-empty-host");
                scope.preferences.edit().putBoolean("morphe_boost_search_show_active_subreddits", true).commit();
                keyboard("fixture");
                BoostNativeUiSupport.onMain(() -> {
                    search.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                    return null;
                });
                BoostNativeUiSupport.await(() -> {
                    Activity current = scope.activity(".SearchGenericActivity");
                    return current != null && BoostNativeUiSupport.onMain(() ->
                            current.getWindow().getDecorView().getWidth() > current.getWindow().getDecorView().getHeight());
                }, "Native Search did not rotate to actual landscape", 12000);
                Activity rotated = scope.activity(".SearchGenericActivity");
                EditText rotatedEdit = BoostNativeUiSupport.onMain(() -> (EditText)
                        BoostNativeUiSupport.field(rotated.getClass(), "searchEditText").get(rotated));
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() ->
                        rotatedEdit.getText().toString().equals("fixture")), "Native query was lost after rotation");
                scope.event("native-search-landscape-retains-query-and-navigation");
                if (scope.record) Thread.sleep(2500);
                BoostNativeUiSupport.onMain(() -> { rotated.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); return null; });
                if (scope.record) Thread.sleep(1500);
                BoostNativeUiSupport.await(() -> {
                    Activity a = scope.activity(".SearchGenericActivity");
                    return a != null && BoostNativeUiSupport.onMain(() -> a.getWindow().getDecorView().getHeight()
                            > a.getWindow().getDecorView().getWidth());
                }, "Native Search did not return to portrait", 10000);
                Activity portraitSearch = scope.activity(".SearchGenericActivity");
                EditText portraitInput = BoostNativeUiSupport.onMain(() -> (EditText)
                        BoostNativeUiSupport.field(portraitSearch.getClass(), "searchEditText").get(portraitSearch));
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                    portraitInput.requestFocus();
                    ((InputMethodManager) portraitSearch.getSystemService(Context.INPUT_METHOD_SERVICE))
                            .showSoftInput(portraitInput, 0);
                    return portraitSearch.getWindow().getDecorView().getRootWindowInsets().isVisible(WindowInsets.Type.ime());
                }), "Safe keyboard did not reopen after native Search rotation", 10000);
                keyboard("Search");
                BoostNativeUiSupport.await(() -> scope.activity(".SearchSubmissionsActivity") != null,
                        "Actual IME Search action did not open native result listing", 12000);
                Activity results = scope.activity(".SearchSubmissionsActivity");
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(results::hasWindowFocus),
                        "Native result listing never focused", 10000);
                scope.event("actual-safe-ime-search-action-native-result-listing");
                if (scope.record) Thread.sleep(1800);
                PatchedditInstrumentation.instance.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
                BoostNativeUiSupport.await(() -> {
                    Activity a = scope.activity(".GoToGenericActivity");
                    return a != null && BoostNativeUiSupport.onMain(a::hasWindowFocus);
                }, "Native result Back did not return to its actual Go To caller", 12000);
                Activity returned = scope.activity(".GoToGenericActivity");
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> {
                    int id = context.getResources().getIdentifier("bottom_navigation_view", "id", context.getPackageName());
                    View bar = returned.findViewById(id);
                    android.view.Menu menu = (android.view.Menu) scope.loader
                            .loadClass("app.morphe.extension.boost.navigation.BoostNativeNavigation")
                            .getMethod("menu", View.class).invoke(null, bar);
                    int subs = context.getResources().getIdentifier("item_subs", "id", context.getPackageName());
                    return menu.findItem(subs).isChecked();
                }), "Returning from actual native results lost Go To's source tab selection");
                scope.event("actual-native-result-back-preserves-goto-source-selection-no-duplicate-route");
                if (scope.record) Thread.sleep(1600);
                BoostNativeUiSupport.onMain(() -> {
                    returned.startActivity(new Intent().setClassName(context,
                            "com.rubenmayayo.reddit.ui.search.SearchGenericActivity"));
                    return null;
                });
                BoostNativeUiSupport.await(() -> {
                    Activity reopened = scope.activity(".SearchGenericActivity");
                    return reopened != null && BoostNativeUiSupport.onMain(() ->
                            BoostNativeUiSupport.text(reopened.getWindow().getDecorView(), ONE) != null);
                }, "Native blank Search did not restore cached discovery on reopen", 12000);
                scope.event("actual-native-search-reopen-renders-cached-owned-discovery");
                if (scope.record) Thread.sleep(1800);
            } finally {
                slowRelease.countDown();
                BoostNativeUiSupport.await(() -> !(Boolean) BoostNativeUiSupport.field(explore, "inFlight").get(null),
                        "Discovery worker still active during rollback", 20000);
                BoostNativeUiSupport.onMain(() -> null);
                for (Object[] item : saved) ((Field) item[0]).set(null, item[1]);
            }
        }
    }

            private static Activity nativeGoTo(BoostNativeUiSupport scope, Activity source) throws Exception {
                Class<?> subscription = scope.loader.loadClass("com.rubenmayayo.reddit.models.reddit.SubscriptionViewModel");
                ArrayList<Object> owned = new ArrayList<>();
                for (String name : new String[]{"fixture_goto_one", "fixture_goto_two", "fixture_goto_three"}) {
                    owned.add(subscription.getConstructor(String.class).newInstance(name));
                }
                android.app.Application.ActivityLifecycleCallbacks privacy = new android.app.Application.ActivityLifecycleCallbacks() {
                    public void onActivityCreated(Activity a, Bundle b) {
                        if (!a.getClass().getName().endsWith(".GoToGenericActivity")) return;
                        a.getWindow().getDecorView().getViewTreeObserver().addOnPreDrawListener(() -> {
                            try {
                                Field items = BoostNativeUiSupport.field(a.getClass(), "C");
                                if (items.get(a) != owned) {
                                    items.set(a, owned);
                                    a.getClass().getMethod("h1", String.class).invoke(a, "fixture");
                                }
                                View list = (View) BoostNativeUiSupport.field(a.getClass(), "mRecyclerView").get(a);
                                sanitizeSearchText(list);
                            } catch (Exception failure) { throw new RuntimeException("Owned Go To list setup failed", failure); }
                            return true;
                        });
                    }
                    public void onActivityStarted(Activity a) {}
                    public void onActivityResumed(Activity a) {}
                    public void onActivityPaused(Activity a) {}
                    public void onActivityStopped(Activity a) {}
                    public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                    public void onActivityDestroyed(Activity a) {}
                };
                scope.register(privacy);
                    BoostNativeUiSupport.onMain(() -> {
                        source.startActivity(new Intent().setClassName(scope.context, "com.rubenmayayo.reddit.ui.search.GoToGenericActivity")
                                .putExtra("keyboard_visible", false));
                        return null;
                    });
                    BoostNativeUiSupport.await(() -> scope.activity(".GoToGenericActivity") != null,
                            "Actual native Go To did not open", 10000);
                    Activity goTo = scope.activity(".GoToGenericActivity");
                    EditText input = BoostNativeUiSupport.onMain(() -> (EditText)
                            BoostNativeUiSupport.field(goTo.getClass(), "searchEditText").get(goTo));
                    BoostNativeUiSupport.onMain(() -> { input.setText("fixture"); return null; });
                    BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                            BoostNativeUiSupport.text(goTo.getWindow().getDecorView(), "fixture_goto_one") != null),
                            "Native Go To did not render the controlled native subscription rows", 10000);
                    BoostNativeUiSupport.onMain(() -> {
                        input.requestFocus();
                        ((InputMethodManager) goTo.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(input, 0);
                        return null;
                    });
                    BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                    goTo.getWindow().getDecorView().getRootWindowInsets().isVisible(WindowInsets.Type.ime())),
                            "Actual native Go To keyboard not visible", 10000);
                    scope.event("actual-native-goto-controlled-rows-keyboard-visible");
                    if (scope.record) Thread.sleep(2200);
                    BoostNativeUiSupport.onMain(() -> { goTo.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE); return null; });
                    BoostNativeUiSupport.await(() -> {
                        Activity a = scope.activity(".GoToGenericActivity");
                        return a != null && BoostNativeUiSupport.onMain(() -> a.getWindow().getDecorView().getWidth()
                                > a.getWindow().getDecorView().getHeight());
                    }, "Actual native Go To did not rotate", 12000);
                    Activity landscape = scope.activity(".GoToGenericActivity");
                    scope.event("actual-native-goto-landscape-with-safe-keyboard-and-rows");
                    if (scope.record) Thread.sleep(2200);
                    BoostNativeUiSupport.onMain(() -> { landscape.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); return null; });
                    BoostNativeUiSupport.await(() -> {
                        Activity a = scope.activity(".GoToGenericActivity");
                        return a != null && BoostNativeUiSupport.onMain(() -> a.getWindow().getDecorView().getHeight()
                                > a.getWindow().getDecorView().getWidth());
                    }, "Actual Go To did not restore portrait", 10000);
                    if (scope.record) Thread.sleep(1200);
                    return scope.activity(".GoToGenericActivity");
            }

            private static void sanitizeSearchText(View root) {
                if (root instanceof android.widget.TextView) {
                    android.widget.TextView view = (android.widget.TextView) root;
                    String text = view.getText().toString();
                    if (!text.isBlank() && !text.contains("fixture_goto_") && !text.equals("Subreddits")
                            && !text.equals("Subscriptions")) view.setText("Private row excluded");
                }
                if (root instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) root).getChildCount(); i++) {
                    sanitizeSearchText(((android.view.ViewGroup) root).getChildAt(i));
                }
            }
    static void keyboard(String label) throws Exception {
        var automation = PatchedditInstrumentation.instance.getUiAutomation();
        AccessibilityServiceInfo info = automation.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        automation.setServiceInfo(info);
        BoostNativeUiSupport.await(() -> {
            for (AccessibilityWindowInfo window : automation.getWindows()) {
                if (window.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null) continue;
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(label);
                for (AccessibilityNodeInfo node : nodes) {
                    if (label.contentEquals(node.getText()) && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                }
            }
            return false;
        }, "Own dictionary-free IME button unavailable: " + label, 8000);
    }

    private static JSONObject popular() throws Exception {
        JSONArray posts = new JSONArray();
        for (String name : new String[]{ONE, TWO}) posts.put(new JSONObject().put("kind", "t3").put("data",
                new JSONObject().put("id", "zpf" + (name.equals(ONE) ? "111" : "222"))
                        .put("name", name.equals(ONE) ? "t3_zpf111" : "t3_zpf222")
                        .put("title", "Public fixture active community").put("author", "fixture_author")
                        .put("subreddit", name).put("score", 10).put("num_comments", 20)
                        .put("created_utc", System.currentTimeMillis() / 1000)
                        .put("url", "https://www.reddit.com/r/" + name + "/").put("over_18", false)));
        return listing(posts);
    }

    private static JSONObject about(String name) throws Exception {
        return new JSONObject().put("kind", "t5").put("data", new JSONObject().put("id", name)
                .put("name", "t5_" + name).put("display_name", name).put("display_name_prefixed", "r/" + name)
                .put("url", "/r/" + name + "/").put("title", "Controlled native discovery community")
                .put("subscribers", 12345).put("accounts_active", 23).put("public_description", "Public fixture")
                .put("description", "Controlled fixture").put("created_utc", 1577836800L)
                .put("over18", false).put("subreddit_type", "public").put("icon_img", "").put("key_color", "#0080ff"));
    }

    private static JSONObject listing(JSONArray rows) throws Exception {
        return new JSONObject().put("kind", "Listing").put("data", new JSONObject().put("children", rows)
                .put("after", JSONObject.NULL).put("before", JSONObject.NULL).put("modhash", ""));
    }
}
