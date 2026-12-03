/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.PreferenceManager;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public final class RelayMoreCommentsDeviceTest {
    private static final String MODE = "morphe_feed_filter_comment_mode";
    private static final String RULE = "morphe_feed_filter_comment_body";
    private static final String MATCH = "patcheddit_relay_load_more_fixture";

    public static void run(Context context, Bundle args) throws Exception {
        FutureTask<Void> fixture = new FutureTask<>(() -> {
            verify(context);
            return null;
        });
        PatchedditInstrumentation.instance.runOnMainSync(fixture);
        fixture.get(10, TimeUnit.SECONDS);
    }

    private static void verify(Context context) throws Exception {
        ClassLoader loader = context.getClassLoader();
        Class<?> fragmentType = loader.loadClass("reddit.news.WebAndCommentsFragment");
        Class<?> resultsType = loader.loadClass("reddit.news.data.DataMoreResults");
        Class<?> taskType = loader.loadClass(fragmentType.getName() + "$ComputeHeightTask");
        var task = taskType.getDeclaredConstructor(fragmentType, resultsType, int.class);
        task.setAccessible(true);
        var results = resultsType.getConstructor(String.class, ArrayList.class);

        Object fragment = fragmentType.getConstructor().newInstance();
        Bundle hidden = new Bundle();
        field(fragmentType, "mHiddenCommentsBundle").set(fragment, hidden);
        task.newInstance(fragment, results.newInstance("t1_fixture", new ArrayList<>()), 0);

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String oldMode = prefs.getString(MODE, null);
        String oldRule = prefs.getString(RULE, null);
        try {
            check(prefs.edit().putString(MODE, "collapse").putString(RULE, MATCH).commit(),
                    "Could not set the fixture's comment filter");
            Object parent = comment(loader, "parent", "t1_fixture", MATCH, 1);
            Object child = comment(loader, "child", "t1_parent", "ordinary reply", 2);
            Object sibling = comment(loader, "sibling", "t1_fixture", "ordinary sibling", 1);
            ArrayList<Object> rows = new ArrayList<>(List.of(parent, child, sibling));
            task.newInstance(fragment, results.newInstance("t1_fixture", rows), 0);
            check(rows.size() == 2 && rows.get(0) == parent && rows.get(1) == sibling,
                    "Relay did not collapse just the matching reply branch");
            check(hidden.keySet().size() == 1
                            && hidden.getParcelableArrayList(hidden.keySet().iterator().next()).equals(List.of(child)),
                    "Collapsed reply was not saved on the fragment");
        } finally {
            SharedPreferences.Editor restore = prefs.edit();
            if (oldMode == null) restore.remove(MODE);
            else restore.putString(MODE, oldMode);
            if (oldRule == null) restore.remove(RULE);
            else restore.putString(RULE, oldRule);
            check(restore.commit(), "Could not restore the comment filter");
        }
    }

    private static Object comment(ClassLoader loader, String id, String parent, String body, int depth)
            throws Exception {
        Class<?> modelType = loader.loadClass("reddit.news.oauth.reddit.model.RedditComment");
        Object model = modelType.getConstructor().newInstance();
        field(modelType, "id").set(model, id);
        field(modelType, "name").set(model, "t1_" + id);
        field(modelType, "body").set(model, body);
        field(modelType, "bodyHtml").set(model, "<div class=\"md\"><p>" + body + "</p></div>");
        field(modelType, "author").set(model, "fixture");
        field(modelType, "edited").set(model, 0L);
        field(modelType, "subreddit").set(model, "fixture");
        field(modelType, "linkId").set(model, "t3_fixture");
        field(modelType, "parentId").set(model, parent);
        Class<?> rowType = loader.loadClass("reddit.news.data.DataComment");
        Object row = rowType.getConstructor(modelType, int.class).newInstance(model, depth);
        field(rowType, "morpheFeedMetadata").set(row, Map.of("feedFilter", Map.of(
                "kind", "t1", "name", "t1_" + id, "parent_id", parent, "body", body)));
        return row;
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                // Relay declares shared model fields on a superclass.
            }
        }
        throw new NoSuchFieldException(owner.getName() + "." + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
