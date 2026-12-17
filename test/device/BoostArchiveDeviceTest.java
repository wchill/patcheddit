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
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Production archive interceptors with owned upstream replies and rollback-scoped archive-only clients. */
@SuppressWarnings("deprecation")
public final class BoostArchiveDeviceTest {
    private ClassLoader loader;
    private Activity activity;
    private LinearLayout rows;
    private boolean record;
    private final String[] mode = {"happy"};
    private int archiveCalls;
    private byte[] image;
    private String activePost;
    private boolean redirectCase, gifCase;
    private byte[] animated;

    public static void run(Context context, Bundle args) throws Exception {
        new BoostArchiveDeviceTest().verify(context, args);
    }

    private void verify(Context context, Bundle args) throws Exception {
        loader = context.getClassLoader();
        record = "true".equals(args.getString("record"));
        boolean imgur = "06-imgur-restore".equals(args.getString("case"));
        redirectCase = "true".equals(args.getString("redirect"));
        gifCase = "true".equals(args.getString("gif"));
        String setting = imgur ? "morphe_boost_imgur_undelete_enabled" : "morphe_boost_reddit_undelete_enabled";
        String master = imgur ? "morphe_patch_automatically_undelete_imgur_images"
                : "morphe_patch_automatically_undelete_reddit_content";
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        Map<String, ?> before = prefs.getAll();
        String base = "morphe_boost_arctic_shift_base_url";
        Map<Map<Long, Object>, Map<Long, Object>> saved = new java.util.IdentityHashMap<>();
        Map<Field, Object> cooldowns = new HashMap<>();
        try {
            check(prefs.edit().putBoolean(setting, true).putBoolean(master, true)
                    .putString(base, "https://archive.patcheddit.fixture/api/")
                    .commit(), "Could not configure archive-only fixtures");
            Bitmap bitmap = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.BLUE);
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, png);
            bitmap.recycle();
            image = png.toByteArray();
            if (gifCase) try (var input = PatchedditInstrumentation.instance.getContext().getAssets().open("inline-animation.gif")) {
                animated = input.readAllBytes();
            }
            Object archiveClient = client(this::archiveReply, null);
            Class<?> http = type("app.morphe.extension.shared.archive.HttpUtils");
            for (String name : new String[]{"timeoutClients", "streamingTimeoutClients"}) {
                Field field = http.getDeclaredField(name); field.setAccessible(true);
                @SuppressWarnings("unchecked") Map<Long, Object> clients = (Map<Long, Object>) field.get(null);
                Map<Long, Object> previous = new HashMap<>();
                for (long timeout : new long[]{10000, 15000, 20000}) {
                    previous.put(timeout, clients.get(timeout));
                    clients.put(timeout, archiveClient);
                }
                saved.put(clients, previous);
            }
            for (String name : new String[]{"arcticshift.ArcticShift", "wayback.WaybackMachine"}) {
                Field field = type("app.morphe.extension.shared.archive." + name).getDeclaredField("lastFailureNanos");
                field.setAccessible(true); cooldowns.put(field, field.get(null));
            }
            activity = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                    .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            onMain(() -> {
                ScrollView scroll = new ScrollView(activity);
                rows = new LinearLayout(activity);
                rows.setOrientation(LinearLayout.VERTICAL);
                rows.setPadding(24, 24, 24, 24);
                rows.setBackgroundColor(Color.WHITE);
                scroll.addView(rows); activity.setContentView(scroll);
                label("Public fixture: " + (imgur ? "06-imgur-restore" : "07-reddit-undelete"));
                label("Production interceptors; synthetic responses only; no native auth/session replaced");
                return null;
            });
            if (record) Thread.sleep(8000);
            if (imgur) images(context, prefs, setting);
            else reddit(context, prefs, setting);
            Bundle result = new Bundle();
            result.putString("stream", "PASS " + (imgur ? "Imgur/album Wayback" : "Reddit post/comment Arctic Shift")
                    + " production recovery, empty/error fail-open, cache/gate/live-state boundaries; "
                    + "only archive-client timeout buckets temporarily scoped and restored\n");
            PatchedditInstrumentation.instance.sendStatus(0, result);
            if (record) Thread.sleep(3000);
        } finally {
            for (var entry : saved.entrySet()) for (var previous : entry.getValue().entrySet()) {
                if (previous.getValue() == null) entry.getKey().remove(previous.getKey());
                else entry.getKey().put(previous.getKey(), previous.getValue());
            }
            for (var entry : cooldowns.entrySet()) entry.getKey().set(null, entry.getValue());
            if (activity != null) onMain(() -> { activity.finish(); return null; });
            SharedPreferences.Editor restore = prefs.edit();
            for (String key : new String[]{setting, master, base}) {
                Object value = before.get(key);
                if (value == null) restore.remove(key);
                else if (value instanceof Boolean) restore.putBoolean(key, (Boolean) value);
                else restore.putString(key, (String) value);
            }
            check(restore.commit(), "Could not restore archive preferences");
        }
    }

    private void images(Context context, SharedPreferences prefs, String setting) throws Exception {
        String id = freeId(context), album = freeId(context);
        String url = "https://i.imgur.com/" + id + ".png";
        Object interceptor = type("app.morphe.extension.boost.http.imgur.ImgurUndeleteInterceptor")
                .getConstructor().newInstance();
        diagnostic(interceptor);
        Object client = client(request -> reply(request, 404, "image/png", new byte[0]), interceptor);
        byte[] restored = execute(client, url);
        Bitmap decoded = BitmapFactory.decodeByteArray(restored, 0, restored.length);
        check(decoded != null && decoded.getPixel(20, 20) == Color.BLUE,
                "Archived image bytes were not restored; archive request count=" + archiveCalls);
        onMain(() -> {
            ImageView view = new ImageView(activity); view.setImageBitmap(decoded);
            rows.addView(view, new LinearLayout.LayoutParams(-1, 420));
            label("Happy: deleted synthetic Imgur image restored and decoded");
            return null;
        });
        int calls = archiveCalls;
        check(execute(client, url).length > 0 && archiveCalls == calls + 1,
                "Restored image did not reuse its cached archived URL");
        String api = "https://api.imgur.com/3/album/" + album;
        JSONObject data = new JSONObject(new String(execute(client, api), StandardCharsets.UTF_8)).getJSONObject("data");
        check(data.getInt("images_count") == 1 && data.getJSONArray("images").getJSONObject(0)
                .getString("link").contains("web.archive.org/web/"), "Album API was not restored");
        calls = archiveCalls;
        execute(client, api);
        check(archiveCalls == calls + 1, "Cached album did not fetch its archived page directly");
        Object existing = client(request -> reply(request, 200, "image/png", image), interceptor);
        calls = archiveCalls;
        check(execute(existing, "https://i.imgur.com/" + freeId(context) + ".png").length == image.length
                && archiveCalls == calls, "Existing successful image unnecessarily contacted an archive");
        showNativeImage(context, client, url);
        if (gifCase) {
            mode[0] = "gif";
            byte[] gif = execute(client, "https://i.imgur.com/" + freeId(context) + ".gif");
            android.graphics.drawable.Drawable drawable = android.graphics.ImageDecoder.decodeDrawable(
                    android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(gif)));
            check(drawable instanceof android.graphics.drawable.AnimatedImageDrawable,
                    "Production restored GIF did not decode as a native animated drawable");
            onMain(() -> {
                ImageView view = new ImageView(activity); view.setImageDrawable(drawable);
                rows.addView(view, new LinearLayout.LayoutParams(-1, 420));
                ((android.graphics.drawable.AnimatedImageDrawable) drawable).start();
                label("Actual restored synthetic GIF decoded and animated by Android; no live image host");
                ((ScrollView) rows.getParent()).fullScroll(android.view.View.FOCUS_DOWN);
                return null;
            });
            check(((android.graphics.drawable.AnimatedImageDrawable) drawable).isRunning(), "Restored native GIF did not animate");
            if (record) Thread.sleep(2000);
            onMain(() -> { ((android.graphics.drawable.AnimatedImageDrawable) drawable).stop(); return null; });
            mode[0] = "happy";
        }
        if (redirectCase) redirectAlbum(context, interceptor);
        onMain(() -> { label("Album API restored one image; image/album replay used archived content URLs without a new CDX lookup"); return null; });
        if (record) Thread.sleep(2000);
        mode[0] = "empty";
        check(executeStatus(client, "https://i.imgur.com/" + freeId(context) + ".png") == 404,
                "Missing archive did not preserve original image 404");
        mode[0] = "error";
        check(executeStatus(client, "https://i.imgur.com/" + freeId(context) + ".png") == 404,
                "Archive error did not fail open to original image response");
        resetFailureCooldowns();
        mode[0] = "timeout";
        calls = archiveCalls;
        check(executeStatus(client, "https://i.imgur.com/" + freeId(context) + ".png") == 404
                        && archiveCalls > calls, "Actual archive timeout did not preserve original image failure");
        resetFailureCooldowns();
        mode[0] = "corrupt";
        byte[] corrupt = execute(client, "https://i.imgur.com/" + freeId(context) + ".png");
        check(BitmapFactory.decodeByteArray(corrupt, 0, corrupt.length) == null,
                "Corrupt archived bytes claimed to decode");
        check(prefs.edit().putBoolean(setting, false).commit(), "Could not disable Imgur restore");
        calls = archiveCalls;
        check(executeStatus(client, url) == 404 && archiveCalls == calls, "Disabled restore used its archive cache");
        onMain(() -> { label("Sad/edge: no snapshot, archive HTTP failure, and disabled feature preserve original response"); return null; });
    }

    private void redirectAlbum(Context context, Object restore) throws Exception {
        Class<?> interceptor = type("okhttp3.Interceptor"), chain = type("okhttp3.Interceptor$Chain");
        Class<?> requestType = type("okhttp3.Request");
        java.util.concurrent.atomic.AtomicInteger networkRequests = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicReference<String> stage = new java.util.concurrent.atomic.AtomicReference<>("not-entered");
        Object route = Proxy.newProxyInstance(loader, new Class<?>[]{interceptor}, (proxy, method, values) -> {
            if (method.getDeclaringClass() == Object.class) return method.getName().equals("hashCode")
                    ? System.identityHashCode(proxy) : method.getName().equals("toString") ? "owned album redirect" : proxy == values[0];
            Object request = chain.getMethod("request").invoke(values[0]);
            String url = requestUrl(request);
            stage.set("archive-route-entered");
            check(requestType.getMethod("header", String.class).invoke(request, "Authorization") == null
                            && requestType.getMethod("header", String.class).invoke(request, "Cookie") == null,
                    "Owned redirected album request contained credentials");
            if (url.contains("/web/timemap/json/")) {
                stage.set("cdx-owned-response");
                return reply(request, 200, "application/json",
                        "[[\"timestamp\",\"original\",\"statuscode\"],[\"20200101000000\",\"fixture\",\"200\"]]"
                                .getBytes(StandardCharsets.UTF_8));
            }
            check(url.startsWith("https://web.archive.org/web/") && url.contains("imgur.com/a/"),
                    "Unexpected request in owned album redirect test");
            Object requestBuilder = requestType.getMethod("newBuilder").invoke(request);
            requestBuilder.getClass().getMethod("url", String.class)
                    .invoke(requestBuilder, "http://127.0.0.1:18766/owned-album-start");
            stage.set("before-loopback-redirect");
            Object response;
            try {
                response = chain.getMethod("proceed", requestType)
                        .invoke(values[0], requestBuilder.getClass().getMethod("build").invoke(requestBuilder));
            } catch (java.lang.reflect.InvocationTargetException failure) {
                Throwable cause = failure.getCause();
                while (cause.getCause() != null) cause = cause.getCause();
                StringBuilder frames = new StringBuilder("owned-loopback-failure:").append(cause.getClass().getName());
                for (StackTraceElement frame : cause.getStackTrace()) frames.append("\n").append(frame);
                stage.set(frames.toString());
                throw failure.getCause();
            }
            stage.set("after-loopback-redirect");
            Object prior = type("okhttp3.Response").getMethod("priorResponse").invoke(response);
            check(prior != null && (Boolean) type("okhttp3.Response").getMethod("isRedirect").invoke(prior),
                    "Owned album fetch did not follow an actual HTTP redirect");
            Object result = response.getClass().getMethod("newBuilder").invoke(response);
            result.getClass().getMethod("request", requestType).invoke(result, request);
            Object restored = result.getClass().getMethod("build").invoke(result);
            stage.set("redirected-html-returned");
            return restored;
        });
        Object observer = Proxy.newProxyInstance(loader, new Class<?>[]{interceptor}, (proxy, method, values) -> {
            if (method.getDeclaringClass() == Object.class) return method.getName().equals("hashCode")
                    ? System.identityHashCode(proxy) : method.getName().equals("toString") ? "owned redirect observer" : proxy == values[0];
            Object request = chain.getMethod("request").invoke(values[0]);
            java.net.URI url = java.net.URI.create(requestUrl(request));
            check(url.getHost().equals("127.0.0.1") && url.getPort() == 18766,
                    "Redirected album attempted a non-loopback network destination");
            check(requestType.getMethod("header", String.class).invoke(request, "Authorization") == null
                            && requestType.getMethod("header", String.class).invoke(request, "Cookie") == null,
                    "Loopback album redirect received credentials");
            networkRequests.incrementAndGet();
            return chain.getMethod("proceed", requestType).invoke(values[0], request);
        });
        Class<?> builderType = type("okhttp3.OkHttpClient$Builder");
        Object builder = builderType.getConstructor().newInstance();
        builderType.getMethod("addInterceptor", interceptor).invoke(builder, route);
        builderType.getMethod("addNetworkInterceptor", interceptor).invoke(builder, observer);
        Object client = builderType.getMethod("build").invoke(builder);
        Map<Map<Long, Object>, Map<Long, Object>> previous = new IdentityHashMap<>();
        Class<?> http = type("app.morphe.extension.shared.archive.HttpUtils");
        try {
            for (String name : new String[]{"timeoutClients", "streamingTimeoutClients"}) {
                Field field = http.getDeclaredField(name); field.setAccessible(true);
                @SuppressWarnings("unchecked") Map<Long, Object> clients = (Map<Long, Object>) field.get(null);
                Map<Long, Object> old = new HashMap<>();
                for (long timeout : new long[]{10000, 15000, 20000}) { old.put(timeout, clients.get(timeout)); clients.put(timeout, client); }
                previous.put(clients, old);
            }
            Object upstream = client(request -> reply(request, 404, "application/json", "{}".getBytes(StandardCharsets.UTF_8)), restore);
            JSONObject root = new JSONObject(new String(execute(upstream,
                    "https://api.imgur.com/3/album/" + freeId(context)), StandardCharsets.UTF_8));
            check(root.has("data"), "Owned redirected album did not restore: stage=" + stage.get()
                    + " native-network-requests=" + networkRequests.get());
            JSONObject album = root.getJSONObject("data");
            check(album.getInt("images_count") == 1 && networkRequests.get() >= 2,
                    "Production album restore did not survive its actual owned HTTP302 follow-up");
            onMain(() -> { label("Actual loopback HTTP302→200 followed; production album restore parsed redirected HTML"); return null; });
        } finally {
            for (var entry : previous.entrySet()) for (var value : entry.getValue().entrySet()) {
                if (value.getValue() == null) entry.getKey().remove(value.getKey());
                else entry.getKey().put(value.getKey(), value.getValue());
            }
        }
    }

    private void showNativeImage(Context context, Object client, String url) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, new Bundle(), "06-native-archive-viewer")) {
            int beforeViewer = archiveCalls;
            scope.isolateHistory();
            Class<?> glide = type("com.bumptech.glide.a");
            Object instance = glide.getMethod("a", Context.class).invoke(null, context);
            Field field = glide.getDeclaredField("y"); field.setAccessible(true);
            Object registryContext = field.get(instance);
            Object registry = registryContext.getClass().getMethod("a").invoke(registryContext);
            Class<?> factory = type("com.bumptech.glide.integration.okhttp3.b$a");
            registry.getClass().getMethod("k", factory).invoke(registry,
                    factory.getConstructor(type("okhttp3.OkHttpClient")).newInstance(client));
            onMain(() -> {
                Object model = BoostNativeModelViews.parse(scope, BoostHistorySwipeDeviceTest.post("zpimage")
                        .put("url", url).put("is_self", false), false);
                BoostNativeUiSupport.field(model.getClass(), "Z").set(model, url);
                BoostNativeUiSupport.field(model.getClass(), "G0").setInt(model, 1);
                Intent intent = (Intent) type("xy1").getMethod("e", Context.class, model.getClass(), boolean.class)
                        .invoke(null, activity, model, false);
                activity.startActivity(intent);
                return null;
            });
            BoostNativeUiSupport.await(() -> nativeImageActivity(scope) != null,
                    "Actual native image viewer did not open archived URL", 12000);
            Activity viewer = nativeImageActivity(scope);
            Activity target = viewer;
            BoostNativeUiSupport.await(() -> {
                Bitmap window = BoostNativeUiSupport.window(target);
                boolean blue = window.getPixel(window.getWidth() / 2, window.getHeight() / 2) == Color.BLUE;
                window.recycle();
                return blue;
            },
                    "Actual native viewer did not decode restored archived image bytes", 15000);
            check(archiveCalls > beforeViewer, "Native image viewer bypassed the controlled production archive path");
            BoostNativeUiSupport.onMain(() -> {
                android.graphics.Insets insets = viewer.getWindow().getDecorView().getRootWindowInsets()
                        .getInsets(android.view.WindowInsets.Type.navigationBars());
                android.view.View content = viewer.findViewById(android.R.id.content);
                check(content.getPaddingBottom() <= insets.bottom && content.getPaddingLeft() <= insets.left
                                && content.getPaddingRight() <= insets.right,
                        "Actual native media viewer received additional/doubled system navigation padding");
                return null;
            });
            scope.event("actual-native-image-viewer-production-imgur-restoration-decoded-blue");
            scope.event("actual-native-image-viewer-no-additional-system-navigation-padding");
            if (record) Thread.sleep(2500);
        }
    }

    private static Activity nativeImageActivity(BoostNativeUiSupport scope) throws Exception {
        return BoostNativeUiSupport.onMain(() -> scope.activities.stream()
                .filter(a -> !a.isFinishing() && !a.isDestroyed()
                        && a.getClass().getName().matches(".*\\.(?:Media)?ImageActivity2?"))
                .findFirst().orElse(null));
    }

    private void resetFailureCooldowns() throws Exception {
        for (String name : new String[]{"arcticshift.ArcticShift", "wayback.WaybackMachine"}) {
            Field field = type("app.morphe.extension.shared.archive." + name).getDeclaredField("lastFailureNanos");
            field.setAccessible(true); field.set(null, 0L);
        }
    }

    private void reddit(Context context, SharedPreferences prefs, String setting) throws Exception {
        String post = freeId(context).toLowerCase();
        String[] comment = {freeId(context).toLowerCase()};
        String firstComment = comment[0];
        activePost = post;
        Object interceptor = type("app.morphe.extension.boost.http.reddit.RedditSubmissionUndeleteInterceptor")
                .getConstructor().newInstance();
        diagnostic(interceptor);
        Object client = client(request -> {
            String path = java.net.URI.create(requestUrl(request)).getPath();
            String id = path.split("/")[2].replace(".json", "");
            return reply(request, 200, "application/json", thread(id, comment[0]).getBytes(StandardCharsets.UTF_8));
        }, interceptor);
        JSONArray restored = new JSONArray(new String(execute(client, "https://oauth.reddit.com/comments/" + post),
                StandardCharsets.UTF_8));
        JSONObject value = restored.getJSONObject(0).getJSONObject("data").getJSONArray("children")
                .getJSONObject(0).getJSONObject("data");
        JSONObject reply = restored.getJSONObject(1).getJSONObject("data").getJSONArray("children")
                .getJSONObject(0).getJSONObject("data");
        check(value.getString("selftext").equals("Restored synthetic archive text")
                && reply.getString("body").equals("Restored synthetic archive comment"),
                "Post/comment text was not restored; archive request count=" + archiveCalls);
        check(value.getBoolean("saved") && !value.getBoolean("likes") && value.getInt("score") == 7,
                "Archive recovery overwrote live user state");
        onMain(() -> {
            label("Happy post: " + value.getString("selftext"));
            label("Happy comment: " + reply.getString("body"));
            label("Live saved/vote/score fields preserved on synthetic models");
            return null;
        });
        if (record) Thread.sleep(2000);
        mode[0] = "empty";
        String missing = freeId(context).toLowerCase();
        activePost = missing;
        comment[0] = freeId(context).toLowerCase();
        String empty = new String(execute(client, "https://oauth.reddit.com/comments/" + missing), StandardCharsets.UTF_8);
        check(empty.contains("[removed]"), "Archive miss invented restored content");
        mode[0] = "error";
        activePost = freeId(context).toLowerCase();
        comment[0] = freeId(context).toLowerCase();
        String failed = new String(execute(client, "https://oauth.reddit.com/comments/" + activePost),
                StandardCharsets.UTF_8);
        check(failed.contains("[removed]"), "Archive failure consumed the original response");
        resetFailureCooldowns();
        mode[0] = "timeout";
        activePost = freeId(context).toLowerCase();
        comment[0] = freeId(context).toLowerCase();
        int timeoutCalls = archiveCalls;
        String timedOut = new String(execute(client, "https://oauth.reddit.com/comments/" + activePost), StandardCharsets.UTF_8);
        check(timedOut.contains("[removed]") && archiveCalls > timeoutCalls,
                "Actual archive timeout did not preserve native removed text");
        check(prefs.edit().putBoolean(setting, false).commit(), "Could not disable Reddit undelete");
        int calls = archiveCalls;
        activePost = post;
        comment[0] = firstComment;
        String disabled = new String(execute(client, "https://oauth.reddit.com/comments/" + post), StandardCharsets.UTF_8);
        check(disabled.contains("[removed]") && calls == archiveCalls, "Disabled undelete still used archive data");
        onMain(() -> { label("Sad/edge: missing/error archive fails open; disabled switch suppresses even cached recovery"); return null; });
    }

    private void diagnostic(Object interceptor) throws Exception {
        Bundle result = new Bundle();
        Method client = type("app.morphe.extension.shared.archive.HttpUtils")
                .getDeclaredMethod("clientWithCallTimeout", long.class);
        result.putString("stream", "ARCHIVE_INCLUDED="
                + interceptor.getClass().getMethod("isPatchIncluded").invoke(interceptor)
                + "; ENABLED=" + interceptor.getClass().getMethod("isEnabled").invoke(interceptor)
                + "; CLIENT_TYPE=" + client.getReturnType().getName() + "\n");
        PatchedditInstrumentation.instance.sendStatus(0, result);
    }

    private Object archiveReply(Object request) throws Exception {
        archiveCalls++;
        check(type("okhttp3.Request").getMethod("header", String.class).invoke(request, "Authorization") == null
                && type("okhttp3.Request").getMethod("header", String.class).invoke(request, "Cookie") == null,
                "Archive request contained credentials");
        String url = requestUrl(request);
        if (mode[0].equals("timeout")) throw new java.net.SocketTimeoutException("Owned synthetic archive timeout");
        if (mode[0].equals("error")) return reply(request, 503, "application/json", "{}".getBytes(StandardCharsets.UTF_8));
        if (url.contains("/web/timemap/json/")) {
            String data = mode[0].equals("empty") ? "[]" :
                    "[[\"timestamp\",\"original\",\"statuscode\"],[\"20200101000000\",\"fixture\",\"200\"]]";
            return reply(request, 200, "application/json", data.getBytes(StandardCharsets.UTF_8));
        }
        if (url.startsWith("https://web.archive.org/web/")) {
            if (url.contains("imgur.com/a/")) {
                String html = "<script>window.postDataJSON = {\"items\":[{\"hash\":\"Zp1145X\",\"ext\":\".png\","
                        + "\"width\":80,\"height\":40,\"size\":100}],\"count\":1}</script>";
                return reply(request, 200, "text/html", html.getBytes(StandardCharsets.UTF_8));
            }
            return reply(request, 200, mode[0].equals("gif") ? "image/gif" : "image/png",
                    mode[0].equals("corrupt") ? new byte[]{1, 2, 3} : mode[0].equals("gif") ? animated : image);
        }
        check(url.startsWith("https://archive.patcheddit.fixture/api/"), "Unexpected archive-only fixture request");
        JSONArray data = new JSONArray();
        if (!mode[0].equals("empty")) {
            Object nativeUrl = type("okhttp3.Request").getMethod("url").invoke(request);
            String ids = (String) nativeUrl.getClass().getMethod("queryParameter", String.class).invoke(nativeUrl, "ids");
            for (String id : ids.split(",")) {
                JSONObject item = new JSONObject().put("id", id).put("author", "demo_archive");
                if (url.contains("/posts/")) item.put("title", "Synthetic archived title")
                        .put("selftext", "Restored synthetic archive text").put("is_self", true)
                        .put("url", "https://www.reddit.com/r/patcheddit/comments/" + id + "/fixture/")
                        .put("subreddit", "patcheddit").put("created_utc", 1577836800L);
                else item.put("body", "Restored synthetic archive comment").put("link_id", "t3_" + activePost);
                data.put(item);
            }
        }
        return reply(request, 200, "application/json",
                new JSONObject().put("data", data).toString().getBytes(StandardCharsets.UTF_8));
    }

    private String thread(String post, String comment) throws Exception {
        JSONObject submission = new JSONObject().put("id", post).put("name", "t3_" + post)
                .put("author", "[deleted]").put("title", "Synthetic removed post").put("selftext", "[removed]")
                .put("selftext_html", "[removed]").put("removed_by_category", "deleted")
                .put("is_self", true).put("saved", true).put("likes", false).put("score", 7).put("num_comments", 1);
        JSONObject response = new JSONObject().put("id", comment).put("name", "t1_" + comment)
                .put("parent_id", "t3_" + post).put("link_id", "t3_" + post)
                .put("author", "[deleted]").put("body", "[removed]").put("body_html", "[removed]").put("replies", "");
        return new JSONArray().put(listing(new JSONObject().put("kind", "t3").put("data", submission)))
                .put(listing(new JSONObject().put("kind", "t1").put("data", response))).toString();
    }
    private static JSONObject listing(JSONObject thing) throws Exception {
        return new JSONObject().put("kind", "Listing").put("data", new JSONObject()
                .put("children", new JSONArray().put(thing)).put("before", JSONObject.NULL).put("after", JSONObject.NULL));
    }
    private interface Reply { Object reply(Object request) throws Exception; }
    private Object client(Reply reply, Object production) throws Exception {
        Class<?> interceptor = type("okhttp3.Interceptor"), chain = type("okhttp3.Interceptor$Chain");
        Object mock = Proxy.newProxyInstance(loader, new Class<?>[]{interceptor}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                if (method.getName().equals("toString")) return "owned synthetic archive transport";
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                return proxy == args[0];
            }
            return reply.reply(chain.getMethod("request").invoke(args[0]));
        });
        Class<?> builder = type("okhttp3.OkHttpClient$Builder");
        Object value = builder.getConstructor().newInstance();
        if (production != null) builder.getMethod("addInterceptor", interceptor).invoke(value, production);
        builder.getMethod("addInterceptor", interceptor).invoke(value, mock);
        return builder.getMethod("build").invoke(value);
    }
    private Object reply(Object request, int code, String mime, byte[] bytes) throws Exception {
        Class<?> builder = type("okhttp3.Response$Builder"), requestType = type("okhttp3.Request");
        Class<?> protocol = type("okhttp3.Protocol"), body = type("okhttp3.ResponseBody"), media = type("okhttp3.MediaType");
        Object value = builder.getConstructor().newInstance();
        builder.getMethod("request", requestType).invoke(value, request);
        builder.getMethod("protocol", protocol).invoke(value, protocol.getField("HTTP_1_1").get(null));
        builder.getMethod("code", int.class).invoke(value, code);
        builder.getMethod("message", String.class).invoke(value, "Synthetic fixture");
        builder.getMethod("header", String.class, String.class).invoke(value, "Content-Type", mime);
        builder.getMethod("body", body).invoke(value, body.getMethod("create", byte[].class, media)
                .invoke(null, bytes, media.getMethod("get", String.class).invoke(null, mime)));
        return builder.getMethod("build").invoke(value);
    }
    private String requestUrl(Object request) throws Exception {
        return type("okhttp3.Request").getMethod("url").invoke(request).toString();
    }
    private Object request(Object client, String url) throws Exception {
        Class<?> builder = type("okhttp3.Request$Builder");
        Object value = builder.getConstructor().newInstance();
        builder.getMethod("url", String.class).invoke(value, url);
        Object request = builder.getMethod("build").invoke(value);
        Object call = type("okhttp3.OkHttpClient").getMethod("newCall", type("okhttp3.Request")).invoke(client, request);
        return type("okhttp3.Call").getMethod("execute").invoke(call);
    }
    private byte[] execute(Object client, String url) throws Exception {
        try (AutoCloseable response = (AutoCloseable) request(client, url)) {
            Object body = type("okhttp3.Response").getMethod("body").invoke(response);
            return (byte[]) type("okhttp3.ResponseBody").getMethod("bytes").invoke(body);
        }
    }
    private int executeStatus(Object client, String url) throws Exception {
        try (AutoCloseable response = (AutoCloseable) request(client, url)) {
            return (Integer) type("okhttp3.Response").getMethod("code").invoke(response);
        }
    }
    private static String freeId(Context context) throws Exception {
        String id;
        File database = context.getDatabasePath("undelete_cache.db");
        while (true) {
            id = "Zp" + UUID.randomUUID().toString().replace("-", "").substring(0, 5);
            if (!database.isFile()) break;
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(database.getPath(), null, SQLiteDatabase.OPEN_READONLY)) {
                if (DatabaseUtils.longForQuery(db, "SELECT count(*) FROM cache_entries WHERE cache_key LIKE ?",
                        new String[]{"%" + id + "%"}) == 0) break;
            }
        }
        File ledger = new File(context.getNoBackupFilesDir(), "patcheddit-archive-fixture-keys.json");
        JSONArray keys = ledger.isFile() ? new JSONArray(Files.readString(ledger.toPath())) : new JSONArray();
        keys.put(id);
        Files.writeString(ledger.toPath(), keys.toString());
        return id;
    }
    private Class<?> type(String name) throws Exception { return loader.loadClass(name); }
    private void label(String value) {
        TextView text = new TextView(activity); text.setText(value); text.setTextColor(Color.BLACK);
        text.setTextSize(17); rows.addView(text);
    }
    private static <T> T onMain(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work); PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get(20, TimeUnit.SECONDS);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
