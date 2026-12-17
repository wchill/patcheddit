/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.content.Context;
import android.os.Bundle;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Finite compiled filter-rule matrix on native parsed models; native UI is covered separately. */
public final class BoostFilterRuleMatrixDeviceTest {
    private static final List<String> failures = new ArrayList<>();
    public static void run(Context context, Bundle args) throws Exception {
        failures.clear();
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "46-native-filter-rule-matrix")) {
            Class<?> filter = scope.loader.loadClass("app.morphe.extension.shared.fixes.feed.ModelFeedFilter");
            String[][] rules = {
                    {"post_title", "keyword:fixture match", "title", "FIXTURE MATCH title"},
                    {"post_title", "regex:^Fixture [0-9]+$", "title", "Fixture 123"},
                    {"post_flair", "patcheddit: exact:Owned Flair", "link_flair_text", "Owned Flair"},
                    {"post_user_flair", "patcheddit: Owned Author", "author_flair_text", "Owned Author"},
                    {"post_domain", "*.example.test", "domain", "media.example.test"},
                    {"post_community", "PaTcHeDdIt", "subreddit", "patcheddit"},
                    {"muted_authors", "u/Fixture_Author", "author", "fixture_author"},
            };
            for (String[] rule : rules) {
                clear(scope);
                scope.preferences.edit().putString("morphe_feed_filter_" + rule[0], rule[1]).commit();
                JSONObject data = post().put(rule[2], rule[3]);
                if (rule[0].equals("post_domain")) data.put("is_self", false)
                        .put("url", "https://media.example.test/fixture.png");
                check(scope, filter, data, true, "native-" + rule[0]);
            }
            clear(scope);
            scope.preferences.edit().putBoolean("morphe_feed_filter_blocked_distinguished", true).commit();
            JSONObject blocked = post().put("author_is_blocked", true).put("distinguished", "moderator");
            check(scope, filter, blocked, true, "blocked-distinguished");
            blocked.put("distinguished", JSONObject.NULL);
            check(scope, filter, blocked, false, "blocked-ordinary-not-distinguished");
            scope.preferences.edit().putBoolean("morphe_feed_filter_blocked_all", true).commit();
            check(scope, filter, blocked, true, "blocked-all");
            for (String metric : new String[]{"post_score", "post_comment_count"}) {
                clear(scope);
                scope.preferences.edit().putBoolean("morphe_feed_filter_enable_" + metric, true)
                        .putString("morphe_feed_filter_min_" + metric, "5")
                        .putString("morphe_feed_filter_max_" + metric, "20").commit();
                String key = metric.equals("post_score") ? "score" : "num_comments";
                for (int value : new int[]{4, 5, 20, 21}) check(scope, filter, post().put(key, value),
                        value < 5 || value > 20, metric + "-boundary-" + value);
                if (metric.equals("post_score")) {
                    check(scope, filter, post().put("score", 0).put("score_hidden", true), false, "hidden-score-preserved");
                    JSONObject missing = post(); missing.remove("score");
                    check(scope, filter, missing, false, "missing-score-preserved");
                }
            }
            clear(scope);
            scope.preferences.edit().putStringSet("morphe_feed_filter_post_types", java.util.Set.of("image")).commit();
            check(scope, filter, post().put("post_hint", "image").put("is_self", false), true, "native-image-type");
            check(scope, filter, post(), false, "native-unmatched-text-type");
            clear(scope);
            scope.preferences.edit().putString("morphe_feed_filter_post_title", "regex:[").commit();
            check(scope, filter, post(), false, "invalid-regex-fails-open");
            clear(scope);
            scope.preferences.edit().putString("morphe_feed_filter_post_title", "keyword:not_present").commit();
            check(scope, filter, post(), false, "unmatched-preserved");
            clear(scope);
            check(scope, filter, post(), false, "empty-filter-configuration-preserves-native-model");
            BoostNativeUiSupport.check(failures.isEmpty(), "Native filter rule matrix failures: " + failures);
        }
    }

    private static void clear(BoostNativeUiSupport scope) {
        SharedPreferences.Editor edit = scope.preferences.edit();
        for (String key : scope.preferences.getAll().keySet()) if (key.startsWith("morphe_feed_filter_")) edit.remove(key);
        edit.commit();
    }
    private static JSONObject post() throws Exception {
        return BoostHistorySwipeDeviceTest.post("zpfilter").put("title", "Fixture ordinary post")
                .put("score", 10).put("num_comments", 10);
    }
    private static void check(BoostNativeUiSupport scope, Class<?> filter, JSONObject data, boolean hidden, String label) throws Exception {
        Class<?> metadata = scope.loader.loadClass("app.morphe.extension.shared.fixes.feed.FeedFilterMetadata");
        var attach = metadata.getDeclaredMethod("attach", Object.class); attach.setAccessible(true);
        attach.invoke(null, new JSONObject().put("kind", "t3").put("data", data));
        Object nativeModel = BoostNativeModelViews.parse(scope, data, false);
        List<Object> rows = new ArrayList<>(List.of(nativeModel));
        boolean removed = (Boolean) filter.getMethod("prunePosts", List.class).invoke(null, rows);
        if (removed != hidden || rows.size() != (hidden ? 0 : 1)) failures.add(label);
        scope.event("native-filter-matrix " + label + " removed=" + removed + " expected=" + hidden);
    }
}
