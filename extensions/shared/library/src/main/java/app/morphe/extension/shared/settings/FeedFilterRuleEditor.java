/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.settings;

import android.content.SharedPreferences;
import android.content.res.TypedArray;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceScreen;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.fixes.feed.FeedFilterRules;

@SuppressWarnings("deprecation")
final class FeedFilterRuleEditor {
    private static final String DRAFT = "morphe_rule_draft";
    private static final String DIRECTORY_HELP = "Add a subreddit by name. Tap a subreddit to manage its rules.";
    private final MorpheSettingsActivity activity;
    private final FeedFilterRules.Field field;
    private final SharedPreferences preferences;
    private final Preference explanation;
    private final PreferenceCategory list;
    private final String subreddit;
    private final boolean directory;
    private String draft;

    FeedFilterRuleEditor(MorpheSettingsActivity activity, PreferenceScreen screen,
                         FeedFilterRules.Field field, String subreddit, Bundle state) {
        this.activity = activity;
        this.field = field;
        this.subreddit = subreddit;
        directory = field.isSubredditScoped() && subreddit == null;
        preferences = PatchSettings.preferences(activity);
        draft = state == null ? "" : state.getString(DRAFT, "");
        if (screen.getPreferenceCount() != 2 || !(screen.getPreference(1) instanceof PreferenceCategory)) {
            throw new IllegalStateException("Missing rule category for " + field.key());
        }
        explanation = screen.getPreference(0);
        list = (PreferenceCategory) screen.getPreference(1);
        if (directory) {
            explanation.setSummary(DIRECTORY_HELP);
            list.setTitle("List of subreddits");
        } else if (subreddit != null) {
            list.setTitle("Rules for /r/" + subreddit);
        }
        list.addPreference(new Composer());
        FeedFilterRuleList model = load();
        if (directory) {
            for (String name : model.subreddits()) insert(name, true);
        }
        // The directory also shows malformed legacy rules so they can be removed.
        for (String rule : model.rulesFor(subreddit)) insert(rule, false);

        ListView view = activity.getListView();
        view.setItemsCanFocus(true);
        view.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        activity.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        view.requestFocus();
    }

    static FeedFilterRules.Field fieldForScreen(String key) {
        if (key == null || !key.startsWith(FeedFilterRules.PREFIX)) return null;
        for (FeedFilterRules.Field field : FeedFilterRules.Field.values()) {
            if (field.key().equals(key)) return field;
        }
        return null;
    }

    void saveState(Bundle state) {
        state.putString(DRAFT, draft);
    }

    void refreshRuleCounts() {
        if (directory) refreshRuleCounts(load());
    }

    private void refreshRuleCounts(FeedFilterRuleList model) {
        Map<String, Integer> counts;
        try {
            counts = model.activeRuleCounts();
            explanation.setSummary(DIRECTORY_HELP);
        } catch (IllegalArgumentException failure) {
            counts = Collections.emptyMap();
            explanation.setSummary(DIRECTORY_HELP + "\nSaved rules are inactive: " + failure.getMessage());
        }
        for (int i = 0; i < list.getPreferenceCount(); i++) {
            Preference entry = list.getPreference(i);
            if (entry instanceof RuleRow) {
                RuleRow row = (RuleRow) entry;
                if (row.subredditRow) row.setRuleCount(counts.getOrDefault(row.item, 0));
            }
        }
    }

    private void add(EditText input) {
        FeedFilterRuleList model = load();
        List<String> items = new ArrayList<>();
        try {
            for (String text : input.getText().toString().split("\n")) {
                items.add(directory ? model.addSubreddit(text) : model.addRule(subreddit, text));
            }
        } catch (IllegalArgumentException failure) {
            input.setError(failure.getMessage());
            return;
        }
        save(model);
        for (String item : items) {
            insert(item, directory);
        }
        input.setText("");
    }

    private void insert(String item, boolean subredditRow) {
        list.addPreference(new RuleRow(item, subredditRow));
    }

    private String subredditsKey() {
        return field.key() + "_subreddits";
    }

    private FeedFilterRuleList load() {
        return new FeedFilterRuleList(field, preferences.getString(field.key(), ""), field.isSubredditScoped()
                ? preferences.getStringSet(subredditsKey(), Collections.emptySet()) : Collections.emptySet());
    }

    private void save(FeedFilterRuleList model) {
        SharedPreferences.Editor editor = preferences.edit().putString(field.key(), model.serialize());
        if (field.isSubredditScoped()) editor.putStringSet(subredditsKey(), model.explicitSubreddits());
        editor.apply();
    }

    private int dp(int size) {
        return Math.round(size * activity.getResources().getDisplayMetrics().density);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setPaddingRelative(dp(16), 0, dp(8), 0);
        return row;
    }

    private ImageButton action(String icon, String label) {
        ImageButton button = new ImageButton(activity);
        button.setContentDescription(label);
        button.setImageDrawable(MorpheSettingsStyle.icon(activity, icon));
        TypedValue ripple = new TypedValue();
        if (activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)) {
            button.setBackgroundResource(ripple.resourceId);
        }
        TypedArray colors = activity.obtainStyledAttributes(new int[]{android.R.attr.textColorSecondary});
        try {
            button.setImageTintList(colors.getColorStateList(0));
        } finally {
            colors.recycle();
        }
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        return button;
    }

    private final class Composer extends Preference {
        Composer() {
            super(activity);
            setPersistent(false);
            setSelectable(false);
        }

        @Override protected View onCreateView(ViewGroup parent) {
            LinearLayout row = row();
            EditText input = new EditText(activity);
            input.setHint(directory ? "Add new subreddits" : "Add new rules");
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            input.setImeOptions(EditorInfo.IME_ACTION_DONE);
            input.setText(draft);
            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    draft = s.toString();
                }
                @Override public void afterTextChanged(Editable s) {}
            });
            input.setOnEditorActionListener((view, action, event) -> {
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                add(input);
                return true;
            });
            row.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            ImageButton plus = action("add", directory ? "Add subreddit" : "Add rule");
            plus.setOnClickListener(ignored -> add(input));
            row.addView(plus);
            return row;
        }
    }

    private final class RuleRow extends Preference {
        private final String item;
        private final boolean subredditRow;
        private int ruleCount;

        RuleRow(String item, boolean subredditRow) {
            super(activity);
            this.item = item;
            this.subredditRow = subredditRow;
            setPersistent(false);
            setSelectable(false);
            if (directory) {
                setOrder(subredditRow ? 1 : 2);
                setTitle(text());
            }
        }

        private String text() {
            if (subredditRow) return "/r/" + item;
            if (directory) return "Invalid subreddit rule: " + item;
            return FeedFilterRuleList.displayText(item, subreddit);
        }

        void setRuleCount(int count) {
            if (ruleCount == count) return;
            ruleCount = count;
            notifyChanged();
        }

        private void confirmRemove() {
            String title = subredditRow ? "Delete " + text() + "?" : "Delete rule?";
            String message = subredditRow ? "This deletes all rules for this subreddit in this list." : text();
            activity.confirmRemoval(title, message, () -> {
                FeedFilterRuleList model = load();
                if (subredditRow) model.removeSubreddit(item);
                else model.removeRule(item);
                save(model);
                list.removePreference(this);
                if (directory) refreshRuleCounts(model);
            });
        }

        @Override protected View onCreateView(ViewGroup parent) {
            LinearLayout row = row();
            TextView label = new TextView(activity);
            label.setTextAppearance(activity, android.R.style.TextAppearance_Material_Body1);
            label.setPaddingRelative(0, dp(8), dp(8), dp(8));
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(action("close", subredditRow ? "Remove subreddit" : "Remove rule"));
            return row;
        }

        @Override protected void onBindView(View view) {
            super.onBindView(view);
            LinearLayout row = (LinearLayout) view;
            TextView label = (TextView) row.getChildAt(0);
            label.setText(subredditRow ? text() + " (" + ruleCount + (ruleCount == 1 ? " rule)" : " rules)") : text());
            label.setOnClickListener(subredditRow ? ignored -> activity.openSubredditRules(field, item) : null);
            label.setClickable(subredditRow);
            label.setFocusable(subredditRow);
            View remove = row.getChildAt(1);
            remove.setContentDescription((subredditRow ? "Remove subreddit: " : "Remove rule: ") + text());
            remove.setOnClickListener(ignored -> confirmRemove());
        }
    }
}
