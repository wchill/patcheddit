/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.Bundle;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;

public final class SyncFeedFilterDeviceTest {
    private static final String TITLE_RULE = "morphe_feed_filter_post_title";
    private static final String COMMENT_RULE = "morphe_feed_filter_comment_body";
    private static final String COMMENT_MODE = "morphe_feed_filter_comment_mode";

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
        boolean pro = context.getPackageName().endsWith(".pro");
        Class<?> settings = loader.loadClass("app.morphe.extension.shared.settings.PatchSettings");
        SharedPreferences preferences = (SharedPreferences) settings.getMethod("preferences", Context.class)
                .invoke(null, context);
        String oldRule = preferences.getString(TITLE_RULE, null);
        String oldCommentRule = preferences.getString(COMMENT_RULE, null);
        String oldMode = preferences.getString(COMMENT_MODE, null);
        Class<?> filters = loader.loadClass(pro ? "e7.m" : "t7.m");
        @SuppressWarnings("unchecked")
        List<String> keywords = (List<String>) filters.getMethod("c", int.class)
                .invoke(filters.getMethod("e").invoke(null), 0);
        List<String> oldKeywords = new ArrayList<>(keywords);
        try {
            keywords.clear();
            keywords.add("stock-only");
            check(preferences.edit().putString(TITLE_RULE, "patcheddit-only").commit(), "Could not set title rule");

            Class<?> parser = loader.loadClass(pro ? "n8.c" : "c9.c");
            Method parse = parser.getMethod("b", Context.class, int.class, JSONObject.class,
                    ArrayList.class, boolean.class, String.class);
            Class<?> metadata = loader.loadClass("app.morphe.extension.shared.fixes.feed.RedditFeedMetadata");
            Method annotate = metadata.getMethod("annotateResponse", String.class);
            JSONObject allowed = post(annotate, "visible");
            JSONObject patched = post(annotate, "patcheddit-only");
            JSONObject stock = post(annotate, "stock-only");

            var visible = parse(parse, context, allowed, false, "frontpage");
            check(visible.size() == 1, "Visible post was dropped");
            check(visible.get(0).getAsString("patcheddit_metadata").contains("feedFilter"),
                    "The native cache row was missing the matching metadata snapshot");
            check(parse(parse, context, patched, false, "frontpage").isEmpty(), "Patcheddit match reached the feed cache");
            check(parse(parse, context, stock, false, "frontpage").isEmpty(), "The stock keyword filter was bypassed");
            check(parse(parse, context, patched, true, null).size() == 1, "Filtered post's thread header was dropped");
            check(parse(parse, context, patched, false, null).size() == 1, "A non-listing post was dropped");

            check(preferences.edit().remove(TITLE_RULE).commit(), "Could not clear title rule");
            check(parse(parse, context, patched, false, "frontpage").size() == 1,
                    "The post did not return after parsing again with the rule off");
            verifyCommentBranches(loader, preferences, pro);
        } finally {
            keywords.clear();
            keywords.addAll(oldKeywords);
            SharedPreferences.Editor restore = preferences.edit();
            restoreString(restore, TITLE_RULE, oldRule);
            restoreString(restore, COMMENT_RULE, oldCommentRule);
            restoreString(restore, COMMENT_MODE, oldMode);
            check(restore.commit(), "Could not restore the title rule");
        }
    }

    private static void verifyCommentBranches(ClassLoader loader, SharedPreferences prefs, boolean pro) throws Exception {
        check(prefs.edit().putString(COMMENT_RULE, "patcheddit-comment").putString(COMMENT_MODE, "collapse").commit(),
                "Could not set comment collapse mode");
        Method collapse = loader.loadClass(pro ? "j8.g" : "y8.g")
                .getMethod("morpheCollapseFilteredComments", ArrayList.class, int.class);
        var header = row("header", 0, null, null);
        var parent = row("parent", 0, "t3_header", "patcheddit-comment");
        var child = row("child", 1, "t1_parent", "ordinary");
        var peer = row("peer", 0, "t3_header", "ordinary");
        var rows = new ArrayList<>(List.of(header, parent, child, peer));
        collapse.invoke(null, rows, 1);
        check(parent.getAsInteger("childCount") == 1 && "child".equals(parent.getAsString("childIds")) &&
                child.getAsInteger("collapsed") == 1 && peer.getAsInteger("collapsed") == 0,
                "Sync did not use its native collapsed-child state");

        check(prefs.edit().putString(COMMENT_MODE, "hide").commit(), "Could not set comment hide mode");
        var source = new MatrixCursor(new String[]{"_id", "level", "patcheddit_metadata"});
        for (var row : rows) {
            source.addRow(new Object[]{row.getAsString("_id"), row.getAsInteger("level"), row.getAsString("patcheddit_metadata")});
        }
        Method comments = loader.loadClass("app.morphe.extension.syncforreddit.SyncModelFeedCursor")
                .getMethod("comments", Cursor.class, Cursor.class, String.class);
        Cursor visible = (Cursor) comments.invoke(null, source, null, null);
        check(visible.getCount() == 2 && visible.moveToLast() && "peer".equals(visible.getString(0)),
                "Sync did not hide the matching branch");
        check(comments.invoke(null, source, null, "parent") == source, "A focused comment was hidden");
    }

    private static ContentValues row(String id, int level, String parent, String body) throws Exception {
        var row = new ContentValues();
        row.put("_id", id);
        row.put("level", level);
        row.put("collapsed", 0);
        row.put("childCount", 0);
        if (parent != null) {
            row.put("patcheddit_metadata", new JSONObject().put("feedFilter", new JSONObject()
                    .put("kind", "t1").put("name", "t1_" + id).put("parent_id", parent).put("body", body)).toString());
        }
        return row;
    }

    private static void restoreString(SharedPreferences.Editor editor, String key, String value) {
        if (value == null) editor.remove(key);
        else editor.putString(key, value);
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
