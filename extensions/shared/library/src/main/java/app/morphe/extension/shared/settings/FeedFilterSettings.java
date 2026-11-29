/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.settings;

import android.content.SharedPreferences;
import android.util.Log;

import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.fixes.feed.FeedFilterRules;

public final class FeedFilterSettings {
    private static final FeedFilterRules EMPTY = new FeedFilterRules.Builder().build();
    private static volatile FeedFilterRules cached;
    private static final SharedPreferences.OnSharedPreferenceChangeListener LISTENER = (preferences, key) -> {
        if (key == null || key.startsWith(FeedFilterRules.PREFIX)) invalidate();
    };
    private static SharedPreferences preferences;

    private FeedFilterSettings() {}

    public static boolean isPatchIncluded() {
        return false;
    }

    public static FeedFilterRules current() {
        if (!isPatchIncluded()) return EMPTY;
        FeedFilterRules rules = cached;
        return rules != null ? rules : load();
    }

    private static synchronized void invalidate() {
        cached = null;
    }

    private static synchronized FeedFilterRules load() {
        if (cached != null) return cached;
        if (!Utils.isContextSet()) return EMPTY;
        if (preferences == null) {
            preferences = PatchSettings.preferences(Utils.getContext());
            preferences.registerOnSharedPreferenceChangeListener(LISTENER);
        }
        cached = compile(preferences.getAll());
        return cached;
    }

    static void preserveExistingLimits(SharedPreferences preferences) {
        if (!isPatchIncluded()) return;
        Map<String, ?> values = preferences.getAll();
        SharedPreferences.Editor editor = null;
        for (FeedFilterRules.Metric metric : FeedFilterRules.Metric.values()) {
            String key = metric.toggleKey();
            if (values.containsKey(key) || !hasSavedLimit(values, metric)) continue;
            if (editor == null) editor = preferences.edit();
            editor.putBoolean(key, true);
        }
        if (editor != null) editor.apply();
    }

    static FeedFilterRules compile(Map<String, ?> values) {
        Object commentMode = values.get(FeedFilterRules.COMMENT_MODE_KEY);
        boolean hideComments = FeedFilterRules.HIDE_COMMENTS.equals(commentMode);
        if (commentMode != null && !hideComments && !FeedFilterRules.COLLAPSE_COMMENTS.equals(commentMode)) {
            Log.w("PatchedditFeedFilter", "Invalid saved comment filtering mode; using Collapse comments");
        }
        FeedFilterRules.Builder builder = new FeedFilterRules.Builder()
                .collapseComments(!hideComments);
        for (FeedFilterRules.Toggle toggle : FeedFilterRules.Toggle.values()) {
            if (Boolean.TRUE.equals(values.get(toggle.key()))) builder.enable(toggle);
        }
        Object selected = values.get(FeedFilterRules.POST_TYPES_KEY);
        if (selected instanceof Set<?>) {
            for (FeedFilterRules.PostType type : FeedFilterRules.PostType.values()) {
                if (((Set<?>) selected).contains(type.value())) builder.hide(type);
            }
        }
        for (FeedFilterRules.Metric metric : FeedFilterRules.Metric.values()) {
            String key = metric.toggleKey();
            if (values.containsKey(key) && !Boolean.TRUE.equals(values.get(key))) continue;
            String min = text(values, metric.key(true));
            String max = text(values, metric.key(false));
            if (min.isEmpty() && max.isEmpty()) continue;
            try {
                builder.range(metric, min, max);
            } catch (IllegalArgumentException failure) {
                Log.w("PatchedditFeedFilter", "Ignoring invalid saved range for " + metric.name());
            }
        }
        for (FeedFilterRules.Field field : FeedFilterRules.Field.values()) {
            Object value = values.get(field.key());
            if (!(value instanceof String)) continue;
            try {
                builder.rules(field, (String) value);
            } catch (IllegalArgumentException failure) {
                Log.w("PatchedditFeedFilter", "Ignoring invalid saved rules for " + field.key());
            }
        }
        return builder.build();
    }

    private static boolean hasSavedLimit(Map<String, ?> values, FeedFilterRules.Metric metric) {
        return !text(values, metric.key(true)).trim().isEmpty() || !text(values, metric.key(false)).trim().isEmpty();
    }

    private static String text(Map<String, ?> values, String key) {
        Object value = values.get(key);
        return value instanceof String ? (String) value : "";
    }
}
