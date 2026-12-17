/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

/** Actual native CommentsActivity/RecyclerView: collapse memory, filtering, expansion and load-more UI. */
public final class BoostCommentTreeUiDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "31-46-native-comment-tree")) {
            scope.isolateHistory();
            scope.preferences.edit().putBoolean("pref_bottom_navigation", false)
                    .putBoolean("morphe_boost_reddit_undelete_enabled", false)
                    .putBoolean("morphe_boost_imgur_undelete_enabled", false)
                    .putString("pref_comments_inline_media_mode", "never")
                    .putBoolean("morphe_patch_remember_collapsed_comments", true).commit();
            for (String key : scope.preferences.getAll().keySet()) if (key.startsWith("morphe_feed_filter_")) {
                scope.preferences.edit().remove(key).commit();
            }
            AtomicReference<String> active = new AtomicReference<>();
            AtomicReference<String> response = new AtomicReference<>();
            AtomicReference<String> info = new AtomicReference<>();
            AtomicInteger moreRequests = new AtomicInteger();
            scope.installReadOnlyRoutes(request -> {
                String path = java.net.URI.create(scope.url(request)).getPath();
                if (path.startsWith("/api/info") && scope.url(request).contains("zpla")) {
                    moreRequests.incrementAndGet();
                    return scope.response(request, 200, BoostHistorySwipeDeviceTest.listing(new JSONArray()
                            .put(comment(active.get(), "zpla", "LOADED BLOCK_MATCH parent", "t3_" + active.get(), null))
                            .put(comment(active.get(), "zplb", "LOADED child beneath matched parent", "t1_zpla", null))).toString());
                }
                if (active.get() != null && path.startsWith("/api/info") && scope.url(request).contains(active.get())) {
                    return scope.response(request, 200, info.get());
                }
                if (active.get() != null && path.startsWith("/comments/" + active.get())) {
                    return scope.response(request, 200, response.get());
                }
                if (path.startsWith("/api/morechildren")) {
                    moreRequests.incrementAndGet();
                    JSONObject parent = comment(active.get(), "zpla", "LOADED BLOCK_MATCH parent", "t3_" + active.get(), null);
                    JSONObject child = comment(active.get(), "zplb", "LOADED child beneath matched parent", "t1_zpla", null);
                    return scope.response(request, 200, new JSONObject().put("json", new JSONObject().put("errors", new JSONArray())
                            .put("data", new JSONObject().put("things", new JSONArray().put(parent).put(child)))).toString());
                }
                return null;
            });
            Activity host = scope.publicHost("Actual native comment rows and controls\n"
                    + "Nested collapse memory, both styles, filter collapse/hide and Load more");
            scope.recordingReady();
            for (boolean full : new boolean[]{false, true}) {
                scope.preferences.edit().putBoolean("pref_comments_full_collapse", full)
                        .putBoolean("morphe_patch_remember_collapsed_comments", true)
                        .remove("morphe_feed_filter_comment_body").commit();
                Activity comments = open(scope, host, active, response, info, false);
                Object fragment = BoostNativeUiSupport.field(comments.getClass(), "c").get(comments);
                awaitText(comments, "D great-grandchild", true);
                collapse(fragment, "zpb"); collapse(fragment, "zpa");
                awaitText(comments, "D great-grandchild", false);
                scope.event("actual-native-collapse-child-then-parent full=" + full);
                if (scope.record) Thread.sleep(1800);
                expand(fragment, "zpa");
                awaitText(comments, "E ordinary sibling", true);
                awaitText(comments, "D great-grandchild", false);
                BoostNativeUiSupport.check(!expanded(fragment, "zpb"), "Native child collapse was lost reopening parent");
                scope.event("actual-rendered-parent-reopen-retains-child-collapse full=" + full);
                if (scope.record) Thread.sleep(1800);
                expand(fragment, "zpb"); expand(fragment, "zpc");
                awaitText(comments, "D great-grandchild", true);
                scope.event("actual-native-descendant-expansion-visible full=" + full);
                BoostNativeUiSupport.onMain(() -> { comments.finish(); return null; });
            }
            scope.preferences.edit().putBoolean("morphe_patch_remember_collapsed_comments", false)
                    .putBoolean("pref_comments_full_collapse", false).commit();
            Activity stock = open(scope, host, active, response, info, false);
            Object stockFragment = BoostNativeUiSupport.field(stock.getClass(), "c").get(stock);
            collapse(stockFragment, "zpb"); collapse(stockFragment, "zpa"); expand(stockFragment, "zpa");
            awaitText(stock, "D great-grandchild", true);
            scope.event("actual-disabled-collapse-memory-restores-stock-expansion");
            if (scope.record) Thread.sleep(1600);
            BoostNativeUiSupport.onMain(() -> { stock.finish(); return null; });
            scope.preferences.edit().putString("morphe_feed_filter_comment_body", "BLOCK_MATCH")
                    .putString("morphe_feed_filter_comment_mode", "collapse")
                    .putBoolean("pref_comments_load_collapsed", false).commit();
            Activity filtered = open(scope, host, active, response, info, true);
            Object filteredFragment = BoostNativeUiSupport.field(filtered.getClass(), "c").get(filtered);
            BoostNativeUiSupport.check(!expanded(filteredFragment, "zpa"), "Initial native filter branch not collapsed");
            awaitText(filtered, "B child retains collapse", false);
            awaitText(filtered, "F independent peer", true);
            scope.event("actual-native-initial-filter-collapse-peer-visible");
            if (scope.record) Thread.sleep(1800);
            expand(filteredFragment, "zpa"); awaitText(filtered, "B child retains collapse", true);
            scope.event("actual-native-holder-expansion-restores-filtered-branch");
            int morePosition = BoostNativeUiSupport.onMain(() -> {
                List<?> nativeRows = (List<?>) BoostNativeUiSupport.field(filteredFragment.getClass(), "B").get(filteredFragment);
                for (int i = 0; i < nativeRows.size(); i++)
                    if (nativeRows.get(i).getClass().getName().endsWith(".LoadMoreModel")
                            && BoostNativeUiSupport.field(nativeRows.get(i).getClass(), "X")
                            .getInt(nativeRows.get(i)) == 0) return i;
                return -1;
            });
            BoostNativeUiSupport.check(morePosition >= 0, "Parsed native tree has no LoadMoreModel");
            scope.event("native-load-more-selected-position=" + morePosition + " " + BoostNativeUiSupport.onMain(() -> {
                List<?> nativeRows = (List<?>) BoostNativeUiSupport.field(filteredFragment.getClass(), "B").get(filteredFragment);
                Object row = nativeRows.get(morePosition);
                Object id = BoostNativeUiSupport.field(row.getClass(), "b").get(row);
                return "root-sentinel=" + "im_the_submission".equals(id)
                        + " count=" + BoostNativeUiSupport.field(row.getClass(), "W").getInt(row);
            }));
            BoostNativeUiSupport.onMain(() -> {
                ((View) BoostNativeUiSupport.field(filteredFragment.getClass(), "mRecyclerView")
                        .get(filteredFragment)).scrollBy(0, 4000);
                return null;
            });
            AtomicReference<View> load = new AtomicReference<>();
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                Object recycler = BoostNativeUiSupport.field(filteredFragment.getClass(), "mRecyclerView").get(filteredFragment);
                Object holder = recycler.getClass().getMethod("F", int.class).invoke(recycler, morePosition);
                if (holder == null || !holder.getClass().getName().endsWith(".LoadMoreViewHolder")) return false;
                load.set((View) BoostNativeUiSupport.field(holder.getClass(), "a").get(holder));
                return load.get().isShown() && load.get().hasOnClickListeners();
            }), "Actual native Load more row did not attach", 8000);
            Thread.sleep(800);
            AtomicInteger nativeClicks = new AtomicInteger();
            BoostNativeUiSupport.onMain(() -> {
                Object listeners = BoostNativeUiSupport.field(View.class, "mListenerInfo").get(load.get());
                View.OnClickListener original = (View.OnClickListener) BoostNativeUiSupport.field(
                        listeners.getClass(), "mOnClickListener").get(listeners);
                load.get().setOnClickListener(view -> { nativeClicks.incrementAndGet(); original.onClick(view); });
                return null;
            });
            float[] moreTap = BoostNativeUiSupport.onMain(() -> {
                android.graphics.Rect visible = new android.graphics.Rect();
                BoostNativeUiSupport.check(load.get().getLocalVisibleRect(visible), "Native more row not visible");
                int[] location = new int[2]; load.get().getLocationOnScreen(location);
                return new float[]{location[0] + visible.left + Math.min(48, visible.width() / 4f),
                        location[1] + visible.exactCenterY()};
            });
            BoostNativeUiSupport.swipe(moreTap[0], moreTap[1], moreTap[0] + 1, moreTap[1], 70, null);
            try {
                BoostNativeUiSupport.await(() -> index(filteredFragment, "zpla") >= 0,
                        "Physical native Load more did not insert owned branch", 15000);
            } catch (AssertionError failure) {
                scope.event("native-load-more-controlled-requests=" + moreRequests.get() + " native-clicks=" + nativeClicks.get());
                throw failure;
            }
            BoostNativeUiSupport.check(!expanded(filteredFragment, "zpla"),
                    "Native Load more filter did not collapse matching branch");
            scope.event("actual-load-more-physical-tap-inserts-collapsed-matching-branch");
            if (scope.record) Thread.sleep(2300);
            BoostNativeUiSupport.onMain(() -> { filtered.finish(); return null; });
            scope.preferences.edit().putString("morphe_feed_filter_comment_mode", "hide").commit();
            Activity hidden = open(scope, host, active, response, info, true);
            Object hiddenFragment = BoostNativeUiSupport.field(hidden.getClass(), "c").get(hidden);
            BoostNativeUiSupport.check(index(hiddenFragment, "zpa") < 0 && index(hiddenFragment, "zpb") < 0,
                    "Actual native hide filter retained matched parent/child models");
            awaitText(hidden, "F independent peer", true);
            scope.event("actual-native-hide-mode-prunes-entire-branch-peer-remains");
            if (scope.record) Thread.sleep(2200);
        }
    }

    private static Activity open(BoostNativeUiSupport scope, Activity host, AtomicReference<String> active,
                                 AtomicReference<String> response, AtomicReference<String> info, boolean match) throws Exception {
        String id = "zp" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 5);
        active.set(id);
        JSONObject d = comment(id, "zpd", "D great-grandchild", "t1_zpc", null);
        JSONObject c = comment(id, "zpc", "C grandchild", "t1_zpb", new JSONArray().put(d));
        JSONObject b = comment(id, "zpb", "B child retains collapse", "t1_zpa", new JSONArray().put(c));
        JSONObject e = comment(id, "zpe", "E ordinary sibling", "t1_zpa", null);
        JSONObject a = comment(id, "zpa", match ? "A BLOCK_MATCH parent" : "A parent", "t3_" + id, new JSONArray().put(b).put(e));
        JSONObject f = comment(id, "zpf", "F independent peer", "t3_" + id, null);
        JSONObject more = new JSONObject().put("kind", "more").put("data", new JSONObject()
                .put("id", "zpmore").put("name", "t1_zpmore").put("parent_id", "t3_" + id)
                .put("count", 2).put("depth", 0).put("children", new JSONArray().put("zpla").put("zplb")));
        JSONObject post = BoostHistorySwipeDeviceTest.post(id).put("title", "Controlled native comment tree")
                .put("num_comments", 8)
                .put("selftext", "Native comment interaction fixture").put("selftext_html", "<p>Native comment interaction fixture</p>");
        info.set(BoostHistorySwipeDeviceTest.listing(new JSONArray()
                .put(new JSONObject().put("kind", "t3").put("data", post))).toString());
        response.set(new JSONArray().put(BoostHistorySwipeDeviceTest.listing(new JSONArray()
                        .put(new JSONObject().put("kind", "t3").put("data", post))))
                .put(BoostHistorySwipeDeviceTest.listing(new JSONArray().put(a).put(f).put(more))).toString());
        int before = scope.activities.size();
        BoostNativeUiSupport.onMain(() -> {
            Object nativePost = BoostNativeModelViews.parse(scope, post, false);
            scope.loader.loadClass("xy1").getMethod("l", Activity.class, nativePost.getClass())
                    .invoke(null, host, nativePost);
            return null;
        });
        BoostNativeUiSupport.await(() -> scope.activities.size() > before && scope.activity(".CommentsActivity") != null,
                "Actual native controlled CommentsActivity absent", 10000);
        Activity activity = scope.activity(".CommentsActivity");
        try {
            BoostNativeUiSupport.await(() -> {
                Object fragment = BoostNativeUiSupport.field(activity.getClass(), "c").get(activity);
                return fragment != null && index(fragment, "zpf") >= 0;
            }, "Actual native comment tree did not bind", 15000);
        } catch (AssertionError failure) {
            scope.event("native-tree-state " + BoostNativeUiSupport.onMain(() -> {
                Object fragment = BoostNativeUiSupport.field(activity.getClass(), "c").get(activity);
                if (fragment == null) return "fragment missing";
                List<?> rows = (List<?>) BoostNativeUiSupport.field(fragment.getClass(), "B").get(fragment);
                List<String> kinds = new ArrayList<>();
                if (rows != null) for (Object row : rows) {
                    Object value = BoostNativeUiSupport.field(row.getClass(), "b").get(row);
                    kinds.add(row.getClass().getSimpleName() + ":" + (String.valueOf(value).startsWith("zp") ? value : "not-owned-id"));
                }
                return kinds.toString();
            }));
            throw failure;
        }
        return activity;
    }

    private static JSONObject comment(String post, String id, String body, String parent, JSONArray children) throws Exception {
        JSONObject data = BoostHistorySwipeDeviceTest.comment(post).getJSONObject("data")
                .put("id", id).put("name", "t1_" + id).put("parent_id", parent)
                .put("body", body).put("body_html", "<p>" + body + "</p>").put("author", "fixture_" + id);
        if (children != null) data.put("replies", BoostHistorySwipeDeviceTest.listing(children));
        return new JSONObject().put("kind", "t1").put("data", data);
    }
    private static int index(Object fragment, String id) throws Exception {
        return BoostNativeUiSupport.onMain(() -> {
            List<?> rows = (List<?>) BoostNativeUiSupport.field(fragment.getClass(), "B").get(fragment);
            for (int i = 0; rows != null && i < rows.size(); i++) {
                Object row = rows.get(i);
                try { if (id.equals(BoostNativeUiSupport.field(row.getClass(), "b").get(row))) return i; }
                catch (NoSuchFieldException ignored) { }
            }
            return -1;
        });
    }
    private static void collapse(Object fragment, String id) throws Exception {
        toggle(fragment, id, false);
    }
    private static void expand(Object fragment, String id) throws Exception {
        if (!expanded(fragment, id)) toggle(fragment, id, true);
    }
    private static void toggle(Object fragment, String id, boolean target) throws Exception {
        int position = index(fragment, id);
        BoostNativeUiSupport.check(position >= 0, "Native toggle target absent");
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
            Object recycler = BoostNativeUiSupport.field(fragment.getClass(), "mRecyclerView").get(fragment);
            Object holder = recycler.getClass().getMethod("F", int.class).invoke(recycler, position);
            if (holder == null) return false;
            BoostNativeUiSupport.check(Class.forName("com.rubenmayayo.reddit.ui.adapters.CommentViewHolder",
                            false, fragment.getClass().getClassLoader()).isInstance(holder),
                    "Native attached row is not a real comment holder: " + holder.getClass().getName());
            BoostNativeUiSupport.check((Boolean) holder.getClass().getMethod("A").invoke(holder),
                    "Native attached holder did not handle collapse/expand action");
            return true;
        }), "Native toggle target not attached", 8000);
        BoostNativeUiSupport.await(() -> expanded(fragment, id) == target,
                "Native holder did not update its expanded state", 8000);
    }
    private static boolean expanded(Object fragment, String id) throws Exception {
        int position = index(fragment, id);
        return BoostNativeUiSupport.onMain(() -> {
            List<?> rows = (List<?>) BoostNativeUiSupport.field(fragment.getClass(), "B").get(fragment);
            return BoostNativeUiSupport.field(rows.get(position).getClass(), "U").getBoolean(rows.get(position));
        });
    }
    private static void awaitText(Activity activity, String text, boolean visible) throws Exception {
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
            View found = BoostNativeUiSupport.text(activity.getWindow().getDecorView(), text);
            return (found != null && found.isShown()) == visible;
        }), "Native rendered comment visibility wrong: " + text + " expected=" + visible, 8000);
    }
}
