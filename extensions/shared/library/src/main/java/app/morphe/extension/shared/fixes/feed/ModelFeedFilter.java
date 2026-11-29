/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.fixes.feed;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import app.morphe.extension.shared.requests.ThingMetadata;
import app.morphe.extension.shared.requests.ThingMetadataCarrier;
import app.morphe.extension.shared.settings.FeedFilterSettings;

public final class ModelFeedFilter {
    public interface CommentDepth {
        int patchedditCommentDepth();
    }

    private ModelFeedFilter() {}

    public static boolean hidePost(Object model) {
        return hide(model, "t3", FeedFilterSettings.current());
    }

    public static boolean hidePostData(JSONObject data) {
        FeedFilterRules rules = FeedFilterSettings.current();
        if (rules.isEmpty()) return false;
        JSONObject metadata = data.optJSONObject(ThingMetadata.KEY);
        JSONObject snapshot = metadata == null ? null : metadata.optJSONObject(FeedFilterMetadata.KEY);
        return snapshot != null && matches("t3", ThingMetadata.decode(snapshot), rules);
    }

    public static boolean hideComment(Object model) {
        return hideComment(model, FeedFilterSettings.current());
    }

    static boolean hideComment(Object model, FeedFilterRules rules) {
        return !rules.collapsesComments() && hide(model, "t1", rules);
    }

    public static boolean collapseComment(Object model) {
        return collapseComment(model, FeedFilterSettings.current());
    }

    public static boolean collapseComment(Object model, boolean alreadyCollapsed) {
        return alreadyCollapsed || collapseComment(model);
    }

    static boolean collapseComment(Object model, FeedFilterRules rules) {
        return rules.collapsesComments() && hide(model, "t1", rules);
    }

    public static boolean prunePosts(List<?> models) {
        return prunePosts(models, FeedFilterSettings.current());
    }

    public static boolean prunePosts(List<?> models, FeedFilterRules rules) {
        if (models == null || rules.isEmpty()) return false;
        return models.removeIf(model -> hide(model, "t3", rules));
    }

    public static boolean pruneComments(List<?> models) {
        return pruneComments(models, Function.identity(), FeedFilterSettings.current());
    }

    public static <T> boolean pruneWrappedComments(List<T> rows, Function<T, ?> modelOf) {
        return pruneComments(rows, modelOf, FeedFilterSettings.current());
    }

    static <T> boolean pruneComments(List<T> rows, Function<T, ?> modelOf, FeedFilterRules rules) {
        if (rows == null || rows.isEmpty() || rules.isEmpty() || rules.collapsesComments()) return false;
        List<Map<?, ?>> snapshots = new ArrayList<>(rows.size());
        Map<String, List<Integer>> children = new HashMap<>();
        ArrayDeque<String> queue = new ArrayDeque<>();
        boolean[] hidden = new boolean[rows.size()];
        int index = 0;
        int hiddenDepth = -1;
        for (T row : rows) {
            Map<?, ?> snapshot = snapshot(modelOf.apply(row));
            snapshots.add(snapshot);
            String parent = FeedFilterRules.text(snapshot, "parent_id");
            if (parent != null) children.computeIfAbsent(parent, key -> new ArrayList<>()).add(index);
            int depth = row instanceof CommentDepth ? ((CommentDepth) row).patchedditCommentDepth() : -1;
            if (depth <= hiddenDepth) hiddenDepth = -1;
            boolean matching = matches("t1", snapshot, rules);
            if (matching || (hiddenDepth >= 0 && depth > hiddenDepth)) {
                hidden[index] = true;
                enqueue(snapshot, queue);
            }
            if (matching && hiddenDepth < 0 && depth >= 0) hiddenDepth = depth;
            index++;
        }
        Set<String> visited = new HashSet<>();
        while (!queue.isEmpty()) {
            String name = queue.removeFirst();
            if (!visited.add(name)) continue;
            List<Integer> replies = children.get(name);
            if (replies == null) continue;
            for (int child : replies) {
                hidden[child] = true;
                enqueue(snapshots.get(child), queue);
            }
        }
        boolean changed = false;
        index = 0;
        for (Iterator<T> it = rows.iterator(); it.hasNext(); ) {
            it.next();
            if (hidden[index++]) {
                it.remove();
                changed = true;
            }
        }
        return changed;
    }

    private static void enqueue(Map<?, ?> comment, ArrayDeque<String> queue) {
        String name = FeedFilterRules.text(comment, "name");
        if (name == null) {
            String id = FeedFilterRules.text(comment, "id");
            if (id != null && "t1".equals(comment.get("kind"))) name = "t1_" + id;
        }
        if (name != null && name.startsWith("t1_")) queue.add(name);
    }

    private static boolean hide(Object model, String kind, FeedFilterRules rules) {
        return !rules.isEmpty() && matches(kind, snapshot(model), rules);
    }

    private static boolean matches(String kind, Map<?, ?> data, FeedFilterRules rules) {
        if (!kind.equals(data.get("kind"))) return false;
        return rules.hides(kind, data);
    }

    private static Map<?, ?> snapshot(Object model) {
        if (!(model instanceof ThingMetadataCarrier)) return Collections.emptyMap();
        Object data = ((ThingMetadataCarrier) model).getPatchedditMetadata().get(FeedFilterMetadata.KEY);
        return data instanceof Map<?, ?> ? (Map<?, ?>) data : Collections.emptyMap();
    }
}
