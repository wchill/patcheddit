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
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/** Actual Inbox/Profile hosts with owned network replies, body privacy cover and no live writes. */
public final class BoostInboxProfileUiDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "32-41-native-hosts")) {
            scope.isolateHistory();
            scope.preferences.edit().putBoolean("pref_bottom_navigation", true)
                    .putBoolean("pref_bottom_navigation_hide_on_scroll", false)
                    .putBoolean("morphe_boost_prefer_high_refresh_rate", true)
                    .putBoolean("morphe_patch_anchor_boost_snackbars_above_bottom_navigation", true).commit();
            AtomicBoolean unavailable = new AtomicBoolean();
            String empty = BoostHistorySwipeDeviceTest.listing(new JSONArray()).toString();
            String about = new JSONObject().put("kind", "t2").put("data", new JSONObject()
                    .put("name", "fixture_profile").put("id", "zpfixture")
                    .put("created_utc", 1577836800L).put("created", 1577836800L)
                    .put("link_karma", 0).put("comment_karma", 0).put("is_gold", false)
                    .put("is_mod", false).put("is_friend", false).put("is_employee", false)
                    .put("has_verified_email", false).put("over_18", false)
                    .put("icon_img", "").put("snoovatar_img", "")).toString();
            scope.installReadOnlyRoutes(request -> {
                String path = java.net.URI.create(scope.url(request)).getPath();
                if (path.contains("/message")) return scope.response(request, 200, empty);
                if (path.startsWith("/user/")) {
                    if (unavailable.get()) return scope.response(request, 403, "{\"error\":403,\"message\":\"Forbidden\"}");
                    return scope.response(request, 200, path.endsWith("/about") || path.endsWith("/about.json") ? about : empty);
                }
                return null;
            });
            Application app = (Application) context.getApplicationContext();
            Application.ActivityLifecycleCallbacks privacy = new Application.ActivityLifecycleCallbacks() {
                public void onActivityCreated(Activity a, Bundle b) {
                    if (!owned(a)) return;
                    View cover = new View(a) {
                        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                        @Override protected void onDraw(Canvas canvas) {
                            int saved = canvas.save();
                            View bar = bar(a);
                            Rect rect = new Rect();
                            if (bar != null && bar.isShown() && bar.getGlobalVisibleRect(rect)) canvas.clipOutRect(rect);
                            View tabs = named(a.getWindow().getDecorView(), "com.google.android.material.tabs.TabLayout");
                            if (tabs != null && tabs.isShown() && tabs.getGlobalVisibleRect(rect)) canvas.clipOutRect(rect);
                            if (a.getClass().getName().endsWith(".MessagesActivity")) {
                                try {
                                    View fab = (View) BoostNativeUiSupport.field(a.getClass(), "fab").get(a);
                                    if (fab != null && fab.isShown() && fab.getGlobalVisibleRect(rect)) canvas.clipOutRect(rect);
                                } catch (Exception failure) { throw new RuntimeException("Owned native FAB lookup failed", failure); }
                            }
                            View message = BoostNativeUiSupport.text(a.getWindow().getDecorView(), "Owned native Snackbar above keyboard");
                            if (message != null && message.isShown()) {
                                for (View current = message; current != null;
                                     current = current.getParent() instanceof View ? (View) current.getParent() : null) {
                                    if (current.getClass().getName().contains("SnackbarLayout")) {
                                        if (current.getGlobalVisibleRect(rect)) canvas.clipOutRect(rect);
                                        break;
                                    }
                                }
                            }
                            canvas.drawColor(Color.rgb(18, 19, 23));
                            paint.setColor(Color.WHITE); paint.setTextSize(35);
                            canvas.drawText("Public fixture · actual native " + (a.getClass().getName().endsWith(".UserActivity")
                                    ? "Profile" : "Inbox"), 28, getHeight() * .45f, paint);
                            paint.setTextSize(27);
                            canvas.drawText("Owned empty/error replies · private body excluded", 28, getHeight() * .50f, paint);
                            canvas.restoreToCount(saved);
                        }
                    };
                    cover.setElevation(90000f);
                    ((ViewGroup) a.getWindow().getDecorView()).addView(cover, new ViewGroup.LayoutParams(-1, -1));
                    a.getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(cover::invalidate);
                    Rect previousMessage = new Rect();
                    Rect previousFab = new Rect();
                    a.getWindow().getDecorView().getViewTreeObserver().addOnPreDrawListener(() -> {
                        Rect current = new Rect();
                        View text = BoostNativeUiSupport.text(a.getWindow().getDecorView(), "Owned native Snackbar above keyboard");
                        if (text != null && text.isShown()) text.getGlobalVisibleRect(current);
                        if (!previousMessage.equals(current)) { previousMessage.set(current); cover.invalidate(); }
                        if (a.getClass().getName().endsWith(".MessagesActivity")) {
                            try {
                                Rect currentFab = new Rect();
                                View fab = (View) BoostNativeUiSupport.field(a.getClass(), "fab").get(a);
                                if (fab != null && fab.isShown()) fab.getGlobalVisibleRect(currentFab);
                                if (!previousFab.equals(currentFab)) { previousFab.set(currentFab); cover.invalidate(); }
                            } catch (Exception failure) { throw new RuntimeException("Owned native FAB lookup failed", failure); }
                        }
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
            app.registerActivityLifecycleCallbacks(privacy);
            try {
                Activity host = scope.publicHost("Actual native Inbox/Profile · owned empty/error replies only");
                scope.recordingReady();
                for (String name : new String[]{"com.rubenmayayo.reddit.ui.messages.MessagesActivity",
                        "com.rubenmayayo.reddit.ui.profile.UserActivity"}) {
                    BoostNativeUiSupport.onMain(() -> {
                        host.startActivity(new Intent().setClassName(context, name).putExtra("username", "fixture_profile"));
                        return null;
                    });
                    String suffix = name.endsWith(".UserActivity") ? ".UserActivity" : ".MessagesActivity";
                    BoostNativeUiSupport.await(() -> scope.activity(suffix) != null, "Controlled native host absent: " + suffix, 12000);
                    Activity target = scope.activity(suffix);
                    BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                    target.hasWindowFocus() && bar(target) != null && bar(target).isShown() && bar(target).getHeight() > 0),
                            "Actual controlled native host bar did not become usable", 12000);
                    if (suffix.equals(".UserActivity")) {
                        BoostNativeUiSupport.check("fixture_profile".equals(BoostNativeUiSupport.field(target.getClass(), "T").get(target)),
                                "Native profile did not retain the owned username");
                        String[] routes = (String[]) BoostNativeUiSupport.field(target.getClass(), "S").get(target);
                        BoostNativeUiSupport.check(Arrays.stream(routes).noneMatch(value -> value.contains("friends") || value.contains("gilded")),
                                "Actual native profile retained removed endpoint tabs");
                        BoostNativeUiSupport.onMain(() -> {
                            Object pager = BoostNativeUiSupport.field(target.getClass(), "mViewPager").get(target);
                            pager.getClass().getMethod("setCurrentItem", int.class).invoke(pager, 1);
                            return null;
                        });
                        scope.event("actual-native-owned-profile-supported-tabs-empty-list");
                    } else scope.event("actual-native-inbox-controlled-empty-list-standard-bar");
                    if (scope.record) Thread.sleep(1800);
                    EditText input = BoostNativeUiSupport.onMain(() -> {
                        EditText edit = new EditText(target); edit.setText("Owned fixture query");
                        edit.setBackgroundColor(Color.WHITE); edit.setTextColor(Color.BLACK); edit.setElevation(100001f);
                        FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(-1, 150);
                        layout.topMargin = 300;
                        ((ViewGroup) target.getWindow().getDecorView()).addView(edit, layout);
                        edit.requestFocus(); return edit;
                    });
                    Thread.sleep(300);
                    BoostNativeUiSupport.onMain(() -> {
                        ((InputMethodManager) target.getSystemService(Context.INPUT_METHOD_SERVICE))
                                .showSoftInput(input, InputMethodManager.SHOW_FORCED);
                        return null;
                    });
                    BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                    target.getWindow().getDecorView().getRootWindowInsets().isVisible(WindowInsets.Type.ime())),
                            "Actual controlled native host IME did not open", 10000);
                    scope.event("actual-native-" + suffix + "-safe-ime-insets");
                    if (!"false".equals(args.getString("snackbar"))) {
                    BoostNativeUiSupport.onMain(() -> {
                        Class<?> snackbar = scope.loader.loadClass("com.google.android.material.snackbar.Snackbar");
                        Object message = snackbar.getMethod("j", View.class, CharSequence.class, int.class)
                                .invoke(null, input, "Owned native Snackbar above keyboard", -2);
                        snackbar.getMethod("m").invoke(message);
                        return null;
                    });
                    try {
                        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                            View text = BoostNativeUiSupport.text(target.getWindow().getDecorView(), "Owned native Snackbar above keyboard");
                            if (text == null || !text.isShown()) return false;
                            Rect visible = new Rect(), message = new Rect();
                            target.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
                            return text.getGlobalVisibleRect(message) && message.bottom <= visible.bottom + 1;
                        }), "Actual native keyboard Snackbar is outside the visible window", 8000);
                    } catch (AssertionError failure) {
                        scope.event("native-ime-snackbar-geometry " + BoostNativeUiSupport.onMain(() -> {
                            Rect visible = new Rect(), message = new Rect(), navigation = new Rect();
                            View decor = target.getWindow().getDecorView();
                            decor.getWindowVisibleDisplayFrame(visible);
                            View text = BoostNativeUiSupport.text(decor, "Owned native Snackbar above keyboard");
                            if (text != null) text.getGlobalVisibleRect(message);
                            bar(target).getGlobalVisibleRect(navigation);
                            return "visible=" + visible.flattenToString() + " message=" + message.flattenToString()
                                    + " nav=" + navigation.flattenToString() + " ime=" + decor.getRootWindowInsets()
                                    .getInsets(WindowInsets.Type.ime()).bottom;
                        }));
                        var image = BoostNativeUiSupport.window(target);
                        try (var output = new java.io.FileOutputStream(new java.io.File(context.getExternalFilesDir(null),
                                "patcheddit-native-ime-snackbar.png"))) {
                            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
                        } finally { image.recycle(); }
                        throw failure;
                    }
                    scope.event("actual-native-" + suffix + "-snackbar-visible-above-real-ime");
                    if (suffix.equals(".MessagesActivity")) {
                        View fab = (View) BoostNativeUiSupport.field(target.getClass(), "fab").get(target);
                        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                            if (!fab.isShown()) return true;
                            Rect visible = new Rect(), bounds = new Rect();
                            target.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
                            return fab.getGlobalVisibleRect(bounds) && bounds.bottom <= visible.bottom + 1;
                        }), "Actual native Inbox FAB overlaps the real keyboard after Snackbar clearance", 10000);
                        scope.event("actual-native-inbox-fab-safe-with-ime-and-clamped-snackbar visible=" + fab.isShown());
                    }
                    }
                    if (scope.record) Thread.sleep(1800);
                    BoostSearchInteractionDeviceTest.keyboard("Hide");
                    BoostNativeUiSupport.onMain(() -> { ((ViewGroup) input.getParent()).removeView(input);
                        target.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE); return null; });
                    BoostNativeUiSupport.await(() -> {
                        Activity current = scope.activity(suffix);
                        return current != null && BoostNativeUiSupport.onMain(() -> current.getWindow().getDecorView().getWidth()
                                > current.getWindow().getDecorView().getHeight() && bar(current) != null && bar(current).isShown());
                    }, "Actual controlled native host rotation lost navigation", 12000);
                    scope.event("actual-native-" + suffix + "-landscape-retains-bar");
                    Activity landscape = scope.activity(suffix);
                    if (suffix.equals(".UserActivity")) {
                        Object pager = BoostNativeUiSupport.field(landscape.getClass(), "mViewPager").get(landscape);
                        BoostNativeUiSupport.check((Integer) pager.getClass().getMethod("getCurrentItem").invoke(pager) == 1,
                                "Actual native profile lost the explicitly selected tab on lifecycle restart");
                        scope.event("actual-native-owned-profile-selected-tab-survives-rotation");
                    }
                    BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() ->
                                    landscape.getWindow().getAttributes().preferredRefreshRate == 120f
                                            && landscape.getWindow().getDecorView().getRequestedFrameRate()
                                            == View.REQUESTED_FRAME_RATE_CATEGORY_HIGH),
                            "Native high-refresh window/view hints were lost after rotation");
                    scope.event("actual-native-" + suffix + "-rotation-keeps-120hz-high-request");
                    BoostNativeUiSupport.onMain(() -> {
                        landscape.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); return null;
                    });
                    Thread.sleep(500);
                    Activity portrait = scope.activity(suffix);
                    scope.preferences.edit().putBoolean("pref_bottom_navigation", false).commit();
                    BoostNativeUiSupport.onMain(() -> {
                        scope.loader.loadClass("app.morphe.extension.boost.utils.BoostSearchBottomNavigation")
                                .getMethod("enforceMaterialOnlyVisibility", Activity.class, boolean.class)
                                .invoke(null, portrait, false);
                        return null;
                    });
                    BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> !bar(portrait).isShown()),
                            "Disabled actual host retained visible navigation");
                    scope.event("actual-native-" + suffix + "-disabled-no-stale-navigation");
                    scope.preferences.edit().putBoolean("pref_bottom_navigation", true).commit();
                    BoostNativeUiSupport.onMain(() -> {
                        scope.loader.loadClass("app.morphe.extension.boost.utils.BoostSearchBottomNavigation")
                                .getMethod("enforceMaterialOnlyVisibility", Activity.class, boolean.class)
                                .invoke(null, portrait, true);
                        return null;
                    });
                    if (suffix.equals(".MessagesActivity")) {
                        openOwnedThread(scope, portrait);
                        scope.event("actual-native-inbox-return-from-owned-message-thread-retains-bar");
                    }
                    java.util.List<String> destinations = new java.util.ArrayList<>();
                    android.app.Instrumentation.ActivityMonitor routes = new android.app.Instrumentation.ActivityMonitor() {
                        @Override public android.app.Instrumentation.ActivityResult onStartActivity(Intent intent) {
                            destinations.add(intent.getComponent() == null ? "" : intent.getComponent().getClassName());
                            return new android.app.Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
                        }
                    };
                    PatchedditInstrumentation.instance.addMonitor(routes);
                    try {
                        String destination = suffix.equals(".MessagesActivity") ? "item_profile" : "item_inbox";
                        BoostNativeUiSupport.onMain(() -> {
                            var menu = (android.view.Menu) scope.loader
                                    .loadClass("app.morphe.extension.boost.navigation.BoostNativeNavigation")
                                    .getMethod("menu", View.class).invoke(null, bar(portrait));
                            menu.performIdentifierAction(context.getResources().getIdentifier(destination, "id", context.getPackageName()), 0);
                            return null;
                        });
                        BoostNativeUiSupport.await(() -> destinations.size() == 1, "Actual native host did not route its standard tab", 4000);
                        BoostNativeUiSupport.check(destinations.get(0).endsWith(suffix.equals(".MessagesActivity")
                                        ? ".UserActivity" : ".MessagesActivity"),
                                "Actual native common-host destination differed");
                        scope.event("actual-native-" + suffix + "-standard-tab-destination-captured-once");
                    } finally { PatchedditInstrumentation.instance.removeMonitor(routes); }
                    BoostNativeUiSupport.onMain(() -> { portrait.finish(); return null; });
                }
                unavailable.set(true);
                BoostNativeUiSupport.onMain(() -> {
                    host.startActivity(new Intent().setClassName(context, "com.rubenmayayo.reddit.ui.profile.UserActivity")
                            .putExtra("username", "fixture_unavailable"));
                    return null;
                });
                BoostNativeUiSupport.await(() -> scope.activity(".UserActivity") != null
                                && BoostNativeUiSupport.onMain(() -> bar(scope.activity(".UserActivity")) != null),
                        "Unavailable owned native profile did not retain navigation", 12000);
                Thread.sleep(1500);
                Activity unavailableProfile = scope.activity(".UserActivity");
                BoostNativeUiSupport.check(!unavailableProfile.isFinishing(),
                        "Controlled unavailable profile closed instead of remaining navigable");
                scope.event("actual-native-unavailable-profile-remains-navigable");
            } finally { app.unregisterActivityLifecycleCallbacks(privacy); }
        }
    }

    private static void openOwnedThread(BoostNativeUiSupport scope, Activity caller) throws Exception {
        JSONObject data = new JSONObject().put("id", "zpmess1").put("name", "t4_zpmess1")
                .put("author", "fixture_sender").put("dest", "fixture_recipient")
                .put("subject", "Owned native message").put("body", "Owned native message body")
                .put("body_html", "<p>Owned native message body</p>").put("new", false)
                .put("was_comment", false).put("context", "").put("replies", "")
                .put("created_utc", 1577836800L).put("created", 1577836800L)
                .put("parent_id", JSONObject.NULL).put("subreddit", JSONObject.NULL)
                .put("first_message", 0).put("first_message_name", "t4_zpmess1")
                .put("distinguished", JSONObject.NULL).put("score", 0);
        Object json = scope.loader.loadClass("net.dean.jraw.util.JrawUtils").getMethod("fromString", String.class)
                .invoke(null, data.toString());
        Class<?> message = scope.loader.loadClass("net.dean.jraw.models.Message");
        Object nativeMessage = scope.loader.loadClass("net.dean.jraw.models.PrivateMessage")
                .getConstructor(scope.loader.loadClass("com.fasterxml.jackson.databind.JsonNode")).newInstance(json);
        Class<?> model = scope.loader.loadClass("com.rubenmayayo.reddit.models.reddit.MessageModel");
        Object item = model.getMethod("f", message).invoke(null, nativeMessage);
        BoostNativeUiSupport.onMain(() -> {
            caller.startActivity(new Intent().setClassName(scope.context, "com.rubenmayayo.reddit.ui.messages.thread.ThreadActivity")
                    .putExtra("message", (android.os.Parcelable) item));
            return null;
        });
        BoostNativeUiSupport.await(() -> scope.activity(".ThreadActivity") != null,
                "Actual owned native message thread did not open", 12000);
        Activity thread = scope.activity(".ThreadActivity");
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(thread::hasWindowFocus),
                "Owned native message thread did not focus", 10000);
        BoostNativeUiSupport.onMain(() -> {
            boolean found = false;
            for (var field : thread.getClass().getDeclaredFields()) {
                if (!field.getType().getName().endsWith(".ReplyFieldView")) continue;
                found = true;
                field.setAccessible(true);
                Object reply = field.get(thread);
                BoostNativeUiSupport.check("".equals(reply.getClass().getMethod("getText").invoke(reply)),
                        "Owned native thread unexpectedly loaded a nonempty reply; refusing draft-affecting Back");
            }
            BoostNativeUiSupport.check(found, "Owned native thread reply-state safeguard could not inspect the real field");
            ((InputMethodManager) thread.getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(thread.getWindow().getDecorView().getWindowToken(), 0);
            return null;
        });
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> thread.getWindow().getDecorView()
                        .getRootWindowInsets() == null || !thread.getWindow().getDecorView()
                        .getRootWindowInsets().isVisible(WindowInsets.Type.ime())),
                "Owned native thread keyboard did not hide before Back", 10000);
        scope.event("actual-native-owned-message-thread-empty-reply-no-send");
        if (scope.record) Thread.sleep(1200);
        PatchedditInstrumentation.instance.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(caller::hasWindowFocus),
                "Back from owned native message did not restore actual Inbox", 12000);
        BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> bar(caller) != null && bar(caller).isShown()),
                "Inbox bar was lost returning from its owned message thread");
    }

    private static boolean owned(Activity a) {
        return a.getClass().getName().endsWith(".MessagesActivity") || a.getClass().getName().endsWith(".UserActivity")
                || a.getClass().getName().endsWith(".ThreadActivity");
    }
    private static View bar(Activity a) {
        return a.findViewById(a.getResources().getIdentifier("bottom_navigation_view", "id", a.getPackageName()));
    }
    private static View named(View view, String name) {
        if (view.getClass().getName().equals(name)) return view;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View child = named(((ViewGroup) view).getChildAt(i), name); if (child != null) return child;
        }
        return null;
    }
}
