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
import android.os.Bundle;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Real native FAB behavior methods and clearance helpers; only owned public widgets. */
@SuppressWarnings("deprecation")
public final class BoostFabDeviceTest {
    private Activity activity;
    private ClassLoader loader;
    private LinearLayout rows;
    private ViewGroup coordinator;
    private boolean record;

    public static void run(Context context, Bundle args) throws Exception {
        new BoostFabDeviceTest().verify(context, args);
    }

    private void verify(Context context, Bundle args) throws Exception {
        loader = context.getClassLoader();
        record = "true".equals(args.getString("record"));
        String scenario = args.getString("case", "12-fab-scroll");
        String key = "morphe_patch_fix_boost_fab_nested_scroll";
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        Object before = prefs.getAll().get(key);
        try {
            check(prefs.edit().putBoolean(key, true).commit(), "Could not enable FAB fallback");
            activity = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                    .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            onMain(() -> {
                rows = new LinearLayout(activity);
                rows.setOrientation(LinearLayout.VERTICAL);
                rows.setPadding(24, 24, 24, 24);
                rows.setBackgroundColor(Color.WHITE);
                activity.setContentView(rows);
                label("Public fixture: " + scenario);
                label("Native widgets/behaviors; no post, account or server mutation");
                coordinator = (ViewGroup) type("androidx.coordinatorlayout.widget.CoordinatorLayout")
                        .getConstructor(Context.class, AttributeSet.class).newInstance(activity, null);
                rows.addView(coordinator, new LinearLayout.LayoutParams(-1, 900));
                return null;
            });
            await(() -> onMain(() -> coordinator.isAttachedToWindow() && coordinator.getWidth() > 0
                    && coordinator.getHeight() > 0), "Owned native FAB coordinator did not attach and lay out");
            if (record) Thread.sleep(8000);
            if (scenario.equals("43-fab-clearance")) clearance();
            else {
                for (String behaviorName : new String[]{"ScrollAwareFABBehavior", "ScrollAwareFABMiniBehavior",
                        "ScrollAwareFABMenuBehavior"}) {
                    boolean menu = behaviorName.contains("Menu");
                    View child = onMain(() -> child(menu));
                    if (menu) onMain(() -> {
                        child.getClass().getMethod("onFinishInflate").invoke(child);
                        ((ImageView) child.getClass().getMethod("getMenuIconView").invoke(child))
                                .setImageResource(android.R.drawable.ic_input_add);
                        return null;
                    });
                    Class<?> type = type("com.rubenmayayo.reddit.ui.customviews." + behaviorName);
                    Object behavior = type.getConstructor(Context.class, AttributeSet.class).newInstance(activity, null);
                    Method scroll = type.getMethod("s", coordinator.getClass(), View.class, View.class,
                            int.class, int.class, int.class, int.class);
                    View nested = onMain(() -> {
                        android.widget.ScrollView view = new android.widget.ScrollView(activity);
                        TextView content = new TextView(activity); content.setText("Owned nested child\n".repeat(80));
                        content.setMinHeight(2000);
                        view.addView(content, new android.widget.ScrollView.LayoutParams(-1, 2000));
                        coordinator.addView(view, 0, params(-1, 500, Gravity.TOP));
                        return view;
                    });
                    try {
                        await(() -> onMain(() -> nested.getHeight() > 0
                                        && ((ViewGroup) nested).getChildAt(0).getHeight() > nested.getHeight()),
                                "Owned nested ScrollView did not lay out its scrollable child");
                    } catch (AssertionError failure) {
                        throw new AssertionError(onMain(() -> "Owned nested viewport=" + nested.getWidth() + "x" + nested.getHeight()
                                + " child=" + ((ViewGroup) nested).getChildAt(0).getWidth() + "x"
                                + ((ViewGroup) nested).getChildAt(0).getHeight() + " coordinator="
                                + coordinator.getWidth() + "x" + coordinator.getHeight() + " attached=" + nested.isAttachedToWindow()), failure);
                    }
                    onMain(() -> { scroll.invoke(behavior, coordinator, child, nested, 0, 0, 0, 0); return null; });
                    Thread.sleep(250);
                    check(onMain(() -> !hidden(child)), "No native child movement changed the FAB");
                    onMain(() -> {
                        nested.scrollTo(0, 1);
                        check(nested.getScrollY() == 1, "Owned nested child did not actually move");
                        scroll.invoke(behavior, coordinator, child, nested, 0, 0, 0, 1);
                        return null;
                    });
                    await(() -> onMain(() -> hidden(child)), behaviorName + " ignored tiny nested-child movement");
                    Thread.sleep(350);
                    onMain(() -> {
                        nested.scrollTo(0, 0);
                        scroll.invoke(behavior, coordinator, child, nested, 0, 0, 0, -1);
                        return null;
                    });
                    await(() -> onMain(() -> !hidden(child)), behaviorName + " ignored tiny top-boundary reverse movement");
                    onMain(() -> { coordinator.removeView(nested); return null; });
                    onMain(() -> { scroll.invoke(behavior, coordinator, child, rows, 0, 0, 0, 400); return null; });
                    await(() -> onMain(() -> hidden(child)), behaviorName + " ignored unconsumed downward scroll");
                    Thread.sleep(600);
                    onMain(() -> { label(behaviorName + ": hidden for dyConsumed=0, dyUnconsumed>0"); return null; });
                    if (record) Thread.sleep(1500);
                    onMain(() -> { scroll.invoke(behavior, coordinator, child, rows, 0, 0, 0, -400); return null; });
                    await(() -> onMain(() -> !hidden(child)), behaviorName + " did not return on reverse scroll");
                    await(() -> onMain(() -> {
                        View button = child;
                        if (menu) {
                            Field field = child.getClass().getDeclaredField("z"); field.setAccessible(true);
                            button = (View) field.get(child);
                        }
                        android.graphics.Rect visible = new android.graphics.Rect();
                        return button.isAttachedToWindow() && button.getWidth() > 0 && button.getHeight() > 0
                                && button.getGlobalVisibleRect(visible) && visible.width() > 0 && visible.height() > 0;
                    }), behaviorName + " returned logically but actual native button is not attached/visible");
                    onMain(() -> { label(behaviorName + ": shown again on reverse unconsumed scroll"); return null; });
                    if (record) Thread.sleep(1500);
                    check(prefs.edit().putBoolean(key, false).commit(), "Could not disable FAB fallback");
                    onMain(() -> { scroll.invoke(behavior, coordinator, child, rows, 0, 0, 0, 400); return null; });
                    Thread.sleep(400);
                    check(onMain(() -> !hidden(child)), "Disabled fallback changed native zero-consumed behavior");
                    check(prefs.edit().putBoolean(key, true).commit(), "Could not restore FAB fallback");
                    onMain(() -> { coordinator.removeView(child); return null; });
                }
            }
            Bundle result = new Bundle();
            result.putString("stream", "PASS " + scenario + " native widget geometry/behavior; all state synthetic\n");
            PatchedditInstrumentation.instance.sendStatus(0, result);
            if (record) Thread.sleep(2500);
        } finally {
            if (activity != null) onMain(() -> { activity.finish(); return null; });
            SharedPreferences.Editor restore = prefs.edit();
            if (before == null) restore.remove(key); else restore.putBoolean(key, (Boolean) before);
            check(restore.commit(), "Could not restore FAB option");
        }
    }

    private void clearance() throws Exception {
        View fab = onMain(() -> child(false));
        View bar = onMain(() -> {
            View view = (View) type("com.google.android.material.bottomnavigation.BottomNavigationView")
                    .getConstructor(Context.class, AttributeSet.class).newInstance(activity, null);
            view.setBackgroundColor(Color.DKGRAY);
            coordinator.addView(view, params(-1, 180, Gravity.BOTTOM));
            return view;
        });
        PatchedditInstrumentation.instance.waitForIdleSync();
        Class<?> helper = type("app.morphe.extension.boost.utils.BoostFabClearance");
        Method change = helper.getMethod("onDependentViewChanged", ViewGroup.class, View.class);
        onMain(() -> { change.invoke(null, coordinator, fab); return null; });
        check(onMain(() -> fab.getBottom() + fab.getTranslationY() <= bar.getTop() + 1),
                "FAB overlaps native bottom-navigation dependency");
        onMain(() -> { label("Happy: native FAB lifted above bottom navigation"); return null; });
        if (record) Thread.sleep(2000);
        java.util.List<View> menuActions = new java.util.ArrayList<>();
        View expanded = onMain(() -> {
            ViewGroup menu = (ViewGroup) child(true);
            menu.setLayoutParams(params(-1, -2, Gravity.BOTTOM | Gravity.RIGHT));
            Class<?> button = type("com.rubenmayayo.reddit.ui.customviews.fab.FloatingActionSubmenu");
            for (int i = 0; i < 2; i++) {
                View action = (View) button.getConstructor(Context.class, AttributeSet.class).newInstance(activity, null);
                button.getMethod("setLabelText", String.class).invoke(action, i == 0
                        ? "Owned longest expanded menu label without any account or server action"
                        : "Owned second menu action");
                menu.addView(action, new ViewGroup.MarginLayoutParams(160, 160));
                menuActions.add(action);
            }
            menu.getClass().getMethod("onFinishInflate").invoke(menu);
            menu.getClass().getMethod("c", boolean.class).invoke(menu, false);
            return menu;
        });
        Thread.sleep(600);
        check(onMain(() -> menuActions.stream().allMatch(action -> action.isShown()
                        && action.getAlpha() > .9f && action.getScaleY() > .9f)),
                "Actual native menu actions did not expand");
        onMain(() -> { change.invoke(null, coordinator, expanded); return null; });
        check(onMain(() -> expanded.getBottom() + expanded.getTranslationY() <= bar.getTop() + 1),
                "Actual expanded native menu overlaps navigation");
        onMain(() -> {
            var params = bar.getLayoutParams(); params.height = 260; bar.setLayoutParams(params);
            return null;
        });
        Thread.sleep(350);
        onMain(() -> { change.invoke(null, coordinator, expanded); return null; });
        check(onMain(() -> expanded.getBottom() + expanded.getTranslationY() <= bar.getTop() + 1),
                "Changed measured native bar height left expanded menu overlapping");
        onMain(() -> {
            coordinator.removeView(expanded);
            var params = bar.getLayoutParams(); params.height = 180; bar.setLayoutParams(params);
            label("Edge: actual expanded native menu/long labels remain above changed native bar height");
            return null;
        });
        View obstruction = onMain(() -> {
            TextView view = new TextView(activity);
            view.setText("Synthetic foreign Snackbar");
            view.setTextColor(Color.WHITE);
            view.setBackgroundColor(Color.BLACK);
            ViewGroup root = activity.findViewById(android.R.id.content);
            int[] a = new int[2], b = new int[2];
            coordinator.getLocationInWindow(a); root.getLocationInWindow(b);
            FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(-1, 120);
            layout.topMargin = a[1] - b[1] + coordinator.getHeight() - 340;
            root.addView(view, layout);
            helper.getMethod("trackForeignObstruction", ViewGroup.class, View.class)
                    .invoke(null, coordinator, view);
            return view;
        });
        await(() -> onMain(() -> {
            int[] a = new int[2], b = new int[2];
            coordinator.getLocationInWindow(a); obstruction.getLocationInWindow(b);
            return fab.getBottom() + fab.getTranslationY() <= b[1] - a[1] + 1;
        }), "Foreign Snackbar did not automatically update FAB clearance");
        onMain(() -> { label("Edge: foreign-host Snackbar also clears the FAB"); return null; });
        if (record) Thread.sleep(2000);
        onMain(() -> {
            ((ViewGroup) obstruction.getParent()).removeView(obstruction);
            bar.setVisibility(View.GONE);
            helper.getMethod("onDependentViewRemoved", ViewGroup.class, View.class, View.class)
                    .invoke(null, coordinator, fab, bar);
            check(Math.abs(fab.getTranslationY()) <= 1, "Removed/hidden dependencies left extra clearance");
            label("Sad/edge: detached/hidden obstructions release extra spacing");
            return null;
        });
    }

    private View child(boolean menu) throws Exception {
        Class<?> type = type(menu ? "com.rubenmayayo.reddit.ui.customviews.fab.FloatingActionMenu"
                : "com.google.android.material.floatingactionbutton.FloatingActionButton");
        View child = (View) type.getConstructor(Context.class, AttributeSet.class).newInstance(activity, null);
        if (child instanceof ImageButton) ((ImageButton) child).setImageResource(android.R.drawable.ic_input_add);
        coordinator.addView(child, params(menu ? 300 : 160, menu ? 300 : 160, Gravity.BOTTOM | Gravity.RIGHT));
        child.setContentDescription("Synthetic native floating action button");
        return child;
    }
    private ViewGroup.LayoutParams params(int width, int height, int gravity) throws Exception {
        Object layout = type("androidx.coordinatorlayout.widget.CoordinatorLayout$f")
                .getConstructor(ViewGroup.MarginLayoutParams.class)
                .newInstance(new ViewGroup.MarginLayoutParams(width, height));
        Field field = layout.getClass().getDeclaredField("c");
        field.setAccessible(true);
        field.setInt(layout, gravity);
        ((ViewGroup.MarginLayoutParams) layout).rightMargin = 24;
        return (ViewGroup.LayoutParams) layout;
    }
    private static boolean hidden(View view) {
        if (view.getClass().getName().endsWith(".FloatingActionMenu")) {
            try {
                Field submenu = view.getClass().getDeclaredField("z");
                submenu.setAccessible(true);
                View button = (View) submenu.get(view);
                return (Boolean) button.getClass().getMethod("o").invoke(button);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Native submenu hidden-state lookup failed", failure);
            }
        }
        return view.getVisibility() != View.VISIBLE || view.getAlpha() < .1f
                || (view.getHeight() > 0 && view.getTranslationY() >= view.getHeight() * .9f);
    }
    private Class<?> type(String name) throws Exception { return loader.loadClass(name); }
    private void label(String value) {
        TextView text = new TextView(activity);
        text.setText(value); text.setTextColor(Color.BLACK); text.setTextSize(17);
        rows.addView(text);
    }
    private static void await(Callable<Boolean> value, String error) throws Exception {
        long end = SystemClock.elapsedRealtime() + 5000;
        while (SystemClock.elapsedRealtime() < end) {
            if (value.call()) return;
            Thread.sleep(60);
        }
        throw new AssertionError(error);
    }
    private static <T> T onMain(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get(20, TimeUnit.SECONDS);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
