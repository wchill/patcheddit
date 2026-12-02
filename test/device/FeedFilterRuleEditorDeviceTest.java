/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

@SuppressWarnings("deprecation")
public final class FeedFilterRuleEditorDeviceTest {
    private static final String ACTIVITY = "app.morphe.extension.shared.settings.MorpheSettingsActivity";
    private static final String MUTED = "morphe_feed_filter_muted_authors";
    private static final String COUNT = "morphe_feed_filter_min_post_comment_count";
    private static final String ENABLE_COUNT = "morphe_feed_filter_enable_post_comment_count";
    private static final String SCOPED = "morphe_feed_filter_subreddit_post_title";
    private static final String SUBREDDITS = SCOPED + "_subreddits";
    private static final String BLOCKED_ALL = "morphe_feed_filter_blocked_all";
    private static final String BLOCKED_DISTINGUISHED = "morphe_feed_filter_blocked_distinguished";
    private static final String COMMENT_MODE = "morphe_feed_filter_comment_mode";
    private static final String[] KEYS = {
            MUTED, COUNT, ENABLE_COUNT, SCOPED, SUBREDDITS, BLOCKED_ALL, BLOCKED_DISTINGUISHED, COMMENT_MODE};
    private static final String SEED = "u/Fixture_One\nFixture_Two";
    private static final String SCOPED_SEED = "/r/Fixture_Sub: original\nfixture_sub: second\nother_sub: keep";

    public static void run(Context context, Bundle arguments) throws Exception {
        var instrumentation = PatchedditInstrumentation.instance;
        SharedPreferences prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(context);
        SharedPreferences backup = context.getSharedPreferences("patcheddit_rule_editor_fixture_backup", Context.MODE_PRIVATE);
        if (backup.getBoolean("pending", false)) {
            restore(prefs, backup.getAll());
            check(backup.edit().clear().commit(), "Could not clear previous fixture backup");
        }
        restore(backup, prefs.getAll());
        check(backup.edit().putBoolean("pending", true).commit(), "Could not save fixture backup");
        List<PreferenceActivity> opened = new ArrayList<>();
        Activity nativeSettings = null;
        try {
            check(prefs.edit().putString(MUTED, SEED).putString(COUNT, "3")
                    .putString(SCOPED, SCOPED_SEED).putBoolean(BLOCKED_ALL, true).putBoolean(BLOCKED_DISTINGUISHED, true)
                    .remove(SUBREDDITS).remove(ENABLE_COUNT).remove(COMMENT_MODE).commit(),
                    "Could not seed filter fixture");
            if (context.getPackageName().startsWith("ml.docilealligator.infinityforreddit.")) {
                // Open the host first so the shared activity can inherit its theme just as it does from the app menu.
                nativeSettings = instrumentation.startActivitySync(new Intent()
                        .setClassName(context, "ml.docilealligator.infinityforreddit.activities.SettingsActivity")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            PreferenceActivity filters = (PreferenceActivity) instrumentation.startActivitySync(new Intent()
                    .setClassName(context, ACTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("morphe_screen", "morphe_category_content_filtering"));
            opened.add(filters);
            ListView choices = onMain(() -> openCommentMode(filters));
            instrumentation.waitForIdleSync();
            onMain(() -> {
                check(choices.getCount() == 2 && choices.getCheckedItemPosition() == 0 &&
                        "Hide comments".equals(choices.getItemAtPosition(1)), "The dropdown did not show both choices");
                check(choices.performItemClick(choices.getChildAt(1), 1, choices.getItemIdAtPosition(1)),
                        "Could not click Hide comments");
                return null;
            });
            instrumentation.waitForIdleSync();
            Intent open = onMain(() -> {
                var mode = (ListPreference) filters.findPreference(COMMENT_MODE);
                check("hide".equals(prefs.getString(COMMENT_MODE, "")) && "Hide comments".contentEquals(mode.getEntry()),
                        "Choosing Hide comments did not persist or update the dropdown");
                var blockedAll = (CheckBoxPreference) filters.findPreference(BLOCKED_ALL);
                var distinguished = (CheckBoxPreference) filters.findPreference(BLOCKED_DISTINGUISHED);
                check(!distinguished.isEnabled(), "Hide all did not disable the distinguished-only option");
                blockedAll.setChecked(false);
                check(distinguished.isEnabled() && distinguished.isChecked(),
                        "Turning off Hide all did not restore the distinguished-only option");
                blockedAll.setChecked(true);
                check(!distinguished.isEnabled() && distinguished.isChecked(),
                        "Turning on Hide all did not disable the option while preserving its value");
                var enable = (CheckBoxPreference) filters.findPreference(ENABLE_COUNT);
                var min = filters.findPreference(COUNT);
                check(enable.isChecked() && min.isEnabled(), "Saved comment count did not enable the new toggle");
                enable.setChecked(false);
                check(!min.isEnabled() && "3".equals(prefs.getString(COUNT, "")), "Toggle cleared or left the limit enabled");
                var muted = (PreferenceScreen) filters.findPreference(MUTED);
                check(muted.getIntent() != null, "Tapping the rule row has no submenu to open");
                return muted.getIntent();
            });
            PreferenceActivity rules = open(() -> filters.startActivity(open), opened, MUTED, null);
            instrumentation.waitForIdleSync();
            onMain(() -> {
                ListView list = rules.getListView();
                check(rules.getTitle().toString().contains("Muted authors"), "Wrong rule editor opened");
                EditText input = (EditText) requireView(list, view -> view instanceof EditText);
                check(input.getText().length() == 0 && input.requestFocus(), "New rule field cannot be edited");
                check("Add new rule".contentEquals(input.getHint()), "Missing rule field hint");
                View add = requireView(list, view -> TextUtils.equals("Add rule", view.getContentDescription()));
                input.setText("invalid username!");
                add.performClick();
                check(input.getError() != null && prefs.getString(MUTED, "").endsWith("Fixture_Two"),
                        "Invalid rule was saved");
                input.setText("Fixture_Three");
                add.performClick();
                check(input.getText().length() == 0 && prefs.getString(MUTED, "").endsWith("\nFixture_Three"),
                        "Add did not save or clear the input");
                return null;
            });
            instrumentation.waitForIdleSync();
            pressRemove(rules, "Remove rule: u/Fixture_One", DialogInterface.BUTTON_NEGATIVE);
            check(prefs.getString(MUTED, "").startsWith("u/Fixture_One"), "Cancel deleted a rule");
            pressRemove(rules, "Remove rule: u/Fixture_One", DialogInterface.BUTTON_POSITIVE);
            check("Fixture_Two\nFixture_Three".equals(prefs.getString(MUTED, "")), "Remove did not save the correct list");
            onMain(() -> { rules.finish(); return null; });

            var directory = open(() -> filters.startActivity(filters.findPreference(SCOPED).getIntent()),
                    opened, SCOPED, null);
            onMain(() -> {
                label(directory, "/r/fixture_sub (2 rules)");
                label(directory, "/r/other_sub (1 rule)");
                var input = (EditText) requireView(directory.getListView(), view -> view instanceof EditText);
                check("Add new subreddit".contentEquals(input.getHint()), "Missing subreddit field hint");
                input.setText("/r/EMPTY_sub");
                action(directory, "Add subreddit").performClick();
                check(prefs.getStringSet(SUBREDDITS, Set.of()).contains("empty_sub"), "Empty subreddit was not saved");
                return null;
            });
            instrumentation.waitForIdleSync();
            onMain(() -> { label(directory, "/r/empty_sub (0 rules)"); return null; });
            var subredditRules = open(() -> label(directory, "/r/fixture_sub (2 rules)").performClick(),
                    opened, SCOPED, "fixture_sub");
            onMain(() -> {
                check(TextUtils.equals("/r/fixture_sub", subredditRules.getTitle()), "Wrong subreddit opened");
                requireView(subredditRules.getListView(), view -> view instanceof TextView text
                        && TextUtils.equals("Rules for /r/fixture_sub", text.getText()));
                var input = (EditText) requireView(subredditRules.getListView(), view -> view instanceof EditText);
                input.setText("regex:^example:.*");
                action(subredditRules, "Add rule").performClick();
                check(prefs.getString(SCOPED, "").endsWith("\nfixture_sub: regex:^example:.*"),
                        "Rule was not scoped to the open subreddit");
                subredditRules.finish();
                return null;
            });
            instrumentation.waitForIdleSync();
            onMain(() -> { label(directory, "/r/fixture_sub (3 rules)"); return null; });
            String previous = prefs.getString(SCOPED, "");
            pressRemove(directory, "Remove subreddit: /r/fixture_sub", DialogInterface.BUTTON_NEGATIVE);
            check(previous.equals(prefs.getString(SCOPED, "")), "Cancel deleted subreddit rules");
            pressRemove(directory, "Remove subreddit: /r/fixture_sub", DialogInterface.BUTTON_POSITIVE);
            check("other_sub: keep".equals(prefs.getString(SCOPED, "")), "Delete did not isolate the selected subreddit");
            check(prefs.getStringSet(SUBREDDITS, Set.of()).contains("empty_sub"), "Delete removed another subreddit");
        } finally {
            Activity host = nativeSettings;
            onMain(() -> {
                for (int i = opened.size() - 1; i >= 0; i--) opened.get(i).finish();
                if (host != null) host.finish();
                return null;
            });
            restore(prefs, backup.getAll());
            check(backup.edit().clear().commit(), "Could not clear fixture backup");
        }
    }

    private static ListView openCommentMode(PreferenceActivity filters) {
        var mode = (ListPreference) filters.findPreference(COMMENT_MODE);
        check("Comment filtering mode".contentEquals(mode.getTitle()) && "Collapse comments".contentEquals(mode.getEntry()),
                "The dropdown did not default to Collapse comments");
        var screen = filters.getPreferenceScreen();
        var adapter = screen.getRootAdapter();
        int position = 0;
        while (position < adapter.getCount() && adapter.getItem(position) != mode) position++;
        check(position < adapter.getCount(), "Comment filtering mode was not in the settings list");
        var list = filters.getListView();
        screen.onItemClick(list, null, position + list.getHeaderViewsCount(), adapter.getItemId(position));
        return ((AlertDialog) mode.getDialog()).getListView();
    }

    private static PreferenceActivity open(Runnable launch, List<PreferenceActivity> opened,
                                            String screen, String subreddit) throws Exception {
        var application = opened.get(0).getApplication();
        var ready = new CountDownLatch(1);
        var resumed = new PreferenceActivity[1];
        var callbacks = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity activity) {
                Intent intent = activity.getIntent();
                if (!ACTIVITY.equals(activity.getClass().getName())
                        || !TextUtils.equals(screen, intent.getStringExtra("morphe_screen"))
                        || !TextUtils.equals(subreddit, intent.getStringExtra("morphe_rule_subreddit"))) return;
                resumed[0] = (PreferenceActivity) activity;
                ready.countDown();
            }

            @Override public void onActivityCreated(Activity activity, Bundle state) {}
            @Override public void onActivityStarted(Activity activity) {}
            @Override public void onActivityPaused(Activity activity) {}
            @Override public void onActivityStopped(Activity activity) {}
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
            @Override public void onActivityDestroyed(Activity activity) {}
        };
        application.registerActivityLifecycleCallbacks(callbacks);
        try {
            onMain(() -> { launch.run(); return null; });
            check(ready.await(5, TimeUnit.SECONDS), "Expected submenu did not launch: " + screen + " " + subreddit);
            opened.add(resumed[0]);
            PatchedditInstrumentation.instance.waitForIdleSync();
            return resumed[0];
        } finally {
            application.unregisterActivityLifecycleCallbacks(callbacks);
        }
    }

    private static void pressRemove(PreferenceActivity activity, String description, int button) throws Exception {
        onMain(() -> {
            action(activity, description).performClick();
            var field = activity.getClass().getDeclaredField("visibleDialog");
            field.setAccessible(true);
            var dialog = (AlertDialog) field.get(activity);
            check(dialog != null && dialog.isShowing(), "Deletion confirmation did not appear");
            dialog.getButton(button).performClick();
            return null;
        });
        PatchedditInstrumentation.instance.waitForIdleSync();
    }

    private static View action(PreferenceActivity activity, String description) {
        return requireView(activity.getListView(), view -> TextUtils.equals(description, view.getContentDescription()));
    }

    private static View label(PreferenceActivity activity, String label) {
        return requireView(activity.getListView(), view -> view instanceof TextView text
                && TextUtils.equals(label, text.getText()));
    }

    private static void restore(SharedPreferences preferences, Map<String, ?> values) {
        SharedPreferences.Editor editor = preferences.edit();
        for (String key : KEYS) {
            Object value = values.get(key);
            if (value instanceof String text) editor.putString(key, text);
            else if (value instanceof Boolean checked) editor.putBoolean(key, checked);
            else if (value instanceof Set<?> set) {
                Set<String> names = new HashSet<>();
                for (Object name : set) if (name instanceof String text) names.add(text);
                editor.putStringSet(key, names);
            }
            else editor.remove(key);
        }
        check(editor.commit(), "Could not restore filter fixture preferences");
    }

    private static View requireView(View view, Predicate<View> match) {
        View found = find(view, match);
        check(found != null, "Rule editor control is not visible");
        return found;
    }

    private static View find(View view, Predicate<View> match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = find(group.getChildAt(i), match);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T> T onMain(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        PatchedditInstrumentation.instance.runOnMainSync(task);
        return task.get();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
