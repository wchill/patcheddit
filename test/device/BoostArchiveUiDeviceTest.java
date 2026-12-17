/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Real native holders/menu widgets and production archive retry/rebind, with owned responses only. */
public final class BoostArchiveUiDeviceTest {
    private final Map<Map<Long, Object>, Map<Long, Object>> savedClients = new IdentityHashMap<>();
    private final AtomicInteger requests = new AtomicInteger();
    private volatile CountDownLatch entered, release;
    private volatile String archiveBody = "Archived native revision A";
    private volatile String archiveMode = "happy";
    private Class<?> retry;
    private BoostNativeUiSupport scope;
    private Activity activity;
    private LinearLayout rows;

    public static void run(Context context, Bundle args) throws Exception {
        new BoostArchiveUiDeviceTest().verify(context, args);
    }

    private void verify(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport owner = new BoostNativeUiSupport(context, args, "07-native-archive-retry-ui")) {
            scope = owner;
            retry = scope.loader.loadClass("app.morphe.extension.boost.http.reddit.ArcticShiftRetry");
            scope.preferences.edit().putBoolean("morphe_boost_reddit_undelete_enabled", true)
                    .putBoolean("morphe_patch_automatically_undelete_reddit_content", true)
                    .putBoolean("morphe_patch_log_exceptions", false)
                    .putString("morphe_boost_arctic_shift_base_url", "https://archive.patcheddit.fixture/api/").commit();
            installArchiveClient();
            try {
                scope.installReadOnlyRoutes(request -> {
                    if (!scope.url(request).contains("/api/info")) return null;
                    Object url = scope.loader.loadClass("okhttp3.Request").getMethod("url").invoke(request);
                    String fullname = (String) url.getClass().getMethod("queryParameter", String.class).invoke(url, "id");
                    JSONObject fresh = data(fullname.substring(3), "Fresh native Reddit revision")
                            .put("score", 31).put("author", "fixture_current_author");
                    return scope.response(request, 200, BoostHistorySwipeDeviceTest.listing(new JSONArray()
                            .put(new JSONObject().put("kind", "t1").put("data", fresh))).toString());
                });
                activity = scope.publicHost("Actual native archived-content badges and Reload/Refresh menu interaction\n"
                        + "Owned archive replies; native account/session and all real posts untouched");
                scope.recordingReady();
                page("Actual native removal badges");
                Class<?> utils = scope.loader.loadClass("app.morphe.extension.boost.http.reddit.RedditApiUtils");
                Class<?> http = scope.loader.loadClass("app.morphe.extension.shared.archive.HttpUtils");
                String[][] reasons = {
                        {"content_takedown", "legal", "[removed]", "\uD83D\uDE93"},
                        {"reddit", "", "[removed]", "\uD83E\uDD16"},
                        {"anti_evil_ops", "", "[removed]", "\uD83D\uDC7F"},
                        {"copyright_takedown", "", "[removed]", "\u00A9\uFE0F"},
                        {"moderator", "", "[removed]", "\uD83E\uDDF9"},
                        {"", "", "[deleted]", "\uD83D\uDDD1"}};
                for (int i = 0; i < reasons.length; i++) {
                    String[] reason = reasons[i];
                    JSONObject raw = data(scope.freshThingId(), reason[2])
                            .put("removed_by_category", reason[0]).put("removal_reason", reason[1]);
                    Object node = http.getMethod("getJsonFromString", String.class).invoke(null, raw.toString());
                    utils.getMethod("setRemovalEmoji", node.getClass()).invoke(null, node);
                    BoostNativeModelViews.Bound nativeRow = bind(new JSONObject(node.toString()));
                    BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                                    allText(nativeRow.root).contains(reason[3])),
                            "Actual native removal reason badge absent: case " + i, 8000);
                }
                scope.event("all-six-actual-native-removal-reason-badges-rendered");
                if (scope.record) Thread.sleep(3500);
                page("Actual native Reload -> archived content -> Refresh from Reddit");
                BoostNativeModelViews.Bound row = bind(data(scope.freshThingId(), "[removed]").put("removed_by_category", "moderator"));
                Object reload = option(row);
                showAndTap(row, reload);
                awaitIdle();
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> allText(row.root).contains(archiveBody)),
                        "Production reload did not rebind actual native body");
                scope.event("actual-native-reload-menu-and-archived-body-rebind");
                if (scope.record) Thread.sleep(2300);
                Object refresh = option(row);
                BoostNativeUiSupport.check(refresh.getClass().getName().endsWith("$RefreshOption"),
                        "Loaded native row did not expose actual Refresh option");
                showAndTap(row, refresh);
                awaitIdle();
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() ->
                                allText(row.root).contains("Fresh native Reddit revision")),
                        "Actual native Refresh did not show fresh controlled Reddit data");
                scope.event("actual-native-refresh-menu-and-fresh-body-rebind");
                if (scope.record) Thread.sleep(2500);
                page("Concurrent retry and recycled native holder");
                BoostNativeModelViews.Bound concurrent = bind(data(scope.freshThingId(), "[removed]"));
                entered = new CountDownLatch(1); release = new CountDownLatch(1);
                int before = requests.get();
                showAndTap(concurrent, option(concurrent));
                BoostNativeUiSupport.check(entered.await(10, TimeUnit.SECONDS), "Owned concurrent archive request did not start");
                Object pending = option(concurrent);
                BoostNativeUiSupport.check(!BoostNativeUiSupport.field(pending.getClass(), "D").getBoolean(pending),
                        "Loading native row did not disable duplicate menu action");
                BoostNativeUiSupport.onMain(() -> {
                    retry.getMethod("onClick", Object.class, scope.loader.loadClass("com.rubenmayayo.reddit.ui.customviews.menu.MenuOption"))
                            .invoke(null, concurrent.holder, pending);
                    return null;
                });
                BoostNativeUiSupport.check(requests.get() == before + 1, "Duplicate retry issued another request");
                JSONObject newer = data(scope.freshThingId(), "Newer native row after recycle");
                Object replacement = BoostNativeModelViews.parse(scope, newer, true);
                BoostNativeUiSupport.onMain(() -> {
                    concurrent.method.invoke(concurrent.holder, replacement, false, false, true, concurrent.glide);
                    return null;
                });
                release.countDown(); awaitIdle();
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() ->
                                allText(concurrent.root).contains("Newer native row after recycle")
                                        && !allText(concurrent.root).contains("Archived native revision")),
                        "Stale retry repainted a recycled native holder");
                scope.event("duplicate-retry-coalesced-and-stale-recycled-holder-not-repainted");
                if (scope.record) Thread.sleep(2800);
                entered = null; release = null;
                page("Native live text-only archive replacement preserves live fields");
                JSONObject live = data(scope.freshThingId(), "Current live text").put("score", 7)
                        .put("saved", true).put("likes", false).put("author", "fixture_live_author")
                        .put("removed_by_category", JSONObject.NULL);
                BoostNativeModelViews.Bound bodyOnly = bind(live);
                archiveBody = "Archived text-only replacement";
                showAndTap(bodyOnly, option(bodyOnly));
                awaitIdle();
                String snapshot = (String) bodyOnly.model.getClass().getMethod("morpheArchiveRetryJson").invoke(bodyOnly.model);
                JSONObject updated = new JSONObject(snapshot);
                BoostNativeUiSupport.check(updated.getString("body").equals(archiveBody)
                                && updated.getString("author").equals("fixture_live_author")
                                && updated.getInt("score") == 7 && updated.getBoolean("saved")
                                && !updated.getBoolean("likes"),
                        "Text-only replacement overwrote live author/vote/save/score");
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> allText(bodyOnly.root).contains(archiveBody)),
                        "Native text-only replacement was not rendered");
                scope.event("native-text-only-replacement-rendered-live-fields-preserved");
                if (scope.record) Thread.sleep(3000);
                var automation = PatchedditInstrumentation.instance.getUiAutomation();
                java.util.concurrent.atomic.AtomicBoolean missingToast = new java.util.concurrent.atomic.AtomicBoolean();
                java.util.concurrent.atomic.AtomicBoolean failureToast = new java.util.concurrent.atomic.AtomicBoolean();
                automation.setOnAccessibilityEventListener(event -> {
                    if (event.getEventType() != android.view.accessibility.AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) return;
                    for (CharSequence text : event.getText()) {
                        if (text != null && text.toString().contains("Content is not available from Arctic Shift")) missingToast.set(true);
                        if (text != null && text.toString().contains("Could not load from Arctic Shift. Try again.")) failureToast.set(true);
                    }
                });
                Field cooldown = BoostNativeUiSupport.field(scope.loader.loadClass(
                        "app.morphe.extension.shared.archive.arcticshift.ArcticShift"), "lastFailureNanos");
                Object originalCooldown = cooldown.get(null);
                try {
                    for (String mode : new String[]{"empty", "error", "timeout"}) {
                        archiveMode = mode; cooldown.set(null, 0L);
                        missingToast.set(false); failureToast.set(false);
                        page("Actual native Reload failure path · " + mode);
                        BoostNativeModelViews.Bound failure = bind(data(scope.freshThingId(), "[removed]"));
                        showAndTap(failure, option(failure));
                        awaitIdle();
                        boolean visualToastReview = "true".equals(args.getString("toast-visual"));
                        if (visualToastReview) Thread.sleep(6500);
                        else BoostNativeUiSupport.await(() -> mode.equals("empty") ? missingToast.get() : failureToast.get(),
                                    "Native Reload did not show its distinct missing/error outcome: " + mode, 12000);
                        BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> allText(failure.root).contains("[removed]")),
                                "Failed native archive retry invented replacement text");
                        scope.event("actual-native-reload-" + mode + "-original-body-preserved-toast="
                                + (visualToastReview ? "PENDING_VISUAL_REVIEW" : "ACCESSIBILITY_VERIFIED"));
                        if (scope.record) Thread.sleep(1500);
                    }
                } finally {
                    cooldown.set(null, originalCooldown);
                    automation.setOnAccessibilityEventListener(null);
                    archiveMode = "happy";
                }
            } finally {
                if (release != null) release.countDown();
                awaitIdle();
                for (var entry : savedClients.entrySet()) for (var previous : entry.getValue().entrySet()) {
                    if (previous.getValue() == null) entry.getKey().remove(previous.getKey());
                    else entry.getKey().put(previous.getKey(), previous.getValue());
                }
            }
        }
    }

    private void installArchiveClient() throws Exception {
        Class<?> interceptor = scope.loader.loadClass("okhttp3.Interceptor");
        Class<?> chain = scope.loader.loadClass("okhttp3.Interceptor$Chain");
        Object transport = Proxy.newProxyInstance(scope.loader, new Class<?>[]{interceptor}, (proxy, method, values) -> {
            if (method.getDeclaringClass() == Object.class) {
                if (method.getName().equals("toString")) return "owned archive UI transport";
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                return proxy == values[0];
            }
            Object request = chain.getMethod("request").invoke(values[0]);
            String url = scope.url(request);
            BoostNativeUiSupport.check(url.startsWith("https://archive.patcheddit.fixture/api/comments/ids"),
                    "Unexpected request in owned archive client");
            requests.incrementAndGet();
            if (archiveMode.equals("timeout")) throw new java.net.SocketTimeoutException("Owned UI fixture archive timeout");
            if (archiveMode.equals("error")) return scope.response(request, 503, "{\"error\":503}");
            CountDownLatch start = entered, wait = release;
            if (start != null && wait != null) {
                start.countDown();
                BoostNativeUiSupport.check(wait.await(15, TimeUnit.SECONDS), "Owned archive gate timed out");
            }
            Object nativeUrl = scope.loader.loadClass("okhttp3.Request").getMethod("url").invoke(request);
            String ids = (String) nativeUrl.getClass().getMethod("queryParameter", String.class).invoke(nativeUrl, "ids");
            JSONArray entries = new JSONArray();
            if (!archiveMode.equals("empty")) for (String id : ids.split(","))
                entries.put(data(id, archiveBody).put("author", "fixture_old_archive_author"));
            return scope.response(request, 200, new JSONObject().put("data", entries).toString());
        });
        Class<?> builder = scope.loader.loadClass("okhttp3.OkHttpClient$Builder");
        Object client = builder.getConstructor().newInstance();
        builder.getMethod("addInterceptor", interceptor).invoke(client, transport);
        client = builder.getMethod("build").invoke(client);
        Class<?> http = scope.loader.loadClass("app.morphe.extension.shared.archive.HttpUtils");
        for (String name : new String[]{"timeoutClients", "streamingTimeoutClients"}) {
            @SuppressWarnings("unchecked") Map<Long, Object> map = (Map<Long, Object>) BoostNativeUiSupport.field(http, name).get(null);
            Map<Long, Object> original = new HashMap<>();
            for (long timeout : new long[]{10000, 15000, 20000}) { original.put(timeout, map.get(timeout)); map.put(timeout, client); }
            savedClients.put(map, original);
        }
    }

    private Object option(BoostNativeModelViews.Bound row) throws Exception {
        return BoostNativeUiSupport.onMain(() -> {
            ArrayList<Object> options = new ArrayList<>();
            retry.getMethod("addMenuOption", Object.class, List.class).invoke(null, row.holder, options);
            BoostNativeUiSupport.check(options.size() == 1, "Native row does not expose exactly one archive action");
            return options.get(0);
        });
    }

    private void showAndTap(BoostNativeModelViews.Bound row, Object option) throws Exception {
        Object[] controls = BoostNativeUiSupport.onMain(() -> {
            Class<?> type = scope.loader.loadClass("com.rubenmayayo.reddit.ui.customviews.menu.MenuView");
            View view = (View) type.getConstructor(Context.class).newInstance(activity);
            type.getMethod("setMenuOptions", List.class).invoke(view, List.of(option));
            Class<?> callback = BoostNativeUiSupport.field(type, "c").getType();
            Dialog dialog = new Dialog(activity);
            Object listener = Proxy.newProxyInstance(scope.loader, new Class<?>[]{callback}, (proxy, method, values) -> {
                if (values != null && values.length == 1 && values[0] == option) {
                    retry.getMethod("onClick", Object.class, option.getClass().getSuperclass().getSuperclass())
                            .invoke(null, row.holder, option);
                    dialog.dismiss();
                }
                return null;
            });
            type.getMethod("setCallback", callback).invoke(view, listener);
            dialog.setContentView(view); dialog.show();
            return new Object[]{dialog, view};
        });
        if (scope.record) Thread.sleep(1800);
        String title = (String) BoostNativeUiSupport.field(option.getClass(), "z").get(option);
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
            View target = BoostNativeUiSupport.text((View) controls[1], title);
            return target != null && target.hasWindowFocus() && target.getWidth() > 0 && target.getHeight() > 0;
        }), "Native archive dialog did not complete its window layout", 8000);
        View target = BoostNativeUiSupport.onMain(() -> BoostNativeUiSupport.text((View) controls[1], title));
        BoostNativeUiSupport.check(target != null, "Native archive menu label was not rendered");
        BoostNativeUiSupport.tap(target);
    }

    private BoostNativeModelViews.Bound bind(JSONObject data) throws Exception {
        return BoostNativeUiSupport.onMain(() -> BoostNativeModelViews.bind(scope, activity, rows,
                BoostNativeModelViews.parse(scope, data, true), true, false));
    }

    private void page(String title) throws Exception {
        BoostNativeUiSupport.onMain(() -> {
            ScrollView scroll = new ScrollView(activity); rows = new LinearLayout(activity);
            rows.setOrientation(LinearLayout.VERTICAL); rows.setPadding(24, 80, 24, 24); rows.setBackgroundColor(Color.WHITE);
            TextView heading = new TextView(activity); heading.setText("Public fixture: 07-native-archive-retry-ui\n" + title);
            heading.setTextColor(Color.BLACK); heading.setTextSize(19); rows.addView(heading);
            scroll.addView(rows); activity.setContentView(scroll); return null;
        });
    }

    private static JSONObject data(String id, String body) throws Exception {
        return BoostHistorySwipeDeviceTest.comment("zparchive").getJSONObject("data")
                .put("id", id).put("name", "t1_" + id).put("body", body).put("body_html", "<p>" + body + "</p>")
                .put("author", "fixture_author").put("author_fullname", "t2_fixture").put("score", 7)
                .put("saved", false).put("likes", JSONObject.NULL).put("depth", 0);
    }

    private void awaitIdle() throws Exception {
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() ->
                        ((java.util.Set<?>) BoostNativeUiSupport.field(retry, "loading").get(null)).isEmpty()),
                "Production archive retry did not settle", 20000);
    }

    private static String allText(View root) {
        StringBuilder text = new StringBuilder(root instanceof TextView ? ((TextView) root).getText() : "");
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) text.append('\n').append(allText(group.getChildAt(i)));
        }
        return text.toString();
    }
}
