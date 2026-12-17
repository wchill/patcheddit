/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Actual attached IndentViews, including GPU-window pixels rather than result-only text. */
public final class BoostAttachedDepthDeviceTest {
    private static final String ENABLED = "morphe_patch_repeat_boost_thread_level_colors";
    private static final int[] COLORS = {Color.TRANSPARENT, Color.RED, Color.GREEN, Color.BLUE};

    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "33-attached-depth")) {
            Activity activity = scope.publicHost("Attached native lines/bars, repeated depths, light/dark");
            scope.recordingReady();
            scope.preferences.edit().putBoolean(ENABLED, true).commit();
            for (boolean night : new boolean[]{false, true}) {
                for (int style : new int[]{0, 1, 2}) {
                    Scene scene = BoostNativeUiSupport.onMain(() -> scene(scope, activity, night, style, COLORS));
                    Thread.sleep(400);
                    verifyWindow(activity, scene, true);
                    scope.event("attached-native-window-rgb-pass night=" + night + " style=" + style);
                    if (scope.record) Thread.sleep(2200);
                }
            }
            scope.preferences.edit().putBoolean(ENABLED, false).commit();
            Scene disabled = BoostNativeUiSupport.onMain(() -> scene(scope, activity, false, 1, COLORS));
            Thread.sleep(350);
            verifyWindow(activity, disabled, false);
            scope.event("disabled-deep-level-does-not-repeat");
            if (scope.record) Thread.sleep(2200);
            scope.preferences.edit().putBoolean(ENABLED, true).commit();
            Scene monochrome = BoostNativeUiSupport.onMain(() -> scene(scope, activity, true, 2,
                    new int[]{Color.TRANSPARENT, Color.GRAY, Color.GRAY, Color.GRAY}));
            Thread.sleep(350);
            Bitmap gray = BoostNativeUiSupport.window(activity);
            try {
                Rect last = BoostNativeUiSupport.windowBounds(activity, monochrome.views.get(monochrome.views.size() - 1));
                BoostNativeUiSupport.check(BoostNativeUiSupport.colorPixels(gray, last, Color.GRAY) > 0,
                        "Noncolor native indicator palette changed");
            } finally { gray.recycle(); }
            scope.event("noncolor-palette-preserved");
            Scene empty = BoostNativeUiSupport.onMain(() -> scene(scope, activity, false, 1, new int[]{}));
            Thread.sleep(300);
            Bitmap bitmap = BoostNativeUiSupport.window(activity);
            bitmap.recycle();
            scope.event("empty-palette-and-root-safe");
            if (scope.record) Thread.sleep(1800);
        }
    }

    private static Scene scene(BoostNativeUiSupport scope, Activity activity, boolean night, int style, int[] colors)
            throws Exception {
        BoostNativeUiSupport.check(scope.preferences.edit().putString("pref_indent_style", Integer.toString(style)).commit(),
                "Could not set native constructor's indent style");
        Configuration configuration = new Configuration(activity.getResources().getConfiguration());
        configuration.uiMode = (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (night ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        ContextThemeWrapper themed = new ContextThemeWrapper(activity, activity.getTheme());
        themed.applyOverrideConfiguration(configuration);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(24, 80, 24, 24);
        rows.setBackgroundColor(night ? Color.BLACK : Color.WHITE);
        TextView heading = new TextView(activity);
        heading.setText("Public fixture: 33-attached-depth\nActual attached native IndentView\n"
                + (night ? "Dark" : "Light") + " theme · native style " + style
                + "\n" + (scope.preferences.getBoolean(ENABLED, true) ? "Repeat enabled" : "Repeat disabled"));
        heading.setTextSize(19); heading.setTextColor(night ? Color.WHITE : Color.BLACK);
        rows.addView(heading);
        Scene result = new Scene();
        for (int depth : new int[]{0, 1, 2, 3, 4, 6, 7, 12, 13, 20}) {
            TextView label = new TextView(activity);
            label.setText("Native depth " + depth);
            label.setTextColor(night ? Color.WHITE : Color.BLACK);
            label.setTextSize(16); rows.addView(label);
            FrameLayout cell = new FrameLayout(themed);
            rows.addView(cell, new LinearLayout.LayoutParams(-1, 56));
            View indent = (View) scope.loader.loadClass("com.rubenmayayo.reddit.ui.customviews.IndentView")
                    .getConstructor(Context.class, android.util.AttributeSet.class).newInstance(themed, null);
            indent.getClass().getMethod("setColors", int[].class).invoke(indent, (Object) colors);
            indent.getClass().getMethod("setIndentLevel", int.class).invoke(indent, depth);
            BoostNativeUiSupport.check(BoostNativeUiSupport.field(indent.getClass(), "B").getInt(indent) == style,
                    "Native constructor did not apply line/bar style");
            indent.setBackgroundColor(Color.TRANSPARENT);
            // Native onDraw uses getTop()/getLeft() in its own canvas. Native comment
            // holders put it at (0,0); direct vertical-list insertion clips all color.
            cell.addView(indent, new FrameLayout.LayoutParams(-2, 48));
            result.views.add(indent); result.depths.add(depth);
        }
        activity.setContentView(rows);
        return result;
    }

    private static void verifyWindow(Activity activity, Scene scene, boolean enabled) throws Exception {
        Bitmap pixels = BoostNativeUiSupport.window(activity);
        try {
            for (int i = 0; i < scene.views.size(); i++) {
                View view = scene.views.get(i);
                int depth = scene.depths.get(i);
                BoostNativeUiSupport.check(view.getTop() == 0 && view.getLeft() == 0,
                        "Fixture does not reproduce the native holder's local origin");
                if (depth == 0) continue;
                Rect rect = BoostNativeUiSupport.windowBounds(activity, view);
                if (enabled || depth < COLORS.length) {
                    int color = COLORS[(depth - 1) % (COLORS.length - 1) + 1];
                    BoostNativeUiSupport.check(BoostNativeUiSupport.colorPixels(pixels, rect, color) > 0,
                            "Actual attached native window lacks expected repeated color at depth " + depth);
                } else {
                    // Earlier levels still draw in multi-line mode; the deepest native
                    // stripe must remain transparent rather than recycling the first color.
                    Bitmap local = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
                    try {
                        BoostNativeUiSupport.onMain(() -> { view.draw(new android.graphics.Canvas(local)); return null; });
                        int[] palette = (int[]) BoostNativeUiSupport.field(view.getClass(), "b").get(view);
                        BoostNativeUiSupport.check(palette.length == 4, "Native palette changed");
                        int right = view.getWidth() - 1;
                        BoostNativeUiSupport.check(local.getPixel(right, 20) != Color.RED,
                                "Disabled deepest stripe still repeats");
                    } finally { local.recycle(); }
                }
            }
        } finally { pixels.recycle(); }
    }

    private static final class Scene {
        final List<View> views = new ArrayList<>();
        final List<Integer> depths = new ArrayList<>();
    }
}
