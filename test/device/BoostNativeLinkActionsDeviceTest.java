/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Actual native URL actions; OS clipboard access requires explicit harmless-clipboard authorization. */
public final class BoostNativeLinkActionsDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        boolean systemCopyAuthorized = "true".equals(args.getString("copy-system-authorized"));
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "02-37-native-link-actions")) {
            scope.preferences.edit().putBoolean("morphe_patch_show_strip_query_parameters_option", true)
                    .putBoolean("morphe_boost_strip_query_parameters_default", false)
                    .putBoolean("morphe_patch_add_archive_links_to_context_menu", true)
                    .putBoolean("morphe_boost_archive_strip_query_parameters", false)
                    .putString("pref_comments_inline_media_mode", "never").commit();
            for (String service : new String[]{"wayback", "archive_is", "wallhop", "smry", "removepaywall", "freedium", "unwall"})
                scope.preferences.edit().putBoolean("morphe_boost_archive_" + service, true).commit();
            scope.isolateHistory();
            Activity host = scope.publicHost(systemCopyAuthorized
                    ? "Authorized native OS Copy · generated public URLs only\nNo initial clipboard read; no browser or external app opened"
                    : "Native long-press menu and captured ACTION_SEND\nNo clipboard, browser or external app is opened");
            List<String> shared = new ArrayList<>();
            List<String> archives = new ArrayList<>();
            Instrumentation.ActivityMonitor monitor = new Instrumentation.ActivityMonitor() {
                @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                    if (intent.getComponent() != null && intent.getComponent().getClassName()
                            .equals("com.rubenmayayo.reddit.ui.comments.CommentsActivity")) return null;
                    if (Intent.ACTION_CHOOSER.equals(intent.getAction())) intent = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (intent != null && Intent.ACTION_SEND.equals(intent.getAction()))
                        shared.add(intent.getStringExtra(Intent.EXTRA_TEXT));
                    if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null)
                        archives.add(intent.getDataString());
                    return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
                }
            };
            PatchedditInstrumentation.instance.addMonitor(monitor);
            try {
                String url = "https://example.com/image.png?fixture=a%2Fb#part";
                String id = "zplink0";
                org.json.JSONObject post = BoostHistorySwipeDeviceTest.post(id)
                        .put("selftext", "Controlled native link fixture")
                        .put("selftext_html", "<p><a href=\"" + url + "\">Controlled image URL</a></p>");
                String response = new org.json.JSONArray()
                        .put(BoostHistorySwipeDeviceTest.listing(new org.json.JSONArray()
                                .put(new org.json.JSONObject().put("kind", "t3").put("data", post))))
                        .put(BoostHistorySwipeDeviceTest.listing(new org.json.JSONArray())).toString();
                scope.installReadOnlyRoutes(request -> scope.url(request).contains("/comments/" + id)
                        ? scope.response(request, 200, response) : null);
                BoostNativeUiSupport.onMain(() -> {
                    Object model = BoostNativeModelViews.parse(scope, post, false);
                    scope.loader.loadClass("xy1").getMethod("l", Activity.class, model.getClass()).invoke(null, host, model);
                    return null;
                });
                BoostNativeUiSupport.await(() -> scope.activity(".CommentsActivity") != null,
                        "Actual native controlled link post did not open", 10000);
                Activity comments = scope.activity(".CommentsActivity");
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> BoostNativeUiSupport.text(
                                comments.getWindow().getDecorView(), "Controlled image URL") instanceof TextView),
                        "Actual native post link did not bind", 12000);
                TextView link = (TextView) BoostNativeUiSupport.onMain(() -> BoostNativeUiSupport.text(
                        comments.getWindow().getDecorView(), "Controlled image URL"));
                scope.recordingReady();
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> link.getLayout() != null),
                        "Actual native link not laid out", 8000);
                float[] point = BoostNativeUiSupport.onMain(() -> {
                    int[] xy = new int[2]; link.getLocationOnScreen(xy);
                    int offset = link.getText().toString().indexOf("Controlled image URL") + 3;
                    return new float[]{xy[0] + link.getTotalPaddingLeft() + link.getLayout().getPrimaryHorizontal(offset),
                            xy[1] + link.getTotalPaddingTop() + link.getLayout().getLineBaseline(0) - 5};
                });
                long down = SystemClock.uptimeMillis();
                MotionEvent press = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, point[0], point[1], 0);
                PatchedditInstrumentation.instance.sendPointerSync(press); press.recycle();
                Thread.sleep(950);
                MotionEvent up = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, point[0], point[1], 0);
                PatchedditInstrumentation.instance.sendPointerSync(up); up.recycle();
                BoostNativeUiSupport.await(() -> menu() != null, "Physical native long press did not open its menu", 8000);
                scope.event("physical-native-link-long-press-opens-real-menu");
                if (scope.record) Thread.sleep(2000);
                View originalMenu = menu();
                Object originalCallback = BoostNativeUiSupport.field(originalMenu.getClass(), "c").get(originalMenu);
                Object nativeMenu = BoostNativeUiSupport.field(originalCallback.getClass(), "a").get(originalCallback);
                String[] prefixes = {"https://web.archive.org/web/", "https://archive.is/", "https://wallhop.io/",
                        "https://smry.ai/", "https://www.removepaywall.com/search?url=", "https://freedium-mirror.cfd/", "https://unwall.app/"};
                for (int service = 0; service < prefixes.length; service++) {
                    View root = reopen(nativeMenu, url);
                    List<?> options = (List<?>) BoostNativeUiSupport.field(root.getClass(), "b").get(root);
                    List<?> services = null;
                    for (Object option : options) {
                        Object children = BoostNativeUiSupport.field(option.getClass(), "F").get(option);
                        if (children instanceof List<?> && ((List<?>) children).size() == 7
                                && BoostNativeUiSupport.field(((List<?>) children).get(0).getClass(), "a")
                                .getInt(((List<?>) children).get(0)) == 101) services = (List<?>) children;
                    }
                    BoostNativeUiSupport.check(services != null, "Physical native archive submenu lacks seven enabled services");
                    List<?> submenu = services;
                    BoostNativeUiSupport.onMain(() -> { root.getClass().getMethod("setMenuOptions", List.class).invoke(root, submenu); return null; });
                    if (scope.record) Thread.sleep(700);
                    Object choice = services.get(service);
                    Object callback = BoostNativeUiSupport.field(root.getClass(), "c").get(root);
                    int before = archives.size();
                    BoostNativeUiSupport.onMain(() -> { callback.getClass().getMethod("a", choice.getClass()).invoke(callback, choice); return null; });
                    BoostNativeUiSupport.await(() -> archives.size() > before, "Native archive action did not dispatch", 4000);
                    BoostNativeUiSupport.check(archives.get(before).equals(prefixes[service] + url),
                            "Actual native archive service changed the source query/fragment");
                }
                scope.event("seven-actual-native-archive-actions-captured-full-encoded-source-query-fragment");
                for (boolean strip : new boolean[]{false, true}) {
                    View view = BoostNativeUiSupport.onMain(() -> {
                        ((android.app.Dialog) BoostNativeUiSupport.field(nativeMenu.getClass(), "b").get(nativeMenu)).dismiss();
                        nativeMenu.getClass().getMethod("b", String.class).invoke(nativeMenu, url);
                        return menu();
                    });
                    Object callback = BoostNativeUiSupport.field(view.getClass(), "c").get(view);
                    List<?> options = (List<?>) BoostNativeUiSupport.field(view.getClass(), "b").get(view);
                    Object share = null, toggle = null;
                    for (Object option : options) {
                        int optionId = BoostNativeUiSupport.field(option.getClass(), "a").getInt(option);
                        if (optionId == 2) share = option;
                        if (optionId == 108) toggle = option;
                    }
                    BoostNativeUiSupport.check(share != null && toggle != null, "Native link menu lacks share/query actions");
                    var click = callback.getClass().getMethod("a", share.getClass()); click.setAccessible(true);
                    Object selected = toggle;
                    if (strip) BoostNativeUiSupport.onMain(() -> { click.invoke(callback, selected); return null; });
                    if (strip && scope.record) Thread.sleep(1500);
                    int before = shared.size();
                    Object selectedShare = share;
                    BoostNativeUiSupport.onMain(() -> { click.invoke(callback, selectedShare); return null; });
                    BoostNativeUiSupport.await(() -> shared.size() > before, "Native share did not dispatch captured ACTION_SEND", 8000);
                    BoostNativeUiSupport.check(shared.get(before).contains(strip
                                    ? "https://example.com/image.png#part" : url),
                            "Actual native share checkbox did not preserve the requested URL");
                    scope.event("native-share-ACTION_SEND-captured-query-stripped=" + strip);
                }
                for (boolean included : new boolean[]{false, true}) {
                    scope.preferences.edit().putBoolean("morphe_patch_show_strip_query_parameters_option", included).commit();
                    View root = reopen(nativeMenu, url);
                    List<?> options = (List<?>) BoostNativeUiSupport.field(root.getClass(), "b").get(root);
                    Object share = null; boolean checkbox = false;
                    for (Object option : options) {
                        int optionId = BoostNativeUiSupport.field(option.getClass(), "a").getInt(option);
                        if (optionId == 2) share = option;
                        if (optionId == 108) checkbox = true;
                    }
                    BoostNativeUiSupport.check(checkbox == included && share != null,
                            "Native disabled/reopened query option presence is wrong");
                    if (scope.record) Thread.sleep(1000);
                    Object callback = BoostNativeUiSupport.field(root.getClass(), "c").get(root);
                    int before = shared.size(); Object selectedShare = share;
                    BoostNativeUiSupport.onMain(() -> {
                        callback.getClass().getMethod("a", selectedShare.getClass()).invoke(callback, selectedShare);
                        return null;
                    });
                    BoostNativeUiSupport.await(() -> shared.size() > before, "Native disabled/reopened Share did not dispatch", 4000);
                    BoostNativeUiSupport.check(shared.get(before).contains(url),
                            "Native disabled/reopened menu retained a previous stripping choice");
                    scope.event("actual-native-share-feature-included=" + included + "-reopen-unchecked-original-url-preserved");
                }
                if (systemCopyAuthorized) exerciseAuthorizedSystemCopy(scope, comments, nativeMenu);
                if ("true".equals(args.getString("copy"))) for (boolean strip : new boolean[]{false, true}) {
                    View view = BoostNativeUiSupport.onMain(() -> {
                        ((android.app.Dialog) BoostNativeUiSupport.field(nativeMenu.getClass(), "b").get(nativeMenu)).dismiss();
                        nativeMenu.getClass().getMethod("b", String.class).invoke(nativeMenu, url);
                        return menu();
                    });
                    Object callback = BoostNativeUiSupport.field(view.getClass(), "c").get(view);
                    List<?> options = (List<?>) BoostNativeUiSupport.field(view.getClass(), "b").get(view);
                    Object copy = null, toggle = null;
                    for (Object option : options) {
                        int optionId = BoostNativeUiSupport.field(option.getClass(), "a").getInt(option);
                        if (optionId == 3) copy = option;
                        if (optionId == 108) toggle = option;
                    }
                    BoostNativeUiSupport.check(copy != null && toggle != null, "Native copy/query actions absent");
                    var click = callback.getClass().getMethod("a", copy.getClass()); click.setAccessible(true);
                    Object selected = toggle;
                    if (strip) BoostNativeUiSupport.onMain(() -> { click.invoke(callback, selected); return null; });
                    Context owner = null;
                    for (var field : nativeMenu.getClass().getDeclaredFields()) if (Context.class.isAssignableFrom(field.getType())) {
                        field.setAccessible(true); owner = (Context) field.get(nativeMenu); break;
                    }
                    BoostNativeUiSupport.check(owner != null, "Native link menu context absent");
                    Object clipboard = owner.getSystemService(Context.CLIPBOARD_SERVICE);
                    java.lang.reflect.Field service;
                    try { service = BoostNativeUiSupport.field(clipboard.getClass(), "mService"); }
                    catch (NoSuchFieldException missing) {
                        throw new AssertionError("Clipboard service reference fields="
                                + java.util.Arrays.stream(clipboard.getClass().getDeclaredFields())
                                .map(field -> field.getName() + ":" + field.getType().getName()).toList());
                    }
                    Object original = service.get(clipboard);
                    List<String> copied = new ArrayList<>();
                    Object captured = java.lang.reflect.Proxy.newProxyInstance(service.getType().getClassLoader(),
                            new Class<?>[]{service.getType()}, (proxy, method, values) -> {
                                if (method.getName().equals("setPrimaryClip")) {
                                    for (Object value : values) if (value instanceof android.content.ClipData) {
                                        var clip = (android.content.ClipData) value;
                                        copied.add(clip.getItemAt(0).getText().toString());
                                    }
                                    return null;
                                }
                                if (method.getName().contains("PrimaryClip"))
                                    throw new AssertionError("Fixture must never read the real private clipboard");
                                return method.invoke(original, values);
                            });
                    try {
                        service.set(clipboard, captured);
                        Object selectedCopy = copy;
                        BoostNativeUiSupport.onMain(() -> { click.invoke(callback, selectedCopy); return null; });
                    } finally { service.set(clipboard, original); }
                    BoostNativeUiSupport.check(copied.equals(List.of(strip ? "https://example.com/image.png#part" : url)),
                            "Actual native copy path did not capture the requested query policy");
                    scope.event("native-copy-service-write-intercepted-private-clipboard-untouched-stripped=" + strip);
                }
            } finally { PatchedditInstrumentation.instance.removeMonitor(monitor); }
        }
    }

    private static void exerciseAuthorizedSystemCopy(BoostNativeUiSupport scope, Activity comments,
                                                      Object originalMenu) throws Exception {
        String base = "https://example.com/patcheddit-copy/" + java.util.UUID.randomUUID();
        String encoded = "?fixture=a%2Fb&empty=#part%20one";
        String[] names = {"unchecked", "checked", "reopen-unchecked", "feature-off", "no-query", "encoded-query"};
        String[] urls = {base + "/raw" + encoded, base + "/strip" + encoded, base + "/strip" + encoded,
                base + "/disabled" + encoded, base + "/no-query#part%20one",
                base + "/encoded?value=%252F%26%3D&blank=#fragment%2Fkept"};
        boolean[] included = {true, true, true, false, true, true};
        boolean[] strip = {false, true, false, false, true, true};
        android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                comments.getSystemService(Context.CLIPBOARD_SERVICE);
        java.util.concurrent.atomic.AtomicInteger changes = new java.util.concurrent.atomic.AtomicInteger();
        android.content.ClipboardManager.OnPrimaryClipChangedListener listener = changes::incrementAndGet;
        BoostNativeUiSupport.onMain(() -> { clipboard.addPrimaryClipChangedListener(listener); return null; });
        Object previous = originalMenu;
        try {
            for (int index = 0; index < names.length; index++) {
                int current = index;
                boolean queryOption = included[index] && java.net.URI.create(urls[index]).getRawQuery() != null;
                scope.preferences.edit().putBoolean("morphe_patch_show_strip_query_parameters_option", included[index]).commit();
                Object old = previous;
                BoostNativeUiSupport.onMain(() -> {
                    ((android.app.Dialog) BoostNativeUiSupport.field(old.getClass(), "b").get(old)).dismiss();
                    if (current == 2) old.getClass().getMethod("b", String.class).invoke(old, urls[current]);
                    else scope.loader.loadClass("k32").getMethod("a", Context.class, String.class)
                            .invoke(null, comments, urls[current]);
                    return null;
                });
                BoostNativeUiSupport.await(() -> menu() != null && menu().isShown(),
                        "Authorized native Copy menu did not open", 8000);
                View view = menu();
                Object callback = BoostNativeUiSupport.field(view.getClass(), "c").get(view);
                previous = BoostNativeUiSupport.field(callback.getClass(), "a").get(callback);
                List<?> options = (List<?>) BoostNativeUiSupport.field(view.getClass(), "b").get(view);
                boolean copyPresent = false, togglePresent = false;
                for (Object option : options) {
                    int id = BoostNativeUiSupport.field(option.getClass(), "a").getInt(option);
                    copyPresent |= id == 3; togglePresent |= id == 108;
                }
                BoostNativeUiSupport.check(copyPresent && togglePresent == queryOption,
                        "Authorized native Copy/query option presence is wrong");
                if (strip[index] && queryOption) {
                    View toggle = BoostNativeUiSupport.onMain(() -> BoostNativeUiSupport.text(view, "Strip query parameters"));
                    BoostNativeUiSupport.check(toggle != null, "Actual native strip-query row missing");
                    BoostNativeUiSupport.tap(toggle);
                }
                if (scope.record) Thread.sleep(1200);
                int before = changes.get();
                View copy = BoostNativeUiSupport.onMain(() -> BoostNativeUiSupport.text(view, "Copy link"));
                BoostNativeUiSupport.check(copy != null, "Actual native Copy row missing");
                BoostNativeUiSupport.tap(copy);
                // Never inspect the previous clip: read only after the actual native action reports a new write.
                BoostNativeUiSupport.await(() -> changes.get() > before,
                        "Native Copy did not notify an actual OS clipboard write", 8000);
                BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(comments::hasWindowFocus),
                        "Native caller did not regain focus for generated-clip verification", 8000);
                String expected = strip[index] ? urls[index].replaceFirst("\\?[^#]*", "") : urls[index];
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> {
                    android.content.ClipData clip = clipboard.getPrimaryClip();
                    return clip != null && clip.getItemCount() == 1
                            && clip.getDescription().hasMimeType("text/plain")
                            && expected.contentEquals(clip.getItemAt(0).getText());
                }), "Generated native OS Copy result mismatched (clipboard contents withheld)");
                scope.event("actual-native-os-copy-verified case=" + names[index] + " strip-query=" + (strip[index] && queryOption)
                        + " exact-generated-url=true changed-listener=true mime=text/plain");
                if (scope.record) Thread.sleep(1200);
            }
            scope.event("authorized-os-copy-complete six-cases no-initial-clipboard-read final-clip=generated-public-fixture-url");
        } finally {
            BoostNativeUiSupport.onMain(() -> { clipboard.removePrimaryClipChangedListener(listener); return null; });
        }
    }

    private static View reopen(Object nativeMenu, String url) throws Exception {
        return BoostNativeUiSupport.onMain(() -> {
            ((android.app.Dialog) BoostNativeUiSupport.field(nativeMenu.getClass(), "b").get(nativeMenu)).dismiss();
            nativeMenu.getClass().getMethod("b", String.class).invoke(nativeMenu, url);
            return menu();
        });
    }

    private static View menu() throws Exception {
        return BoostNativeUiSupport.onMain(() -> {
            Class<?> type = Class.forName("android.view.WindowManagerGlobal");
            Object manager = type.getMethod("getInstance").invoke(null);
            List<?> windows = (List<?>) BoostNativeUiSupport.field(type, "mViews").get(manager);
            for (int i = windows.size() - 1; i >= 0; i--) {
                View found = find((View) windows.get(i)); if (found != null) return found;
            }
            return null;
        });
    }
    private static View find(View view) {
        if (view.getClass().getName().equals("com.rubenmayayo.reddit.ui.customviews.menu.MenuView")) return view;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View found = find(((ViewGroup) view).getChildAt(i)); if (found != null) return found;
        }
        return null;
    }
}
