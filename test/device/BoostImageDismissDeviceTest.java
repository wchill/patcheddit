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
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Actual legacy native image viewer: hook configuration and slow physical drag boundaries. */
@SuppressWarnings("deprecation")
public final class BoostImageDismissDeviceTest {
    private static Activity image;
    private static final List<Activity> opened = new ArrayList<>();
    private static TextView caption;
    private static boolean record;
    private static final List<Object[]> history = new ArrayList<>();

    public static void run(Context context, Bundle args) throws Exception {
        record = "true".equals(args.getString("record"));
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        Map<String, ?> before = prefs.getAll();
        String master = "morphe_patch_tune_boost_image_dismissal";
        String score = "morphe_boost_image_dismiss_sensitivity";
        Application app = (Application) context.getApplicationContext();
        Application.ActivityLifecycleCallbacks callbacks = new Application.ActivityLifecycleCallbacks() {
            public void onActivityCreated(Activity a, Bundle b) {
                opened.add(a);
                if (a.getClass().getName().matches(".*\\.(?:Media)?ImageActivity2?")) image = a;
            }
            public void onActivityStarted(Activity a) {}
            public void onActivityResumed(Activity a) {}
            public void onActivityPaused(Activity a) {}
            public void onActivityStopped(Activity a) {}
            public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            public void onActivityDestroyed(Activity a) {}
        };
        Instrumentation.ActivityMonitor external = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (intent.getComponent() != null
                        && intent.getComponent().getPackageName().equals(context.getPackageName())) return null;
                return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        app.registerActivityLifecycleCallbacks(callbacks);
        PatchedditInstrumentation.instance.addMonitor(external);
        try {
            for (String name : new String[]{"e72", "yc2"}) {
                Class<?> manager = context.getClassLoader().loadClass(name);
                for (Field singleton : manager.getDeclaredFields()) {
                    if (!java.lang.reflect.Modifier.isStatic(singleton.getModifiers())
                            || singleton.getType() != manager) continue;
                    singleton.setAccessible(true);
                    Object owner = singleton.get(null);
                    if (owner == null) continue;
                    for (Field preferences : manager.getDeclaredFields()) {
                        if (preferences.getType() != SharedPreferences.class) continue;
                        preferences.setAccessible(true);
                        history.add(new Object[]{preferences, owner, preferences.get(owner)});
                        preferences.set(owner, context.getSharedPreferences(
                                "patcheddit_image_history_" + name, 0));
                    }
                }
            }
            Activity host = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                    .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            onMain(() -> {
                caption = new TextView(host);
                caption.setTextColor(Color.BLACK);
                caption.setBackgroundColor(Color.WHITE);
                caption.setTextSize(21);
                caption.setPadding(24, 80, 24, 24);
                caption.setText("Public fixture: 45-image-dismissal\nActual native image viewer; generated blue PNG only");
                host.setContentView(caption);
                return null;
            });
            if (record) Thread.sleep(8000);
            prefs.edit().putBoolean(master, false).putInt(score, 12).commit();
            View baseline = open(context, host);
            float nativeFactor = decimal(baseline, "G");
            boolean nativeFling = flag(baseline, "K");
            onMain(() -> { image.finish(); return null; });
            prefs.edit().putBoolean(master, true).commit();
            View original = open(context, host);
            Bundle nativeState = new Bundle();
            nativeState.putString("stream", "NATIVE_IMAGE_LAYOUT=" + original.getClass().getName()
                    + "; backFactor=" + decimal(original, "G") + "; flingBack=" + flag(original, "K")
                    + "; pullEnabled=" + flag(original, "F") + "\n");
            PatchedditInstrumentation.instance.sendStatus(0, nativeState);
            check(Math.abs(decimal(original, "G") - nativeFactor) < .001f && flag(original, "K") == nativeFling,
                    "Native viewer did not receive original-distance sensitivity 12");
            float calibratedTravel = onMain(() -> {
                Field helperField = original.getClass().getDeclaredField("y");
                helperField.setAccessible(true);
                Object helper = helperField.get(original);
                Field slopField = helper.getClass().getDeclaredField("b");
                slopField.setAccessible(true);
                return .13f + slopField.getInt(helper) / (float) original.getHeight();
            });
            drag(original, calibratedTravel, 2200);
            check(!image.isFinishing(), "Subthreshold slow drag dismissed original-distance viewer");
            onMain(() -> { caption.setText("Public fixture: 45-image-dismissal\n12: slow ~12% content displacement cancelled; original 15% threshold\nFinger travel includes the actual native drag helper's touch slop"); image.finish(); return null; });
            if (record) Thread.sleep(2000);
            prefs.edit().putInt(score, 50).commit();
            View middle = open(context, host);
            check(Math.abs(decimal(middle, "G") - .15f) < .001f && flag(middle, "K"),
                    "Native intermediate sensitivity was not wired");
            onMain(() -> { image.finish(); return null; });
            prefs.edit().putInt(score, 100).commit();
            View tuned = open(context, host);
            check(Math.abs(decimal(tuned, "G") - .10f) < .001f && flag(tuned, "K"),
                    "Native viewer did not receive sensitivity 100 from its actual onCreate hook");
            Bundle tuning = new Bundle();
            tuning.putString("stream", "TUNED_IMAGE: factor=" + decimal(tuned, "G")
                    + "; cachedDistance=" + decimal(tuned, "J") + "; width=" + tuned.getWidth()
                    + "; height=" + tuned.getHeight() + "; pullEnabled=" + flag(tuned, "F") + "\n");
            PatchedditInstrumentation.instance.sendStatus(0, tuning);
            onMain(() -> {
                tuned.getClass().getMethod("setEnablePullToBack", boolean.class).invoke(tuned, true);
                return null;
            });
            drag(tuned, .03f, 1600);
            check(!image.isFinishing(), "Tiny slow drag did not cancel");
            drag(tuned, calibratedTravel, 2200);
            long deadline = SystemClock.uptimeMillis() + 5000;
            while (!image.isFinishing() && SystemClock.uptimeMillis() < deadline) Thread.sleep(80);
            check(image.isFinishing(), "Tuned native viewer did not dismiss beyond its 10% content-distance threshold");
            onMain(() -> { caption.setText("Public fixture: 45-image-dismissal\n100: tiny drag cancelled; ~12% content displacement dismissed actual viewer\nNative hook thresholds and intermediate policy verified"); return null; });
            for (int sensitivity : new int[]{13, 50}) for (String edge : new String[]{"RIGHT", "BOTTOM"}) {
                prefs.edit().putInt(score, sensitivity).commit();
                View flick = open(context, host);
                check(Math.abs(decimal(flick, "G") - .15f) < .001f && flag(flick, "K"),
                        "Intermediate native quick-flick policy changed");
                onMain(() -> {
                    Field field = flick.getClass().getDeclaredField("b"); field.setAccessible(true);
                    Class<?> kind = field.getType();
                    Object choice = java.util.Arrays.stream(kind.getEnumConstants())
                            .filter(value -> ((Enum<?>) value).name().equals(edge)).findFirst().orElseThrow();
                    flick.getClass().getMethod("setDragEdge", kind).invoke(flick, choice);
                    Class<?> direction = context.getClassLoader().loadClass("com.liuguangqiang.swipeback.SwipeBackLayout$a");
                    Object mode = java.util.Arrays.stream(direction.getEnumConstants())
                            .filter(value -> ((Enum<?>) value).name().equals(edge.equals("RIGHT") ? "HORIZONTAL" : "VERTICAL"))
                            .findFirst().orElseThrow();
                    flick.getClass().getMethod("setDragDirectMode", direction).invoke(flick, mode);
                    flick.getClass().getMethod("setDragEdge", kind).invoke(flick, choice);
                    flick.getClass().getMethod("setEnablePullToBack", boolean.class).invoke(flick, true);
                    flick.requestLayout();
                    return null;
                });
                Thread.sleep(200);
                float travel = onMain(() -> {
                    Field helperField = flick.getClass().getDeclaredField("y"); helperField.setAccessible(true);
                    Object helper = helperField.get(flick);
                    Field slop = helper.getClass().getDeclaredField("b"); slop.setAccessible(true);
                    return .10f + slop.getInt(helper) / (float) (edge.equals("RIGHT") ? flick.getWidth() : flick.getHeight());
                });
                drag(flick, travel, 90);
                long end = SystemClock.uptimeMillis() + 5000;
                while (!image.isFinishing() && SystemClock.uptimeMillis() < end) Thread.sleep(60);
                check(image.isFinishing(), "Native intermediate quick flick did not dismiss edge=" + edge);
                Bundle result = new Bundle();
                result.putString("stream", "PASS native quick flick score=" + sensitivity + " edge=" + edge
                        + " retained-distance=15-percent\n");
                PatchedditInstrumentation.instance.sendStatus(0, result);
            }
            prefs.edit().putBoolean(master, false).commit();
            View disabled = open(context, host);
            check(Math.abs(decimal(disabled, "G") - nativeFactor) < .001f && flag(disabled, "K") == nativeFling,
                    "Disabled patch changed original native swipe parameters");
            onMain(() -> { image.finish(); return null; });
            Bundle result = new Bundle();
            result.putString("stream", "PASS actual native image viewer onCreate tuning, intermediate/off policy, slow cancelled/committed drag\n");
            PatchedditInstrumentation.instance.sendStatus(0, result);
            if (record) Thread.sleep(4000);
        } finally {
            for (Object[] saved : history) ((Field) saved[0]).set(saved[1], saved[2]);
            for (String name : new String[]{"e72", "yc2"}) context.deleteSharedPreferences("patcheddit_image_history_" + name);
            PatchedditInstrumentation.instance.removeMonitor(external);
            app.unregisterActivityLifecycleCallbacks(callbacks);
            onMain(() -> { for (Activity a : opened) a.finish(); return null; });
            SharedPreferences.Editor restore = prefs.edit();
            for (String key : new String[]{master, score}) {
                Object value = before.get(key);
                if (value == null) restore.remove(key);
                else if (value instanceof Boolean) restore.putBoolean(key, (Boolean) value);
                else restore.putInt(key, ((Number) value).intValue());
            }
            check(restore.commit(), "Could not restore native dismissal settings");
        }
    }

    private static View open(Context context, Activity host) throws Exception {
        image = null;
        onMain(() -> {
            Class<?> modelType = context.getClassLoader()
                    .loadClass("com.rubenmayayo.reddit.models.reddit.SubmissionModel");
            Object model = modelType.getConstructor().newInstance();
            for (Class<?> owner = modelType; owner != null; owner = owner.getSuperclass()) {
                for (Field field : owner.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    if (field.getType() == String.class) field.set(model, "");
                    else if (field.getType() == java.util.Date.class) field.set(model, new java.util.Date(1577836800000L));
                }
            }
            Field url = modelType.getDeclaredField("Z"); url.setAccessible(true);
            url.set(model, "http://127.0.0.1:18765/media/dash/fixture.png");
            Field kind = modelType.getDeclaredField("G0"); kind.setAccessible(true); kind.setInt(model, 1);
            Intent intent = (Intent) context.getClassLoader().loadClass("xy1")
                    .getMethod("e", Context.class, modelType, boolean.class).invoke(null, host, model, false);
            host.startActivity(intent);
            return null;
        });
        long deadline = SystemClock.uptimeMillis() + 12000;
        while (image == null && SystemClock.uptimeMillis() < deadline) Thread.sleep(80);
        check(image != null, "Native link dispatcher did not open an internal image viewer; components="
                + opened.stream().map(a -> a.getClass().getName()).toList());
        Thread.sleep(1800);
        return onMain(() -> {
            View swipe = findSwipe(image.getWindow().getDecorView());
            check(swipe != null && swipe.getWidth() > 0 && swipe.getHeight() > 0, "Native swipe layout not ready");
            return swipe;
        });
    }

    private static View findSwipe(View root) {
        if (root.getClass().getName().equals("com.liuguangqiang.swipeback.SwipeBackLayout")) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findSwipe(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void drag(View swipe, float fraction, int duration) throws Exception {
        float[] coordinates = onMain(() -> {
            Field edgeField = swipe.getClass().getDeclaredField("b");
            edgeField.setAccessible(true);
            String edge = ((Enum<?>) edgeField.get(swipe)).name();
            boolean horizontal = edge.equals("LEFT") || edge.equals("RIGHT");
            float direction = edge.equals("RIGHT") || edge.equals("BOTTOM") ? 1 : -1;
            int[] location = new int[2]; swipe.getLocationOnScreen(location);
            float distance = fraction * (horizontal ? swipe.getWidth() : swipe.getHeight()) * direction;
            return new float[]{location[0] + swipe.getWidth() * .5f,
                    location[1] + swipe.getHeight() * .4f, horizontal ? distance : 0, horizontal ? 0 : distance};
        });
        long start = SystemClock.uptimeMillis();
        pointer(start, start, MotionEvent.ACTION_DOWN, coordinates[0], coordinates[1]);
        int steps = duration < 200 ? 5 : 40;
        for (int step = 1; step <= steps; step++) {
            SystemClock.sleep(duration / steps);
            pointer(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE,
                    coordinates[0] + coordinates[2] * step / steps,
                    coordinates[1] + coordinates[3] * step / steps);
        }
        Bundle movement = new Bundle();
        movement.putString("stream", onMain(() -> {
            View child = ((ViewGroup) swipe).getChildAt(0);
            return "NATIVE_DRAG: dx=" + coordinates[2] + "; dy=" + coordinates[3]
                    + "; childX=" + child.getX() + "; childY=" + child.getY()
                    + "; pullEnabled=" + flag(swipe, "F") + "\n";
        }));
        PatchedditInstrumentation.instance.sendStatus(0, movement);
        pointer(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP,
                coordinates[0] + coordinates[2], coordinates[1] + coordinates[3]);
        Thread.sleep(700);
    }

    private static void pointer(long down, long now, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, now, action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { PatchedditInstrumentation.instance.sendPointerSync(event); } finally { event.recycle(); }
    }
    private static float decimal(View view, String name) throws Exception {
        Field field = view.getClass().getDeclaredField(name); field.setAccessible(true); return field.getFloat(view);
    }
    private static boolean flag(View view, String name) throws Exception {
        Field field = view.getClass().getDeclaredField(name); field.setAccessible(true); return field.getBoolean(view);
    }
    private static <T> T onMain(Callable<T> callable) throws Exception {
        FutureTask<T> task = new FutureTask<>(callable);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get(20, TimeUnit.SECONDS);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
