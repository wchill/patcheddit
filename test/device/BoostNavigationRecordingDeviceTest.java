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
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Native navigation hosts with private list contents, keyboard, badge and avatar excluded from capture. */
@SuppressWarnings("deprecation")
public final class BoostNavigationRecordingDeviceTest {
    private static final String E = "app.morphe.extension.boost.";
    private static final Map<View, PrivacyMask> MASKS = new WeakHashMap<>();
    private static ClassLoader loader;
    private static Class<?> recyclerType;
    private static String scenario;
    private static final List<Activity> activities = new ArrayList<>();

    public static void run(Context context, Bundle args) throws Exception {
        loader = context.getClassLoader();
        recyclerType = loader.loadClass("androidx.recyclerview.widget.RecyclerView");
        scenario = args.getString("case", "01-search-navigation");
        boolean record = "true".equals(args.getString("record"));
        Thread caller = Thread.currentThread();
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(30000);
                StringBuilder traces = new StringBuilder("Main-thread stack (no values/content):\n");
                for (StackTraceElement frame : android.os.Looper.getMainLooper().getThread().getStackTrace()) {
                    traces.append(frame).append('\n');
                }
                traces.append("\nInstrumentation-thread stack (no values/content):\n");
                for (StackTraceElement frame : caller.getStackTrace()) traces.append(frame).append('\n');
                java.nio.file.Files.writeString(new java.io.File(context.getExternalFilesDir(null),
                        "patcheddit-nav-watchdog.txt").toPath(), traces.toString());
            } catch (Exception ignored) {
            }
        }, "Patcheddit-navigation-watchdog");
        if ("true".equals(args.getString("watchdog"))) watchdog.start();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        Map<String, ?> before = prefs.getAll();
        String[] keys = {"pref_bottom_navigation", "pref_bottom_navigation_hide_on_scroll",
                "morphe_patch_add_boost_search_bottom_navigation", "morphe_boost_search_open_keyboard_on_entry",
                "pref_saved_version"};
        check(prefs.edit().putBoolean(keys[0], true).putBoolean(keys[1], false)
                .putBoolean(keys[2], true).putBoolean(keys[3], false)
                .putInt(keys[4], context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode)
                .commit(), "Could not configure native navigation fixture");
        Application app = (Application) context.getApplicationContext();
        Application.ActivityLifecycleCallbacks privacy = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity activity, Bundle state) {
                if (!activity.getPackageName().equals(context.getPackageName())) return;
                activities.add(activity);
                ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
                PrivacyMask mask = new PrivacyMask(activity);
                decor.addView(mask, new ViewGroup.LayoutParams(-1, -1));
                mask.setElevation(100000f);
                MASKS.put(decor, mask);
                decor.getViewTreeObserver().addOnPreDrawListener(() -> {
                    hidePrivateLists(decor, mask.navigation());
                    mask.prepareBadge();
                    mask.invalidate();
                    return true;
                });
            }
            @Override public void onActivityDestroyed(Activity activity) { MASKS.remove(activity.getWindow().getDecorView()); }
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivityResumed(Activity a) {
                PrivacyMask mask = MASKS.get(a.getWindow().getDecorView());
                if (mask != null && !a.getClass().getName().contains("Search")
                        && !a.getClass().getName().contains("GoTo")) mask.prepared = true;
            }
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle s) {}
        };
        app.registerActivityLifecycleCallbacks(privacy);
        try {
            if (scenario.equals("14-navigation-insets")) {
                start(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat");
                onMain(() -> {
                    Class<?> model = loader.loadClass("com.rubenmayayo.reddit.models.reddit.SubscriptionViewModel");
                    Object subreddit = model.getConstructor(String.class).newInstance("patcheddit");
                    loader.loadClass("xy1").getMethod("H", Context.class, model)
                            .invoke(null, activities.get(0), subreddit);
                    return null;
                });
                long deadline = android.os.SystemClock.uptimeMillis() + 15000;
                Activity subreddit = null;
                while (subreddit == null && android.os.SystemClock.uptimeMillis() < deadline) {
                    subreddit = onMain(() -> activities.stream().filter(a -> a.getClass().getName()
                            .endsWith(".SubredditActivity")).findFirst().orElse(null));
                    if (subreddit == null) Thread.sleep(100);
                }
                check(subreddit != null, "Native public subreddit did not open");
                Activity publicSubreddit = subreddit;
                awaitBar(subreddit);
                ready(subreddit);
                if (record) awaitRecording(context);
                onMain(() -> {
                    View underlay = publicSubreddit.getWindow().getDecorView()
                            .findViewWithTag("morphe_boost_bottom_navigation_decor_underlay");
                    check(underlay != null, "Subreddit navigation surface absent");
                    Method insets = BoostNavigationInsetsDeviceTest.class
                            .getDeclaredMethod("surfaceFollowsCurrentInsets", View.class);
                    insets.setAccessible(true);
                    insets.invoke(null, underlay);
                    mask(publicSubreddit).caption = "Actual public subreddit bar; changing/zero inset surface verified";
                    return null;
                });
                if (record) Thread.sleep(8000);
                BoostNavigationInsetsDeviceTest.run(context, args);
            } else {
                Activity search = start(context, "com.rubenmayayo.reddit.ui.search.SearchGenericActivity");
                View bar = awaitBar(search);
                ready(search);
                if (record) awaitRecording(context);
                if (record) Thread.sleep(8000);
                Class<?> bridge = loader.loadClass(E + "navigation.BoostNativeNavigation");
                Class<?> style = loader.loadClass(E + "utils.BoostSearchBottomNavigation");
                Menu menu = (Menu) bridge.getMethod("menu", View.class).invoke(null, bar);
                check(menu.size() == 5, "Native Search host is missing five-tab navigation");
                List<String> destinations = new ArrayList<>();
                android.app.Instrumentation.ActivityMonitor routes = new android.app.Instrumentation.ActivityMonitor() {
                    @Override public android.app.Instrumentation.ActivityResult onStartActivity(Intent intent) {
                        check(intent.getComponent() != null
                                && intent.getComponent().getPackageName().equals(context.getPackageName()),
                                "Native tab routed outside Boost");
                        destinations.add(intent.getComponent().getClassName());
                        return new android.app.Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
                    }
                };
                PatchedditInstrumentation.instance.addMonitor(routes);
                try {
                    for (String resource : new String[]{"item_home", "item_subs", "item_inbox", "item_profile"}) {
                        int beforeCount = destinations.size();
                        int id = context.getResources().getIdentifier(resource, "id", context.getPackageName());
                        onMain(() -> {
                            menu.performIdentifierAction(id, 0);
                            mask(search).caption = "Actual native destination intent captured; no private destination opened";
                            return null;
                        });
                        check(destinations.size() == beforeCount + 1,
                                "Native tab did not emit exactly one destination intent: " + resource);
                        if (record) Thread.sleep(1000);
                    }
                    check(destinations.get(0).endsWith(".MainActivity")
                            && destinations.get(1).endsWith(".GoToGenericActivity")
                            && destinations.get(2).endsWith(".MessagesActivity")
                            && destinations.get(3).toLowerCase(java.util.Locale.ROOT).contains("profile"),
                            "Native Home/Inbox/Profile destinations were incorrect");
                } finally {
                    PatchedditInstrumentation.instance.removeMonitor(routes);
                }
                Class<?> callback = loader.loadClass(E + "navigation.BoostNativeNavigation$SelectionCallback");
                int[] routed = {0};
                Object counting = Proxy.newProxyInstance(loader, new Class<?>[]{callback}, (proxy, method, values) -> {
                    if (method.getName().equals("onSelected") || method.getName().equals("onReselected")) routed[0]++;
                    return method.getReturnType() == boolean.class ? false : null;
                });
                for (int i = 0; i < menu.size(); i++) {
                    int index = i;
                    onMain(() -> {
                        bridge.getMethod("setSelectionCallback", View.class, callback).invoke(null, bar, counting);
                        style.getMethod("setSelectedItemSilently", View.class, int.class)
                                .invoke(null, bar, menu.getItem(index).getItemId());
                        check(menu.getItem(index).isChecked(), "Silent native selection did not update checked item");
                        check(routed[0] == 0, "Silent selection dispatched a destination callback");
                        mask(search).caption = "Silent native tab selection " + index + "; no inbox/profile opened";
                        return null;
                    });
                    if (record) Thread.sleep(900);
                }
                JSONObject bindings;
                try (var stream = PatchedditInstrumentation.instance.getContext().getAssets().open("bindings.json")) {
                    bindings = new JSONObject(new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                }
                String labelMethod = bindings.getJSONObject("methods").getString(
                        "Lcom/google/android/material/navigation/NavigationBarView;->setLabelVisibilityMode(I)V");
                String nativeName = labelMethod.substring(labelMethod.indexOf("->") + 2, labelMethod.indexOf('('));
                PublicNavigationFacade facade = onMain(() -> new PublicNavigationFacade(search));
                for (String role : new String[]{"Inbox", "Profile"}) {
                    int selected = role.equals("Inbox") ? 3 : 4;
                    onMain(() -> {
                        bar.getClass().getMethod(nativeName, int.class).invoke(bar, 1);
                        style.getMethod("standardize" + role, Activity.class).invoke(null, facade);
                        check(visibleLabels(bar) == 0, "Role presenter did not restore native icon-only presentation");
                        check(menu.getItem(selected).isChecked(), "Role presenter did not select its native destination");
                        bridge.getMethod("setSelectionCallback", View.class, callback).invoke(null, bar, counting);
                        mask(search).caption = role + " presenter on real native bar; private inbox not opened";
                        mask(search).badge = role.equals("Inbox") ? 7 : 0;
                        return null;
                    });
                    PatchedditInstrumentation.instance.waitForIdleSync();
                    check(onMain(() -> visibleLabels(bar) == 0), "Standardized native bar still displays labels");
                    if (record) Thread.sleep(2000);
                }
                onMain(() -> {
                    style.getMethod("enforceMaterialOnlyVisibility", Activity.class, boolean.class)
                            .invoke(null, search, false);
                    check(bar.getVisibility() == View.GONE, "Disabling navigation left controls visible");
                    mask(search).caption = "Navigation disabled; no stale visible controls";
                    return null;
                });
                if (record) Thread.sleep(1500);
                onMain(() -> {
                    style.getMethod("enforceMaterialOnlyVisibility", Activity.class, boolean.class)
                            .invoke(null, search, true);
                    check(bar.getVisibility() == View.VISIBLE, "Navigation could not be re-enabled");
                    mask(search).caption = "Navigation re-enabled";
                    return null;
                });
                check(prefs.edit().putBoolean(keys[2], false).commit(), "Could not disable Search add-on");
                Activity goTo = start(context, "com.rubenmayayo.reddit.ui.search.GoToGenericActivity");
                Thread.sleep(1000);
                View goBar = onMain(() -> navigation(goTo));
                check(goBar == null || onMain(() -> goBar.getVisibility() != View.VISIBLE),
                        "Disabled add-on still created visible Go To navigation");
                ready(goTo);
                if (record) Thread.sleep(1800);
                check(prefs.edit().putBoolean(keys[2], true).commit(), "Could not enable Go To add-on");
                onMain(() -> {
                    style.getMethod("install", Activity.class).invoke(null, goTo);
                    mask(goTo).caption = "Actual Go To host enabled after add-on switch";
                    return null;
                });
                awaitBar(goTo);
                if (record) Thread.sleep(2500);
            }
            Bundle result = new Bundle();
            result.putString("stream", "PASS native navigation hosts, visibility/surfaces or silent selection/presenters; "
                    + "private lists/avatar masked; no inbox/message/profile destination opened\n");
            PatchedditInstrumentation.instance.sendStatus(0, result);
        } finally {
            watchdog.interrupt();
            java.nio.file.Files.deleteIfExists(new java.io.File(context.getExternalFilesDir(null),
                    "patcheddit-nav-record-ready").toPath());
            java.nio.file.Files.deleteIfExists(new java.io.File(context.getExternalFilesDir(null),
                    "patcheddit-nav-record-ack").toPath());
            onMain(() -> {
                for (int i = activities.size() - 1; i >= 0; i--) activities.get(i).finish();
                return null;
            });
            app.unregisterActivityLifecycleCallbacks(privacy);
            MASKS.clear(); activities.clear();
            SharedPreferences.Editor restore = prefs.edit();
            for (String key : keys) {
                Object value = before.get(key);
                if (value == null) restore.remove(key);
                else if (value instanceof Boolean) restore.putBoolean(key, (Boolean) value);
                else restore.putInt(key, (Integer) value);
            }
            check(restore.commit(), "Could not restore navigation preferences");
        }
    }

    private static void awaitRecording(Context context) throws Exception {
        java.io.File ready = new java.io.File(context.getExternalFilesDir(null), "patcheddit-nav-record-ready");
        java.io.File ack = new java.io.File(context.getExternalFilesDir(null), "patcheddit-nav-record-ack");
        java.nio.file.Files.deleteIfExists(ack.toPath());
        java.nio.file.Files.writeString(ready.toPath(), scenario);
        long end = android.os.SystemClock.uptimeMillis() + 30000;
        while (!ack.isFile() && android.os.SystemClock.uptimeMillis() < end) Thread.sleep(100);
        check(ack.isFile(), "Recorder did not acknowledge the privacy-protected native screen");
    }

    private static Activity start(Context context, String component) {
        int flags = Intent.FLAG_ACTIVITY_NEW_TASK;
        if (activities.isEmpty()) flags |= Intent.FLAG_ACTIVITY_CLEAR_TASK;
        return PatchedditInstrumentation.instance.startActivitySync(new Intent()
                .setClassName(context, component).addFlags(flags));
    }
    private static View awaitBar(Activity activity) throws Exception {
        long end = android.os.SystemClock.elapsedRealtime() + 15000;
        while (android.os.SystemClock.elapsedRealtime() < end) {
            View bar = onMain(() -> navigation(activity));
            if (bar != null && onMain(() -> bar.isShown() && bar.getHeight() > 0)) return bar;
            Thread.sleep(75);
        }
        throw new AssertionError("Native navigation host did not become visible");
    }
    private static View navigation(Activity activity) {
        int id = activity.getResources().getIdentifier("bottom_navigation_view", "id", activity.getPackageName());
        return activity.findViewById(id);
    }
    private static void ready(Activity activity) throws Exception {
        Thread.sleep(2200);
        onMain(() -> {
            disableKeyboard(activity.getWindow().getDecorView());
            activity.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            ((InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(activity.getWindow().getDecorView().getWindowToken(), 0);
            return null;
        });
        long end = android.os.SystemClock.elapsedRealtime() + 6000;
        while (android.os.SystemClock.elapsedRealtime() < end) {
            if (onMain(() -> {
                WindowInsets insets = activity.getWindow().getDecorView().getRootWindowInsets();
                return insets == null || !insets.isVisible(WindowInsets.Type.ime());
            })) {
                onMain(() -> { mask(activity).prepared = true; return null; });
                return;
            }
            Thread.sleep(75);
        }
        throw new AssertionError("Refusing to record a visible keyboard");
    }
    private static PrivacyMask mask(Activity activity) { return MASKS.get(activity.getWindow().getDecorView()); }
    public static void publicPattern(Activity activity) {
        PrivacyMask mask = mask(activity);
        if (mask != null) { mask.publicPattern = true; mask.prepared = true; }
    }
    public static void drawRaw(View decor, Canvas canvas) {
        PrivacyMask mask = MASKS.get(decor);
        int old = mask == null ? 0 : mask.getVisibility();
        if (mask != null) mask.setVisibility(View.INVISIBLE);
        try { decor.draw(canvas); }
        finally { if (mask != null) mask.setVisibility(old); }
    }
    private static int visibleLabels(View root) {
        int count = root instanceof TextView && root.isShown() ? 1 : 0;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) count += visibleLabels(group.getChildAt(i));
        }
        return count;
    }
    private static void disableKeyboard(View root) {
        if (root instanceof android.widget.EditText) ((android.widget.EditText) root).setShowSoftInputOnFocus(false);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) disableKeyboard(group.getChildAt(i));
        }
    }
    private static void hidePrivateLists(View root, View navigation) {
        if (root == navigation || root instanceof PrivacyMask) return;
        if (recyclerType.isInstance(root)
                || root instanceof android.widget.AbsListView) root.setVisibility(View.INVISIBLE);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) hidePrivateLists(group.getChildAt(i), navigation);
        }
    }
    public static final class PublicNavigationFacade extends Activity {
        private final Activity base;
        PublicNavigationFacade(Activity base) { this.base = base; attachBaseContext(base); }
        @Override public String getPackageName() { return base.getPackageName(); }
        @Override public android.content.res.Resources getResources() { return base.getResources(); }
        @Override public android.content.res.Resources.Theme getTheme() { return base.getTheme(); }
        @Override public SharedPreferences getSharedPreferences(String name, int mode) { return base.getSharedPreferences(name, mode); }
        @Override public Context getApplicationContext() { return base.getApplicationContext(); }
        @Override public Object getSystemService(String name) { return base.getSystemService(name); }
        @Override public <T extends View> T findViewById(int id) { return base.findViewById(id); }
        @Override public Window getWindow() { return base.getWindow(); }
        @Override public Intent getIntent() { return new Intent(); }
        @Override public android.content.pm.ApplicationInfo getApplicationInfo() { return base.getApplicationInfo(); }
        @Override public ClassLoader getClassLoader() { return base.getClassLoader(); }
        @Override public android.os.Looper getMainLooper() { return base.getMainLooper(); }
        @Override public android.view.WindowManager getWindowManager() { return base.getWindowManager(); }
        @Override public void startActivity(Intent intent) { throw new AssertionError("Fixture forbids destination navigation"); }
        @Override public void startActivity(Intent intent, Bundle options) { throw new AssertionError("Fixture forbids destination navigation"); }
    }
    private static final class PrivacyMask extends View {
        final Activity activity;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean prepared, publicPattern;
        int badge;
        String caption = "Native controls; private content excluded";
        PrivacyMask(Activity activity) {
            super(activity);
            this.activity = activity;
            setWillNotDraw(false);
            setContentDescription("Preparing public navigation fixture");
        }
        View navigation() { return BoostNavigationRecordingDeviceTest.navigation(activity); }
        void prepareBadge() {
            View bar = navigation();
            if (bar == null || !bar.isShown()) return;
            try {
                Class<?> bridge = loader.loadClass(E + "navigation.BoostNativeNavigation");
                Menu menu = (Menu) bridge.getMethod("menu", View.class).invoke(null, bar);
                if (menu.size() == 5) bridge.getMethod("applyInboxBadge", View.class, int.class, int.class)
                        .invoke(null, bar, menu.getItem(3).getItemId(), badge);
            } catch (Exception failure) {
                throw new AssertionError("Native badge fixture failed: " + failure.getClass().getName());
            }
        }
        @Override protected void onDraw(Canvas canvas) {
            View bar = navigation();
            Rect rect = new Rect();
            int[] origin = new int[2];
            getLocationOnScreen(origin);
            boolean shown = bar != null && bar.isShown() && bar.getGlobalVisibleRect(rect);
            rect.offset(-origin[0], -origin[1]);
            if (!publicPattern) {
                int save = canvas.save();
                if (shown) canvas.clipOutRect(rect);
                canvas.drawColor(Color.WHITE);
                canvas.restoreToCount(save);
            }
            if (shown) {
                int width = rect.width() / 5;
                paint.setColor(Color.WHITE);
                canvas.drawRect(rect.left + 3 * width, rect.top, rect.right, rect.bottom, paint);
                paint.setColor(Color.DKGRAY);
                paint.setTextSize(27);
                canvas.drawText("Inbox " + badge, rect.left + 3 * width + 15, rect.centerY(), paint);
                canvas.drawText("(fixture)", rect.left + 3 * width + 15, rect.centerY() + 32, paint);
                canvas.drawText("Profile", rect.left + 4 * width + 15, rect.centerY(), paint);
                canvas.drawText("(fixture)", rect.left + 4 * width + 15, rect.centerY() + 32, paint);
            }
            paint.setColor(publicPattern ? Color.BLACK : Color.WHITE);
            canvas.drawRect(20, publicPattern ? 600 : 90, getWidth() - 20, publicPattern ? 820 : 400, paint);
            paint.setColor(publicPattern ? Color.WHITE : Color.BLACK);
            paint.setTextSize(34);
            int y = publicPattern ? 655 : 150;
            canvas.drawText("Public fixture: " + scenario, 36, y, paint);
            canvas.drawText(caption, 36, y + 65, paint);
            canvas.drawText("Private lists/avatar excluded; no messages opened", 36, y + 130, paint);
            if (prepared) setContentDescription("Public fixture: " + scenario);
            postInvalidateDelayed(80);
        }
    }
    private static <T> T onMain(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get(20, TimeUnit.SECONDS);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
