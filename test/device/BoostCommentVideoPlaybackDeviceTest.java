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
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Actual patched native URL parser and native DASH decoder, with an owned fixture-only transport. */
@SuppressWarnings("deprecation")
public final class BoostCommentVideoPlaybackDeviceTest {
    private static final String KEY = "morphe_patch_fix_comment_video_links";
    private static final String LINK = "https://www.reddit.com/link/abc123/video/def456/player";
    private static final String PREFIX = "/link/abc123/asset/def456/";

    public static void run(Context context, Bundle args) throws Exception {
        ClassLoader loader = context.getClassLoader();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        Object before = prefs.getAll().get(KEY);
        Activity activity = null;
        Object playback = null;
        Class<?> wrapper = loader.loadClass("app.morphe.extension.boost.media.GalleryPlayback");
        try {
            check(prefs.edit().putBoolean(KEY, true).commit(), "Could not enable native comment URL repair");
            Class<?> parser = loader.loadClass("pk3");
            Object ordinary = parser.getConstructor(String.class).newInstance("https://v.redd.it/def456");
            java.util.Map<Field, Object> metadata = new java.util.LinkedHashMap<>();
            for (Class<?> owner = parser; owner != Object.class; owner = owner.getSuperclass()) {
                for (Field field : owner.getDeclaredFields()) if (!Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true); metadata.put(field, field.get(ordinary));
                }
            }
            check(parser.getMethod("d").invoke(ordinary).equals("https://v.redd.it/def456/DASHPlaylist.mpd"),
                    "Comment URL repair replaced an ordinary native video URL");
            for (var entry : metadata.entrySet())
                check(java.util.Objects.equals(entry.getValue(), entry.getKey().get(ordinary)),
                        "Comment URL getter mutated existing native parser metadata");
            String derived = (String) parser.getMethod("d").invoke(parser.getConstructor(String.class).newInstance(LINK));
            check(derived.equals("https://v.redd.it" + PREFIX + "DASHPlaylist.mpd"), "Native parser lost comment container");
            check(derived.equals(parser.getMethod("d").invoke(parser.getConstructor(String.class)
                            .newInstance(LINK + "?context=a%2Fb#part"))),
                    "Native comment parser changed an encoded-query/fragment container URL");
            Class<?> links = loader.loadClass("app.morphe.extension.shared.fixes.media.CommentVideoLinks");
            for (String invalid : new String[]{"not a URL", "https://example.com/link/abc123/video/def456/player",
                    "https://www.reddit.com/link/abc123/video/"})
                check(links.getMethod("dashUrl", String.class).invoke(null, invalid) == null,
                        "Malformed/unrelated comment video URL acquired an invented DASH target");
            activity = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                    .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity host = activity;
            LinearLayout rows = onMain(() -> {
                LinearLayout list = new LinearLayout(host);
                list.setOrientation(LinearLayout.VERTICAL);
                list.setPadding(24, 24, 24, 24);
                list.setBackgroundColor(Color.WHITE);
                host.setContentView(list);
                label(host, list, "Public fixture: 17-comment-video-playback");
                label(host, list, "Actual native parser → " + derived);
                label(host, list, "Owned transport maps only synthetic video IDs to local generated DASH media.");
                return list;
            });
            boolean record = "true".equals(args.getString("record"));
            if (record) Thread.sleep(8000);
            Class<?> clientBuilder = loader.loadClass("okhttp3.OkHttpClient$Builder");
            Class<?> interceptor = loader.loadClass("okhttp3.Interceptor");
            Class<?> chain = loader.loadClass("okhttp3.Interceptor$Chain");
            Class<?> requestType = loader.loadClass("okhttp3.Request");
            java.util.concurrent.atomic.AtomicInteger requests = new java.util.concurrent.atomic.AtomicInteger();
            Object rewrite = Proxy.newProxyInstance(loader, new Class<?>[]{interceptor}, (proxy, method, values) -> {
                if (method.getDeclaringClass() == Object.class) {
                    if (method.getName().equals("toString")) return "owned synthetic DASH transport";
                    if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    return proxy == values[0];
                }
                Object request = chain.getMethod("request").invoke(values[0]);
                check(requestType.getMethod("header", String.class).invoke(request, "Authorization") == null
                        && requestType.getMethod("header", String.class).invoke(request, "Cookie") == null,
                        "Owned DASH request unexpectedly contains credentials");
                java.net.URI uri = java.net.URI.create(requestType.getMethod("url").invoke(request).toString());
                String destination;
                if (uri.getHost().equals("v.redd.it") && uri.getPath().startsWith(PREFIX)) {
                    destination = "http://127.0.0.1:18765/media/dash/" + uri.getPath().substring(PREFIX.length());
                } else {
                    check(uri.getHost().equals("127.0.0.1") && uri.getPort() == 18765
                            && uri.getPath().startsWith("/media/dash/"), "Unexpected fixture media route");
                    destination = uri.toString();
                }
                Object builder = requestType.getMethod("newBuilder").invoke(request);
                builder.getClass().getMethod("url", String.class).invoke(builder, destination);
                Object local = builder.getClass().getMethod("build").invoke(builder);
                requests.incrementAndGet();
                try {
                    return chain.getMethod("proceed", requestType).invoke(values[0], local);
                } catch (java.lang.reflect.InvocationTargetException failure) {
                    throw failure.getCause();
                }
            });
            Object builder = clientBuilder.getConstructor().newInstance();
            clientBuilder.getMethod("addInterceptor", interceptor).invoke(builder, rewrite);
            Object client = clientBuilder.getMethod("build").invoke(builder);
            Class<?> dataFactory = loader.loadClass("z12$a");
            Object data = construct(dataFactory, client);
            Class<?> dashFactory = loader.loadClass("com.google.android.exoplayer2.source.dash.DashMediaSource$Factory");
            Object factory = construct(dashFactory, data);
            Class<?> itemType = loader.loadClass("com.google.android.exoplayer2.n");
            Object item = itemType.getMethod("a", Uri.class).invoke(null, Uri.parse(derived));
            Class<?> baseSource = loader.loadClass("com.google.android.exoplayer2.source.a");
            Method create = null;
            for (Method method : dashFactory.getDeclaredMethods()) {
                if (method.getParameterCount() == 1 && method.getParameterTypes()[0] == itemType
                        && baseSource.isAssignableFrom(method.getReturnType())) create = method;
            }
            check(create != null, "Native DASH source factory method unavailable");
            create.setAccessible(true);
            Object source = create.invoke(factory, item);
            playback = onMain(() -> wrapper.getMethod("create", Context.class).invoke(null, host));
            Object playerWrapper = playback;
            View[] nativeView = {null};
            onMain(() -> {
                View view = (View) wrapper.getMethod("createView", Context.class).invoke(null, host);
                nativeView[0] = view;
                rows.addView(view, new LinearLayout.LayoutParams(-1, 900));
                wrapper.getMethod("attach", View.class).invoke(playerWrapper, view);
                Field field = wrapper.getDeclaredField("player");
                field.setAccessible(true);
                Object player = field.get(playerWrapper);
                player.getClass().getMethod("o0", float.class).invoke(player, 0f);
                player.getClass().getMethod("v", int.class).invoke(player, 2);
                player.getClass().getMethod("i0", baseSource).invoke(player, source);
                player.getClass().getMethod("a").invoke(player);
                player.getClass().getMethod("l0", boolean.class).invoke(player, true);
                return null;
            });
            long end = SystemClock.elapsedRealtime() + 20000;
            while ((Integer) onMain(() -> wrapper.getMethod("getPlaybackState").invoke(playerWrapper)) != 3) {
                check(SystemClock.elapsedRealtime() < end, "Native synthetic comment DASH playback did not reach ready state");
                Thread.sleep(75);
            }
            check(requests.get() >= 2, "Native DASH playback did not request manifest and media");
            onMain(() -> { label(host, rows, "Happy: native DASH player READY; manifest + segments requested without credentials"); return null; });
            if (record) Thread.sleep(4000);
            Object unavailableItem = itemType.getMethod("a", Uri.class).invoke(null,
                    Uri.parse(derived.replace("DASHPlaylist.mpd", "owned-unavailable.mpd")));
            Object unavailable = create.invoke(factory, unavailableItem);
            int beforeUnavailable = requests.get();
            onMain(() -> {
                Object player = field(playerWrapper.getClass(), "player").get(playerWrapper);
                player.getClass().getMethod("i0", baseSource).invoke(player, unavailable);
                player.getClass().getMethod("a").invoke(player);
                player.getClass().getMethod("l0", boolean.class).invoke(player, true);
                return null;
            });
            long failedBy = SystemClock.elapsedRealtime() + 18000;
            while (!(requests.get() > beforeUnavailable
                    && (Integer) onMain(() -> wrapper.getMethod("getPlaybackState").invoke(playerWrapper)) == 1)) {
                check(SystemClock.elapsedRealtime() < failedBy, "Unavailable owned native DASH source did not fail safely");
                Thread.sleep(75);
            }
            check(!host.isFinishing(), "Unavailable comment video closed the owned native editor host");
            onMain(() -> {
                wrapper.getMethod("detach", View.class).invoke(null, nativeView[0]);
                wrapper.getMethod("release").invoke(playerWrapper);
                return null;
            });
            playback = onMain(() -> wrapper.getMethod("create", Context.class).invoke(null, host));
            Object reopened = playback;
            Object reopenedSource = create.invoke(factory, item);
            onMain(() -> {
                wrapper.getMethod("attach", View.class).invoke(reopened, nativeView[0]);
                Object player = field(reopened.getClass(), "player").get(reopened);
                player.getClass().getMethod("o0", float.class).invoke(player, 0f);
                player.getClass().getMethod("v", int.class).invoke(player, 2);
                player.getClass().getMethod("i0", baseSource).invoke(player, reopenedSource);
                player.getClass().getMethod("a").invoke(player);
                player.getClass().getMethod("l0", boolean.class).invoke(player, true);
                return null;
            });
            long reopenedBy = SystemClock.elapsedRealtime() + 18000;
            while ((Integer) onMain(() -> wrapper.getMethod("getPlaybackState").invoke(reopened)) != 3) {
                check(SystemClock.elapsedRealtime() < reopenedBy, "Reopened native comment DASH player did not recover");
                Thread.sleep(75);
            }
            onMain(() -> { label(host, rows, "Edge: unavailable clip failed safely; actual native player closed/reopened and recovered"); return null; });
            check(prefs.edit().putBoolean(KEY, false).commit(), "Could not disable comment video repair");
            String disabled = (String) parser.getMethod("d").invoke(parser.getConstructor(String.class).newInstance(LINK));
            check(disabled.equals("https://v.redd.it/def456/DASHPlaylist.mpd"), "Disabled parser did not preserve stock fallback");
            onMain(() -> { label(host, rows, "Disabled: stock fallback retained; normal post-video parsing separately verified"); return null; });
            if (record) Thread.sleep(2500);
            Bundle result = new Bundle();
            result.putString("stream", "PASS actual native comment URL repair/off fallback and native DASH media decoding "
                    + "using an owned synthetic-only transport; no global/native auth client replaced\n");
            PatchedditInstrumentation.instance.sendStatus(0, result);
        } finally {
            Object release = playback;
            Activity finish = activity;
            if (release != null || finish != null) onMain(() -> {
                if (release != null) wrapper.getMethod("release").invoke(release);
                if (finish != null) finish.finish();
                return null;
            });
            SharedPreferences.Editor restore = prefs.edit();
            if (before == null) restore.remove(KEY); else restore.putBoolean(KEY, (Boolean) before);
            check(restore.commit(), "Could not restore comment-video switch");
        }
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name); field.setAccessible(true); return field;
    }

    private static Object construct(Class<?> type, Object argument) throws Exception {
        for (var constructor : type.getDeclaredConstructors()) {
            if (constructor.getParameterCount() == 1 && constructor.getParameterTypes()[0].isInstance(argument)) {
                constructor.setAccessible(true);
                return constructor.newInstance(argument);
            }
        }
        throw new AssertionError("Native media factory constructor unavailable: " + type.getName());
    }
    private static void label(Activity activity, LinearLayout rows, String value) {
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextSize(17);
        text.setTextColor(Color.BLACK);
        text.setPadding(0, 0, 0, 20);
        rows.addView(text);
    }
    private static <T> T onMain(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get(20, TimeUnit.SECONDS);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
