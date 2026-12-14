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
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Reversible native UI support. No account/authentication fields are assigned. */
@SuppressWarnings("deprecation")
final class BoostNativeUiSupport implements AutoCloseable {
    final Context context;
    final ClassLoader loader;
    final SharedPreferences preferences;
    final List<Activity> activities = new ArrayList<>();
    final List<String> events = java.util.Collections.synchronizedList(new ArrayList<>());
    final boolean record;
    final String scenario;
    private final Map<String, ?> before;
    private final List<Object[]> history = new ArrayList<>();
    private final List<String> historyStores = new ArrayList<>();
    private final Map<String, Map<String, ?>> namedPreferences = new LinkedHashMap<>();
    private final Application app;
    private final Application.ActivityLifecycleCallbacks lifecycle;
    private final List<Application.ActivityLifecycleCallbacks> extraLifecycle = new ArrayList<>();
    private Object adapter, originalHttp;
    Object nativeClient;
    private Field httpField;
    private final Thread watchdog;
    private long started = SystemClock.elapsedRealtime();

    BoostNativeUiSupport(Context context, Bundle args, String scenario) throws Exception {
        check(context.getPackageName().equals("com.rubenmayayo.reddit"), "Requires the existing normal package");
        this.context = context;
        this.loader = context.getClassLoader();
        this.scenario = scenario;
        record = "true".equals(args.getString("record"));
        preferences = PreferenceManager.getDefaultSharedPreferences(context);
        before = preferences.getAll();
        check(!preferences.getBoolean("pref_patcheddit_mature_content_lock", false), "Real lock must remain false");
        app = (Application) context.getApplicationContext();
        lifecycle = new Application.ActivityLifecycleCallbacks() {
            public void onActivityCreated(Activity activity, Bundle state) {
                activities.add(activity);
                ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
                View privacy = new View(activity) {
                    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    @Override protected void onDraw(Canvas canvas) {
                        int id = getResources().getIdentifier("bottom_navigation_view", "id", context.getPackageName());
                        View navigation = activity.findViewById(id);
                        if (navigation == null || !navigation.isShown()) return;
                        Rect rect = new Rect();
                        if (!navigation.getGlobalVisibleRect(rect)) return;
                        int[] origin = new int[2]; getLocationOnScreen(origin); rect.offset(-origin[0], -origin[1]);
                        int width = rect.width() / 5;
                        paint.setColor(Color.WHITE);
                        canvas.drawRect(rect.left + 3 * width, rect.top, rect.right, rect.bottom, paint);
                        paint.setColor(Color.DKGRAY); paint.setTextSize(25);
                        canvas.drawText("Inbox", rect.left + 3 * width + 8, rect.centerY(), paint);
                        canvas.drawText("Profile", rect.left + 4 * width + 8, rect.centerY(), paint);
                    }
                };
                privacy.setTag("patcheddit-private-avatar-mask");
                privacy.setElevation(100000f);
                decor.addView(privacy, new ViewGroup.LayoutParams(-1, -1));
                Rect previous = new Rect();
                decor.getViewTreeObserver().addOnPreDrawListener(() -> {
                    int id = activity.getResources().getIdentifier("bottom_navigation_view", "id", context.getPackageName());
                    View navigation = activity.findViewById(id);
                    Rect current = new Rect();
                    if (navigation != null) navigation.getGlobalVisibleRect(current);
                    if (!previous.equals(current)) { previous.set(current); privacy.invalidate(); }
                    return true;
                });
            }
            public void onActivityStarted(Activity a) {}
            public void onActivityResumed(Activity a) {
                events.add((SystemClock.elapsedRealtime() - started) + "ms resumed:" + a.getClass().getName());
            }
            public void onActivityPaused(Activity a) {}
            public void onActivityStopped(Activity a) {}
            public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            public void onActivityDestroyed(Activity a) {}
        };
        app.registerActivityLifecycleCallbacks(lifecycle);
        Thread caller = Thread.currentThread();
        watchdog = new Thread(() -> {
            try {
                while (true) {
                    Thread.sleep(25000);
                    StringBuilder traces = new StringBuilder("Technical fixture stacks; no values/content:\nMAIN\n");
                    for (StackTraceElement frame : android.os.Looper.getMainLooper().getThread().getStackTrace()) {
                        traces.append(frame).append('\n');
                    }
                    traces.append("INSTRUMENTATION\n");
                    for (StackTraceElement frame : caller.getStackTrace()) traces.append(frame).append('\n');
                    Files.writeString(new File(context.getExternalFilesDir(null),
                            "patcheddit-extra-watchdog.txt").toPath(), traces.toString());
                }
            } catch (Exception ignored) { }
        }, "Patcheddit-native-ui-watchdog");
        watchdog.start();
    }

    void event(String text) {
        String item = (SystemClock.elapsedRealtime() - started) + "ms " + text;
        events.add(item);
        Bundle status = new Bundle(); status.putString("stream", "NATIVE_UI_EVENT " + item + "\n");
        PatchedditInstrumentation.instance.sendStatus(0, status);
    }

    Activity publicHost(String title) throws Exception {
        onMain(() -> {
            context.startActivity(new Intent()
                    .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            return null;
        });
        await(() -> activity(".SettingsActivityCompat") != null, "Public native settings host did not open", 15000);
        Activity activity = activity(".SettingsActivityCompat");
        onMain(() -> {
            TextView label = new TextView(activity);
            label.setPadding(24, 80, 24, 24); label.setTextSize(20);
            label.setTextColor(Color.BLACK); label.setBackgroundColor(Color.WHITE);
            label.setText("Public fixture: " + scenario + "\n" + title);
            activity.setContentView(label);
            return null;
        });
        return activity;
    }

    void recordingReady() throws Exception {
        if (!record) return;
        File ready = new File(context.getExternalFilesDir(null), "patcheddit-extra-record-ready");
        File ack = new File(context.getExternalFilesDir(null), "patcheddit-extra-record-ack");
        Files.deleteIfExists(ack.toPath());
        Files.writeString(ready.toPath(), scenario);
        await(() -> ack.isFile(), "Capture harness did not acknowledge the public screen", 45000);
        started = SystemClock.elapsedRealtime();
        event("capture-start");
        Thread.sleep(1000);
    }

    void isolateHistory() throws Exception {
        for (String name : new String[]{"e72", "yc2"}) {
            Class<?> type = loader.loadClass(name);
            Field singleton = field(type, "b");
            Object owner = singleton.get(null);
            if (owner == null && name.equals("e72")) {
                type.getMethod("e", loader.loadClass("com.rubenmayayo.reddit.MyApplication"))
                        .invoke(null, app);
                owner = singleton.get(null);
            }
            if (owner == null && name.equals("yc2")) owner = type.getMethod("a").invoke(null);
            check(owner != null, "Native history singleton unavailable");
            Field storage = field(type, "a");
            history.add(new Object[]{storage, owner, storage.get(owner)});
            String store = "patcheddit_native_ui_" + name + "_" + java.util.UUID.randomUUID();
            historyStores.add(store);
            storage.set(owner, context.getSharedPreferences(store, 0));
        }
    }

    SharedPreferences ownedPostHistory() throws Exception {
        Class<?> type = loader.loadClass("e72");
        return (SharedPreferences) field(type, "a").get(field(type, "b").get(null));
    }

    void preserveNamedPreferences(String name) {
        namedPreferences.putIfAbsent(name, context.getSharedPreferences(name, 0).getAll());
    }

    void register(Application.ActivityLifecycleCallbacks callbacks) {
        app.registerActivityLifecycleCallbacks(callbacks); extraLifecycle.add(callbacks);
    }

    String freshThingId() throws Exception {
        String id;
        File database = context.getDatabasePath("undelete_cache.db");
        while (true) {
            id = "Zp" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 5);
            if (!database.isFile()) break;
            try (var db = android.database.sqlite.SQLiteDatabase.openDatabase(
                    database.getPath(), null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY)) {
                if (android.database.DatabaseUtils.longForQuery(db,
                        "SELECT count(*) FROM cache_entries WHERE cache_key LIKE ?", new String[]{"%" + id + "%"}) == 0) break;
            }
        }
        File ledger = new File(context.getNoBackupFilesDir(), "patcheddit-archive-fixture-keys.json");
        org.json.JSONArray keys = ledger.isFile() ? new org.json.JSONArray(Files.readString(ledger.toPath()))
                : new org.json.JSONArray();
        keys.put(id); Files.writeString(ledger.toPath(), keys.toString());
        return id.toLowerCase(java.util.Locale.ROOT);
    }

    interface Route { Object response(Object request) throws Exception; }

    void installReadOnlyRoutes(Route route) throws Exception {
        Class<?> session = loader.loadClass("nd2");
        onMain(() -> { session.getMethod("D").invoke(null); return null; });
        Object nativeSession = field(session, "r").get(null);
        session.getMethod("b").invoke(nativeSession);
        Object client = field(session, "e").get(nativeSession);
        nativeClient = client;
        adapter = loader.loadClass("net.dean.jraw.RedditClient").getMethod("getHttpAdapter").invoke(client);
        httpField = field(adapter.getClass(), "http");
        originalHttp = httpField.get(adapter);
        Object builder = originalHttp.getClass().getMethod("newBuilder").invoke(originalHttp);
        Class<?> interceptor = loader.loadClass("okhttp3.Interceptor");
        Class<?> chain = loader.loadClass("okhttp3.Interceptor$Chain");
        Class<?> requestType = loader.loadClass("okhttp3.Request");
        Object owned = Proxy.newProxyInstance(loader, new Class<?>[]{interceptor}, (proxy, method, values) -> {
            if (method.getDeclaringClass() == Object.class) {
                if (method.getName().equals("toString")) return "owned native UI route fixture";
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                return proxy == values[0];
            }
            Object request = chain.getMethod("request").invoke(values[0]);
            Object result = route.response(request);
            if (result != null) return result;
            String verb = (String) requestType.getMethod("method").invoke(request);
            String path = java.net.URI.create(requestType.getMethod("url").invoke(request).toString()).getPath();
            if (!verb.equals("GET") && !verb.equals("HEAD")
                    && !path.equals("/api/v1/access_token")) {
                event("server-write-suppressed");
                return response(request, 200, "{\"json\":{\"errors\":[]}}");
            }
            return chain.getMethod("proceed", requestType).invoke(values[0], request);
        });
        builder.getClass().getMethod("addInterceptor", interceptor).invoke(builder, owned);
        httpField.set(adapter, builder.getClass().getMethod("build").invoke(builder));
        event("native-client-retained-auth-untouched-read-only-route-scope-installed");
    }

    String url(Object request) throws Exception {
        return loader.loadClass("okhttp3.Request").getMethod("url").invoke(request).toString();
    }

    Object response(Object request, int code, String json) throws Exception {
        Class<?> builder = loader.loadClass("okhttp3.Response$Builder");
        Class<?> media = loader.loadClass("okhttp3.MediaType");
        Class<?> body = loader.loadClass("okhttp3.ResponseBody");
        Object result = builder.getConstructor().newInstance();
        builder.getMethod("request", loader.loadClass("okhttp3.Request")).invoke(result, request);
        Class<?> protocol = loader.loadClass("okhttp3.Protocol");
        builder.getMethod("protocol", protocol).invoke(result, protocol.getField("HTTP_1_1").get(null));
        builder.getMethod("code", int.class).invoke(result, code);
        builder.getMethod("message", String.class).invoke(result, "Controlled UI fixture");
        builder.getMethod("header", String.class, String.class).invoke(result, "Content-Type", "application/json");
        builder.getMethod("header", String.class, String.class).invoke(result, "Cache-Control", "no-store");
        builder.getMethod("body", body).invoke(result, body.getMethod("create", String.class, media)
                .invoke(null, json, media.getMethod("get", String.class).invoke(null, "application/json")));
        return builder.getMethod("build").invoke(result);
    }

    Activity activity(String suffix) throws Exception {
        return onMain(() -> {
            for (int i = activities.size() - 1; i >= 0; i--) {
                Activity a = activities.get(i);
                if (!a.isFinishing() && !a.isDestroyed() && a.getClass().getName().endsWith(suffix)) return a;
            }
            return null;
        });
    }

    static View text(View root, String value) {
        if (root instanceof TextView && ((TextView) root).getText().toString().contains(value)) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = text(group.getChildAt(i), value);
                if (result != null) return result;
            }
        }
        return null;
    }

    static void tap(View view) throws Exception {
        float[] point = onMain(() -> {
            Rect rect = new Rect(); check(view.getLocalVisibleRect(rect), "Native target not visible");
            int[] location = new int[2]; view.getLocationOnScreen(location);
            return new float[]{location[0] + rect.exactCenterX(), location[1] + rect.exactCenterY()};
        });
        long start = SystemClock.uptimeMillis();
        pointer(start, start, MotionEvent.ACTION_DOWN, point[0], point[1]);
        SystemClock.sleep(80);
        pointer(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, point[0], point[1]);
    }

    static void swipe(float x, float y, float endX, float endY, int duration, Runnable peak) {
        long start = SystemClock.uptimeMillis();
        pointer(start, start, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= 50; i++) {
            SystemClock.sleep(duration / 50);
            pointer(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE,
                    x + (endX - x) * i / 50, y + (endY - y) * i / 50);
        }
        if (peak != null) peak.run();
        pointer(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, endX, endY);
    }

    private static void pointer(long down, long now, int action, float x, float y) {
        MotionEvent motion = MotionEvent.obtain(down, now, action, x, y, 0);
        motion.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { PatchedditInstrumentation.instance.sendPointerSync(motion); } finally { motion.recycle(); }
    }

    static Bitmap window(Activity activity) throws Exception {
        Bitmap bitmap = onMain(() -> Bitmap.createBitmap(activity.getWindow().getDecorView().getWidth(),
                activity.getWindow().getDecorView().getHeight(), Bitmap.Config.ARGB_8888));
        CountDownLatch copied = new CountDownLatch(1);
        int[] result = {-1};
        onMain(() -> {
            PixelCopy.request(activity.getWindow(), bitmap, value -> { result[0] = value; copied.countDown(); },
                    new android.os.Handler(android.os.Looper.getMainLooper()));
            return null;
        });
        check(copied.await(5, TimeUnit.SECONDS) && result[0] == PixelCopy.SUCCESS, "Actual window PixelCopy failed");
        return bitmap;
    }

    static int colorPixels(Bitmap bitmap, Rect area, int color) {
        int count = 0;
        Rect bounds = new Rect(0, 0, bitmap.getWidth(), bitmap.getHeight());
        check(bounds.intersect(area), "Native target is outside captured window");
        for (int y = bounds.top; y < bounds.bottom; y++) for (int x = bounds.left; x < bounds.right; x++) {
            if (bitmap.getPixel(x, y) == color) count++;
        }
        return count;
    }

    static Rect windowBounds(Activity activity, View target) throws Exception {
        return onMain(() -> {
            int[] view = new int[2], window = new int[2];
            target.getLocationInWindow(view); activity.getWindow().getDecorView().getLocationInWindow(window);
            return new Rect(view[0] - window[0], view[1] - window[1],
                    view[0] - window[0] + target.getWidth(), view[1] - window[1] + target.getHeight());
        });
    }

    static Field field(Class<?> type, String name) throws Exception {
        for (Class<?> owner = type; owner != null; owner = owner.getSuperclass()) {
            try { Field result = owner.getDeclaredField(name); result.setAccessible(true); return result; }
            catch (NoSuchFieldException absent) { }
        }
        throw new NoSuchFieldException(name);
    }

    static <T> T onMain(Callable<T> work) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) return work.call();
        FutureTask<T> task = new FutureTask<>(work);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get(20, TimeUnit.SECONDS);
    }

    static void await(Callable<Boolean> work, String message, long timeout) throws Exception {
        long end = SystemClock.elapsedRealtime() + timeout;
        while (SystemClock.elapsedRealtime() < end) { if (work.call()) return; Thread.sleep(60); }
        throw new AssertionError(message);
    }

    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    @Override public void close() throws Exception {
        if (record) {
            event("capture-ready-to-stop");
            Files.writeString(new File(context.getExternalFilesDir(null), "patcheddit-extra-record-done").toPath(),
                    scenario);
            try {
                await(() -> new File(context.getExternalFilesDir(null), "patcheddit-extra-record-stopped").isFile(),
                        "Recorder stop acknowledgment missing", 20000);
            } catch (AssertionError ignored) {
                // Cleanup cannot depend on a working host recorder.
            }
        }
        watchdog.interrupt();
        onMain(() -> { for (Activity a : activities) a.finish(); return null; });
        app.unregisterActivityLifecycleCallbacks(lifecycle);
        for (Application.ActivityLifecycleCallbacks callbacks : extraLifecycle) app.unregisterActivityLifecycleCallbacks(callbacks);
        if (httpField != null && originalHttp != null) httpField.set(adapter, originalHttp);
        for (Object[] item : history) ((Field) item[0]).set(item[1], item[2]);
        for (String store : historyStores) context.deleteSharedPreferences(store);
        for (var entry : namedPreferences.entrySet()) restore(context.getSharedPreferences(entry.getKey(), 0), entry.getValue());
        restore(preferences, before);
        check(!preferences.getBoolean("pref_patcheddit_mature_content_lock", false), "Real lock changed");
        for (String name : new String[]{"patcheddit-extra-record-ready", "patcheddit-extra-record-ack",
                "patcheddit-extra-record-done", "patcheddit-extra-record-stopped"}) {
            Files.deleteIfExists(new File(context.getExternalFilesDir(null), name).toPath());
        }
    }

    private static void restore(SharedPreferences preferences, Map<String, ?> before) {
        SharedPreferences.Editor restore = preferences.edit().clear();
        for (var entry : before.entrySet()) {
            String key = entry.getKey(); Object value = entry.getValue();
            if (value instanceof Boolean) restore.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) restore.putInt(key, (Integer) value);
            else if (value instanceof Long) restore.putLong(key, (Long) value);
            else if (value instanceof Float) restore.putFloat(key, (Float) value);
            else if (value instanceof String) restore.putString(key, (String) value);
            else if (value instanceof java.util.Set<?>) {
                java.util.Set<String> strings = new HashSet<>();
                for (Object item : (java.util.Set<?>) value) strings.add((String) item);
                restore.putStringSet(key, strings);
            }
        }
        check(restore.commit() && before.equals(preferences.getAll()), "Full preference rollback failed");
    }
}
