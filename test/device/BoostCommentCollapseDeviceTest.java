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
import android.util.AttributeSet;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public final class BoostCommentCollapseDeviceTest {
    private static final String PREFIX = "com.rubenmayayo.reddit.";
    private static final String PATCH = "morphe_patch_remember_collapsed_comments";
    private static final String FULL_COLLAPSE = "pref_comments_full_collapse";
    private static final String LOAD_COLLAPSED = "pref_comments_load_collapsed";
    private static final String FILTER_MODE = "morphe_feed_filter_comment_mode";
    private static final String BODY_RULE = "morphe_feed_filter_comment_body";

    public static void run(Context context, Bundle arguments) throws Exception {
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        SharedPreferences backup = context.getSharedPreferences("patcheddit_collapse_fixture_backup", Context.MODE_PRIVATE);
        if (backup.getBoolean("pending", false)) recover(preferences, backup);
        check(copy(backup.edit(), preferences.getAll()).putBoolean("pending", true).commit(),
                "Could not back up collapse preferences");
        try {
            FutureTask<Void> test = new FutureTask<>(() -> {
                for (boolean full : new boolean[]{false, true}) {
                    check(preferences.edit().remove(PATCH).putBoolean(FULL_COLLAPSE, full).commit(),
                            "Could not set collapse preferences");
                    ThreadFixture thread = new ThreadFixture(context.getClassLoader());
                    thread.expectVisible("ABCDMEFG");

                    thread.collapse('C');
                    thread.expectVisible("ABCMEFG");
                    thread.collapse('B');
                    thread.expectVisible("ABEFG");
                    thread.collapse('A');
                    thread.expectVisible("AG");
                    thread.expand('A');
                    thread.expectVisible("ABEFG");
                    check(!thread.isExpanded('B'), "B should still be collapsed after opening A");
                    check((thread.viewType('B') == 6) == full, "B lost its native collapse style");

                    thread.expand('B');
                    thread.expectVisible("ABCMEFG");
                    check(!thread.isExpanded('C'), "C should still be collapsed after opening B");
                    thread.expand('C');
                    thread.expectVisible("ABCDMEFG");
                    thread.collapse('A');
                    thread.expand('A');
                    thread.expectVisible("ABCDMEFG");
                }

                check(preferences.edit().putBoolean(PATCH, false).commit(), "Could not disable the patch");
                ThreadFixture stock = new ThreadFixture(context.getClassLoader());
                stock.collapse('B');
                stock.collapse('A');
                stock.expand('A');
                stock.expectVisible("ABCDMEFG");
                check(stock.isExpanded('B'), "Disabling the patch did not restore stock expansion");
                verifyFilterModes(context, preferences);
                return null;
            });
            PatchedditInstrumentation.instance.runOnMainSync(test);
            test.get(10, TimeUnit.SECONDS);
        } finally {
            recover(preferences, backup);
        }
    }

    private static SharedPreferences.Editor copy(SharedPreferences.Editor editor, Map<String, ?> values) {
        for (String key : List.of(PATCH, FULL_COLLAPSE, LOAD_COLLAPSED, FILTER_MODE, BODY_RULE)) {
            Object value = values.get(key);
            if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
            else if (value instanceof String) editor.putString(key, (String) value);
            else editor.remove(key);
        }
        return editor;
    }

    private static void recover(SharedPreferences preferences, SharedPreferences backup) {
        check(copy(preferences.edit(), backup.getAll()).commit(), "Could not restore collapse preferences");
        check(backup.edit().clear().commit(), "Could not clear the restored fixture backup");
    }

    private static void verifyFilterModes(Context context, SharedPreferences preferences) throws Exception {
        check(preferences.edit().putString(BODY_RULE, "patcheddit_fixture_match")
                .remove(FILTER_MODE).putBoolean(LOAD_COLLAPSED, false)
                .putBoolean(FULL_COLLAPSE, false).commit(), "Could not seed filter preferences");
        ClassLoader loader = context.getClassLoader();
        ThreadFixture thread = new ThreadFixture(loader);
        Class<?> fragment = thread.fragment.getClass();
        Class<?> submission = loader.loadClass(PREFIX + "models.reddit.SubmissionModel");
        Class<?> modelFilter = loader.loadClass("app.morphe.extension.shared.fixes.feed.ModelFeedFilter");
        Method prune = modelFilter.getMethod("pruneComments", List.class);
        Object parent = thread.rows.get(0);
        Object reply = thread.rows.get(1);
        Object peer = thread.rows.get(7);
        metadata(parent, "parent", "t3_fixture", "patcheddit_fixture_match");
        metadata(reply, "reply", "t1_parent", "ordinary reply");
        metadata(peer, "peer", "t3_fixture", "ordinary sibling");
        var rows = new ArrayList<>(List.of(parent, reply, peer));
        check(!(Boolean) prune.invoke(null, rows), "Collapse mode pruned comments before native rendering");

        Field recycler = ThreadFixture.field(fragment, "mRecyclerView");
        recycler.set(thread.fragment, recycler.getType().getConstructor(Context.class, AttributeSet.class)
                .newInstance(context, null));
        ThreadFixture.field(fragment, "K").setBoolean(thread.fragment, false);
        try {
            fragment.getMethod("K", submission, ArrayList.class, boolean.class, int.class)
                    .invoke(thread.fragment, null, rows, false, 1);
            check((Integer) thread.viewType.invoke(thread.adapter, 1) == 6, "The matching comment was not collapsed");
            check((Integer) thread.viewType.invoke(thread.adapter, 2) == 2, "The matching branch's reply stayed visible");
            check((Integer) thread.viewType.invoke(thread.adapter, 3) != 2, "A sibling comment was hidden");
            thread.expand.invoke(thread.fragment, 1);
            check((Integer) thread.viewType.invoke(thread.adapter, 1) != 6 &&
                    (Integer) thread.viewType.invoke(thread.adapter, 2) != 2, "Native expansion did not reopen the branch");

            var displayed = (List<?>) ThreadFixture.field(fragment, "A").get(thread.fragment);
            var extra = new ThreadFixture(loader);
            Object moreParent = extra.rows.get(0);
            Object moreReply = extra.rows.get(1);
            metadata(moreParent, "moreParent", "t3_fixture", "patcheddit_fixture_match");
            metadata(moreReply, "moreReply", "t1_moreParent", "ordinary loaded reply");
            // Replace the last displayed item, as the real load-more callback does.
            int position = displayed.size() - 1;
            fragment.getMethod("k", int.class, ArrayList.class)
                    .invoke(thread.fragment, position, new ArrayList<>(List.of(moreParent, moreReply)));
            check((Integer) thread.viewType.invoke(thread.adapter, position) == 6 &&
                    (Integer) thread.viewType.invoke(thread.adapter, position + 1) == 2,
                    "The matching loaded branch did not collapse");
        } finally {
            recycler.set(thread.fragment, null);
        }
        check(preferences.edit().putString(FILTER_MODE, "hide").commit(), "Could not switch to hide mode");
        check((Boolean) prune.invoke(null, rows) && rows.equals(List.of(peer)), "Hide mode did not remove the branch");
    }

    @SuppressWarnings("unchecked")
    private static void metadata(Object row, String id, String parent, String body) throws Exception {
        row.getClass().getField("b").set(row, id);
        var values = (Map<String, Object>) row.getClass().getMethod("getPatchedditMetadata").invoke(row);
        values.put("feedFilter", Map.of("kind", "t1", "name", "t1_" + id, "parent_id", parent, "body", body));
    }

    private static final class ThreadFixture {
        private static final String LABELS = "ABCDMEFG";
        private final ArrayList<Object> rows = new ArrayList<>();
        private final Object fragment;
        private final Object adapter;
        private final Field expanded;
        private final Field replyCount;
        private final Method collapse;
        private final Method expand;
        private final Method viewType;

        ThreadFixture(ClassLoader loader) throws Exception {
            Class<?> fragmentType = loader.loadClass(PREFIX + "ui.comments.CommentsFragment");
            Class<?> adapterType = loader.loadClass(fragmentType.getName() + "$m");
            Class<?> comment = loader.loadClass(PREFIX + "models.reddit.CommentModel");
            Class<?> loadMore = loader.loadClass(PREFIX + "models.reddit.LoadMoreModel");
            fragment = fragmentType.getConstructor().newInstance();
            var adapterConstructor = adapterType.getDeclaredConstructor(fragmentType, loader.loadClass("u41"));
            adapterConstructor.setAccessible(true);
            adapter = adapterConstructor.newInstance(fragment, null);
            field(fragmentType, "B").set(fragment, adapter);
            field(fragmentType, "A").set(fragment, rows);
            field(fragmentType, "C").set(fragment, loader.loadClass(
                    PREFIX + "ui.customviews.ScrollingLinearLayoutManager").getConstructor().newInstance());

            Class<?> model = comment.getSuperclass();
            Field depth = field(model, "Q");
            replyCount = field(model, "S");
            expanded = field(model, "T");
            int[] depths = {0, 1, 2, 3, 2, 1, 2, 0};
            for (int i = 0; i < depths.length; i++) {
                Object row = (LABELS.charAt(i) == 'M' ? loadMore : comment).getConstructor().newInstance();
                depth.setInt(row, depths[i]);
                rows.add(row);
            }
            collapse = fragmentType.getMethod("i1", int.class);
            expand = fragmentType.getMethod("M", int.class);
            viewType = adapterType.getDeclaredMethod("getItemViewType", int.class);
            viewType.setAccessible(true);
        }

        void collapse(char label) throws Exception {
            int position = LABELS.indexOf(label);
            Object model = rows.get(position);
            // Run the real fragment callbacks, then apply the clicked row's ViewHolder update.
            replyCount.setInt(model, (Integer) collapse.invoke(fragment, position));
            expanded.setBoolean(model, false);
        }

        void expand(char label) throws Exception {
            int position = LABELS.indexOf(label);
            expand.invoke(fragment, position);
            expanded.setBoolean(rows.get(position), true);
        }

        boolean isExpanded(char label) throws Exception {
            return expanded.getBoolean(rows.get(LABELS.indexOf(label)));
        }

        int viewType(char label) throws Exception {
            return (Integer) viewType.invoke(adapter, LABELS.indexOf(label));
        }

        void expectVisible(String expected) throws Exception {
            StringBuilder actual = new StringBuilder();
            for (char label : LABELS.toCharArray()) {
                if (viewType(label) != 2) actual.append(label); // Boost's hidden placeholder view type.
            }
            check(expected.contentEquals(actual), "Expected visible rows " + expected + ", got " + actual);
        }

        private static Field field(Class<?> type, String name) throws Exception {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
