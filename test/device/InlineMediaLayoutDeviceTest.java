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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.preference.ListPreference;
import android.preference.CheckBoxPreference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceManager;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.URLSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.FutureTask;

/** Run on disposable Boost, Relay, and rif installs with inline media included. */
@SuppressWarnings("deprecation")
public final class InlineMediaLayoutDeviceTest {
    private static final String WIDTH = "morphe_inline_width_percent", ALIGN = "morphe_inline_alignment";
    private static final String LIMIT = "morphe_inline_limit_width", OLD_WIDTH = "morphe_inline_max_width";
    private static final String DISMISS = "morphe_boost_image_dismiss_sensitivity";
    private static final String DISMISS_TOGGLE = "morphe_patch_tune_boost_image_dismissal";
    private static final String PACKAGE = "app.morphe.extension.";
    private static final int COLOR = 0xffe2007d;

    public static void run(Context context, Bundle arguments) throws Exception {
        String app = context.getPackageName();
        boolean boost = app.equals("com.rubenmayayo.reddit"), rif = app.startsWith("com.andrewshu.");
        String extension = boost ? "boost" : rif ? "redditisfun" : "relay";
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String toggle = boost ? "morphe_patch_load_all_inline_media" : "morphe_patch_inline_media";
        // Fixture preferences are not restored: this runs only on disposable installs.
        check(prefs.edit().remove(WIDTH).remove(ALIGN).remove(LIMIT).remove(OLD_WIDTH)
                .putBoolean(toggle, true).putBoolean("pref_comments_inline_media", true)
                .commit(), "Could not initialize inline media settings");
        String nativeSettings = boost ? "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat"
                : rif ? "com.andrewshu.android.reddit.settings.RifSettingsActivity"
                : "reddit.news.preferences.SettingsActivity";
        Activity host = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                .setClassName(context, nativeSettings).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            if (!boost && !rif) verifyRelayEntry(host);
            PreferenceActivity settings = open(context);
            try {
                FutureTask<Void> assertions = new FutureTask<>(() -> {
                    var width = settings.findPreference(WIDTH);
                    var align = (ListPreference) settings.findPreference(ALIGN);
                    check(width != null && align != null && width.isEnabled() && align.isEnabled(), "Missing layout settings");
                    View row = width.getView(null, settings.getListView());
                    layout(row, 481);
                    SeekBar slider = row.findViewById(android.R.id.progress);
                    TextView value = row.findViewById(android.R.id.text1);
                    check(slider.getMax() == 15 && slider.getProgress() == 11 && label(value, 80)
                            && "Left".contentEquals(align.getSummary()), "Unexpected layout defaults");
                    check(toggle.equals(width.getDependency()) && toggle.equals(align.getDependency()),
                            "Layout settings do not depend on the inline media switch");
                    var master = (CheckBoxPreference) settings.findPreference(toggle);
                    master.setChecked(false);
                    check(!width.isEnabled() && !align.isEnabled()
                            && !width.getView(row, settings.getListView()).findViewById(android.R.id.progress).isEnabled(),
                            "Layout controls remained available when inline media was off");
                    master.setChecked(true);
                    width.getView(row, settings.getListView());
                    dragToMinimum(slider);
                    for (int percent = 25; percent <= 100; percent += 5) {
                        check(label(value, percent) && Integer.toString(percent).equals(prefs.getString(WIDTH, "")),
                                "Slider value was not shown or saved: " + percent);
                        for (String alignment : new String[]{"left", "center", "right"}) {
                            align.setValue(alignment);
                            check(prefs.getString(ALIGN, "").equals(alignment), "Alignment did not persist");
                            verifyPreview(settings, extension, percent, alignment, 481, false);
                            verifyPreview(settings, extension, percent, alignment, 337, true);
                        }
                        step(slider, KeyEvent.KEYCODE_DPAD_RIGHT);
                    }
                    check(label(value, 100), "Slider exceeded its upper bound");
                    for (int i = 0; i < 9; i++) step(slider, KeyEvent.KEYCODE_DPAD_LEFT);
                    check(label(value, 55), "Slider did not move backwards in 5-point steps");
                    if (boost) verifyDismissSlider(settings, prefs);
                    if (rif) verifyHoldDelay(settings, prefs);
                    return null;
                });
                PatchedditInstrumentation.instance.runOnMainSync(assertions);
                assertions.get();
            } finally {
                PatchedditInstrumentation.instance.runOnMainSync(settings::finish);
            }
            verifySavedWidth(context, 55);
            check(prefs.edit().putString(WIDTH, "15").commit(), "Could not seed the previous width setting");
            verifySavedWidth(context, 25);
            if (rif) {
                check(prefs.edit().remove(WIDTH).putBoolean(LIMIT, true).putInt(OLD_WIDTH, 35).commit(),
                        "Could not seed previous rif width settings");
                verifySavedWidth(context, 35);
                check("35".equals(prefs.getString(WIDTH, "")), "Active rif width limit did not migrate");
            }
        } finally {
            PatchedditInstrumentation.instance.runOnMainSync(host::finish);
        }
        System.out.println("Verified 48 layout combinations in both a wide LTR and a narrow RTL body.");
    }

    private static void verifyRelayEntry(Activity host) throws Exception {
        var instrumentation = PatchedditInstrumentation.instance;
        var monitor = instrumentation.addMonitor(PACKAGE + "shared.settings.MorpheSettingsActivity", null, false);
        try {
            FutureTask<Void> assertions = new FutureTask<>(() -> {
                ListView list = relayList(host.getWindow().getDecorView());
                check(list != null && list.getHeaderViewsCount() == 0 && list.getFooterViewsCount() == 0,
                        "Relay menu must use its native adapter without extra list headers or footers");
                var adapter = list.getAdapter();
                View entry = adapter.getView(0, null, list);
                View general = adapter.getView(1, null, list);
                List<TextView> custom = new ArrayList<>(), nativeText = new ArrayList<>();
                collectText(entry, custom);
                collectText(general, nativeText);
                check(custom.size() == 2 && nativeText.size() == 2
                                && "Patcheddit".contentEquals(custom.get(0).getText())
                                && "General".contentEquals(nativeText.get(0).getText()),
                        "Patcheddit did not precede Relay's General row");
                layout(entry, 720);
                layout(general, 720);
                check(entry.getHeight() == general.getHeight(), "Relay settings row height differs");
                for (int i = 0; i < custom.size(); i++) {
                    TextView ours = custom.get(i), stock = nativeText.get(i);
                    check(ours.getId() == stock.getId() && ours.getLeft() == stock.getLeft()
                                    && ours.getTop() == stock.getTop()
                                    && ours.getTextSize() == stock.getTextSize()
                                    && ours.getCurrentTextColor() == stock.getCurrentTextColor()
                                    && Objects.equals(ours.getTypeface(), stock.getTypeface()),
                            "Relay settings text does not use native spacing and typography");
                }
                boolean detailPane = list.getChoiceMode() == ListView.CHOICE_MODE_SINGLE;
                if (detailPane) check(list.getCheckedItemPosition() == 1, "Relay did not initially select General");
                check(list.performItemClick(entry, 0, adapter.getItemId(0)), "Relay row did not recognize the click");
                if (detailPane) check(list.getCheckedItemPosition() == 1, "Opening Patcheddit changed the native selection");
                return null;
            });
            instrumentation.runOnMainSync(assertions);
            assertions.get();
            Activity opened = monitor.waitForActivityWithTimeout(5000);
            check(opened != null, "Relay's first row did not open Patcheddit settings");
            instrumentation.runOnMainSync(opened::finish);
        } finally {
            instrumentation.removeMonitor(monitor);
        }
    }

    private static ListView relayList(View view) {
        if (view instanceof ListView list && list.getAdapter() != null
                && list.getAdapter().getClass().getName().equals("reddit.news.adapters.PreferenceHeaderAdapter")) {
            return list;
        }
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            ListView found = relayList(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private static void collectText(View view, List<TextView> text) {
        if (view instanceof TextView value) text.add(value);
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            collectText(group.getChildAt(i), text);
        }
    }

    private static void verifyHoldDelay(PreferenceActivity settings, SharedPreferences prefs) {
        String key = "morphe_inline_hold_delay";
        String dependency = "morphe_inline_long_press";
        prefs.edit().remove(key).apply();
        var hold = (CheckBoxPreference) settings.findPreference(dependency);
        hold.setChecked(true);
        var delay = settings.findPreference(key);
        check("Long press delay".contentEquals(delay.getTitle()) && dependency.equals(delay.getDependency()),
                "The delay slider lost its descriptor or hold toggle");
        View row = delay.getView(null, settings.getListView());
        layout(row, 481);
        SeekBar slider = row.findViewById(android.R.id.progress);
        TextView label = row.findViewById(android.R.id.text1);
        check("250 ms".contentEquals(label.getText()) && label.getLeft() >= slider.getRight(),
                "The default delay is not displayed on the right");
        step(slider, KeyEvent.KEYCODE_DPAD_RIGHT);
        check("300 ms".contentEquals(label.getText()) && prefs.getInt(key, 0) == 300,
                "The displayed hold delay did not update and persist");
        hold.setChecked(false);
        check(!delay.getView(row, settings.getListView()).findViewById(android.R.id.progress).isEnabled(),
                "The slider remained enabled after turning off hold-to-select");
        hold.setChecked(true);
    }

    private static void verifyDismissSlider(PreferenceActivity settings, SharedPreferences prefs) {
        prefs.edit().remove(DISMISS).apply();
        var preference = settings.findPreference(DISMISS);
        check(preference != null && DISMISS_TOGGLE.equals(preference.getDependency()),
                "Missing sensitivity slider or its controlling patch switch");
        View row = preference.getView(null, settings.getListView());
        layout(row, 481);
        TextView title = row.findViewById(android.R.id.title);
        TextView summary = row.findViewById(android.R.id.summary);
        TextView value = row.findViewById(android.R.id.text1);
        SeekBar slider = row.findViewById(android.R.id.progress);
        check("Swipe image away faster".contentEquals(title.getText())
                        && summary.getVisibility() == View.VISIBLE && summary.getHeight() > 0
                        && summary.getText().toString().contains("Sensitivity score")
                        && (title.getGravity() & Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) == Gravity.START
                        && (summary.getGravity() & Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) == Gravity.START,
                "Sensitivity title or description did not render left-aligned");
        check("100".contentEquals(value.getText()) && slider.getProgress() == slider.getMax(),
                "Sensitivity did not display its default");
        dragToMinimum(slider);
        check("12".contentEquals(value.getText()) && prefs.getInt(DISMISS, -1) == 12,
                "Sensitivity could not be set to Boost's original behavior");
        step(slider, KeyEvent.KEYCODE_DPAD_RIGHT);
        check("13".contentEquals(value.getText()) && prefs.getInt(DISMISS, -1) == 13,
                "Sensitivity did not progress by one point");
        prefs.edit().putInt(DISMISS, 50).apply();
        preference.getView(row, settings.getListView());
        check("50".contentEquals(value.getText()), "Sensitivity did not retain the existing integer setting");
    }

    private static void verifySavedWidth(Context context, int percent) throws Exception {
        PreferenceActivity settings = open(context);
        try {
            FutureTask<Void> verify = new FutureTask<>(() -> {
                View row = settings.findPreference(WIDTH).getView(null, settings.getListView());
                check(label(row.findViewById(android.R.id.text1), percent), "Unexpected saved width: " + percent);
                return null;
            });
            PatchedditInstrumentation.instance.runOnMainSync(verify);
            verify.get();
        } finally {
            PatchedditInstrumentation.instance.runOnMainSync(settings::finish);
        }
    }

    private static boolean label(TextView value, int percent) {
        return (percent + "%").contentEquals(value.getText());
    }

    private static void dragToMinimum(SeekBar slider) {
        int x = slider.getPaddingLeft();
        int y = slider.getHeight() / 2;
        long start = android.os.SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP}) {
            float position = action == MotionEvent.ACTION_DOWN ? slider.getWidth() * .75f : x;
            MotionEvent event = MotionEvent.obtain(start, android.os.SystemClock.uptimeMillis(), action, position, y, 0);
            try { slider.dispatchTouchEvent(event); }
            finally { event.recycle(); }
        }
    }

    private static void step(SeekBar slider, int key) {
        slider.onKeyDown(key, new KeyEvent(KeyEvent.ACTION_DOWN, key));
    }

    private static PreferenceActivity open(Context context) {
        return (PreferenceActivity) PatchedditInstrumentation.instance.startActivitySync(new Intent()
                .setClassName(context, PACKAGE + "shared.settings.MorpheSettingsActivity")
                .putExtra("morphe_screen", "morphe_category_media").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private static void verifyPreview(Activity context, String extension, int percent, String alignment,
                                      int width, boolean rtl) throws Exception {
        String name = PACKAGE + extension + ".media.InlineMedia";
        var renderer = context.getClassLoader().loadClass(name);
        String url = "https://i.imgur.com/layout.png";
        SpannableString text = new SpannableString("Fixture");
        text.setSpan(new URLSpan(url), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView body = new TextView(context);
        body.setLayoutParams(new LinearLayout.LayoutParams(width, -2));
        body.setPadding(17, 0, 29, 0);
        body.setTextDirection(rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        Drawable image = new ColorDrawable(COLOR) {
            @Override public int getIntrinsicWidth() { return 600; }
            @Override public int getIntrinsicHeight() { return 300; }
        };
        View rendered;
        Object preview = null;
        if (extension.equals("boost")) {
            LinearLayout container = new LinearLayout(context);
            container.setOrientation(LinearLayout.VERTICAL);
            body.setText(text);
            container.addView(body, new LinearLayout.LayoutParams(-1, -2));
            renderer.getMethod("bind", LinearLayout.class, Object.class).invoke(null, container, null);
            check(container.getChildAt(1) instanceof ImageView, "Boost did not insert an inline preview");
            ((ImageView) container.getChildAt(1)).setImageDrawable(image);
            rendered = container;
        } else {
            layout(body, width);
            renderer.getMethod("setText", TextView.class, CharSequence.class).invoke(null, body, text);
            var spanClass = context.getClassLoader().loadClass(name + (extension.equals("relay") ? "$Preview" : "$Slot"));
            Spanned spanned = (Spanned) body.getText();
            Object[] spans = spanned.getSpans(0, spanned.length(), spanClass);
            check(spans.length == 1, "Could not find the native inline span");
            preview = spans[0];
            if (extension.equals("relay")) {
                var aspect = context.getClassLoader().loadClass(name + "$Aspect").getDeclaredConstructor(int.class, int.class);
                aspect.setAccessible(true);
                field(spanClass, "aspect").set(preview, aspect.newInstance(600, 300));
                field(spanClass, "drawable").set(preview, image);
            } else {
                var decoded = context.getClassLoader().loadClass(PACKAGE + "redditisfun.media.MediaLoader$Decoded")
                        .getDeclaredConstructor(Drawable.class, long.class);
                decoded.setAccessible(true);
                field(spanClass, "decoded").set(preview, decoded.newInstance(image, 0L));
                field(spanClass, "aspect").setFloat(preview, 2);
            }
            rendered = body;
        }
        layout(rendered, width);
        int available = width - 46, expectedWidth = available * percent / 100;
        // Check the actual painted pixels, not the renderer's reported width or alignment.
        Bitmap bitmap = Bitmap.createBitmap(width, rendered.getHeight(), Bitmap.Config.ARGB_8888);
        int left = width, right = 0, top = rendered.getHeight(), bottom = 0;
        try {
            rendered.draw(new Canvas(bitmap));
            int[] row = new int[width];
            for (int y = 0; y < bitmap.getHeight(); y++) {
                bitmap.getPixels(row, 0, width, 0, y, width, 1);
                for (int x = 0; x < width; x++) if (row[x] == COLOR) {
                    left = Math.min(left, x); right = Math.max(right, x + 1);
                    top = Math.min(top, y); bottom = y + 1;
                }
            }
        } finally { bitmap.recycle(); }
        int expectedLeft = 17 + (alignment.equals("right") ? available - expectedWidth
                : alignment.equals("center") ? (available - expectedWidth) / 2 : 0);
        check(Math.abs(left - expectedLeft) <= 1 && Math.abs(right - left - expectedWidth) <= 1
                        && Math.abs(2 * (bottom - top) - expectedWidth) <= 4,
                extension + " " + percent + "% " + alignment + " rtl=" + rtl + " painted "
                        + left + ".." + right + " x " + (bottom - top) + "; wanted " + expectedLeft + " + " + expectedWidth);
        if (extension.equals("relay")) {
            Method outside = renderer.getMethod("outsidePreviewTarget", TextView.class, MotionEvent.class);
            check(!outside(outside, body, (left + right) / 2, (top + bottom) / 2)
                            && outside(outside, body, left + 1, (top + bottom) / 2),
                    "Relay's tap target did not move with the preview");
        } else if (extension.equals("redditisfun")) {
            Method bounds = preview.getClass().getDeclaredMethod("bounds", TextView.class);
            bounds.setAccessible(true);
            check((Boolean) bounds.invoke(preview, body), "rif preview had no tap or player bounds");
            RectF box = (RectF) field(preview.getClass(), "box").get(preview);
            check(Math.abs(box.left - left) <= 1 && Math.abs(box.right - right) <= 1,
                    "rif tap/player bounds did not move with the preview");
        }
    }

    private static boolean outside(Method method, TextView view, float x, float y) throws Exception {
        MotionEvent event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0);
        try { return (Boolean) method.invoke(null, view, event); }
        finally { event.recycle(); }
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void layout(View view, int width) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        view.layout(0, 0, width, view.getMeasuredHeight());
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
