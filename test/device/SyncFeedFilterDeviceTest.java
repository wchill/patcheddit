/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;

public final class SyncFeedFilterDeviceTest {
    private static final String TITLE_RULE = "morphe_feed_filter_post_title";

    public static void run(Context context, Bundle arguments) throws Exception {
        FutureTask<Void> task = new FutureTask<>(() -> {
            verifyFilters(context);
            return null;
        });
        PatchedditInstrumentation.instance.runOnMainSync(task);
        task.get();
    }

    private static void verifyFilters(Context context) throws Exception {
        ClassLoader loader = context.getClassLoader();
        Class<?> settings = loader.loadClass("app.morphe.extension.shared.settings.PatchSettings");
        SharedPreferences preferences = (SharedPreferences) settings.getMethod("preferences", Context.class)
                .invoke(null, context);
        String oldRule = preferences.getString(TITLE_RULE, null);
        Class<?> filters = loader.loadClass("t7.m");
        @SuppressWarnings("unchecked")
        List<String> keywords = (List<String>) filters.getMethod("c", int.class)
                .invoke(filters.getMethod("e").invoke(null), 0);
        List<String> oldKeywords = new ArrayList<>(keywords);
        try {
            keywords.clear();
            keywords.add("stock-only");
            check(preferences.edit().putString(TITLE_RULE, "patcheddit-only").commit(), "Could not set title rule");

            Class<?> parser = loader.loadClass("c9.c");
            Method parse = parser.getMethod("b", Context.class, int.class, JSONObject.class,
                    ArrayList.class, boolean.class, String.class);
            Class<?> metadata = loader.loadClass("app.morphe.extension.shared.fixes.feed.RedditFeedMetadata");
            Method annotate = metadata.getMethod("annotateResponse", String.class);
            JSONObject allowed = post(annotate, "visible");
            JSONObject patched = post(annotate, "patcheddit-only");
            JSONObject stock = post(annotate, "stock-only");

            check(parse(parse, context, allowed, false, "frontpage").size() == 1, "Visible post was dropped");
            check(parse(parse, context, patched, false, "frontpage").isEmpty(), "Patcheddit match reached the feed cache");
            check(parse(parse, context, stock, false, "frontpage").isEmpty(), "The stock keyword filter was bypassed");
            check(parse(parse, context, patched, true, null).size() == 1, "Filtered post's thread header was dropped");
            check(parse(parse, context, patched, false, null).size() == 1, "A non-listing post was dropped");

            check(preferences.edit().remove(TITLE_RULE).commit(), "Could not clear title rule");
            check(parse(parse, context, patched, false, "frontpage").size() == 1,
                    "The post did not return after parsing again with the rule off");
        } finally {
            keywords.clear();
            keywords.addAll(oldKeywords);
            SharedPreferences.Editor restore = preferences.edit();
            if (oldRule == null) restore.remove(TITLE_RULE);
            else restore.putString(TITLE_RULE, oldRule);
            check(restore.commit(), "Could not restore the title rule");
        }
    }

    private static JSONObject post(Method annotate, String title) throws Exception {
        JSONObject data = new JSONObject()
                .put("id", "fixture")
                .put("name", "t3_fixture")
                .put("subreddit", "fixture")
                .put("author", "fixture")
                .put("title", title)
                .put("is_self", true)
                .put("selftext", "")
                .put("domain", "self.fixture")
                .put("permalink", "/r/fixture/comments/fixture/")
                .put("url", "https://www.reddit.com/r/fixture/comments/fixture/");
        String thing = new JSONObject().put("kind", "t3").put("data", data).toString();
        return new JSONObject((String) annotate.invoke(null, thing)).getJSONObject("data");
    }

    private static List<ContentValues> parse(Method parse, Context context, JSONObject data, boolean detail,
                                             String listing) throws Exception {
        ArrayList<ContentValues> rows = new ArrayList<>();
        parse.invoke(null, context, 3, data, rows, detail, listing);
        return rows;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
