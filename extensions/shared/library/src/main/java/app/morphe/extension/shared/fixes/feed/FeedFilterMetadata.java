/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.fixes.feed;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.logging.Logger;

import app.morphe.extension.shared.requests.ThingMetadata;

public final class FeedFilterMetadata {
    private static final Logger LOG = Logger.getLogger("PatchedditFeedFilter");
    public static final String KEY = "feedFilter";
    private static final int MAX_DEPTH = 256;
    private static final String[] COMMON = {
            "id", "name", "author", "distinguished", "subreddit", "subreddit_name_prefixed",
            "author_flair_text", "score_hidden", "hide_score",
    };
    private static final String[] POST = {"title", "link_flair_text", "num_comments"};
    private static final String[] COMMENT = {"parent_id", "body", "controversiality"};

    private FeedFilterMetadata() {}

    static boolean attach(Object response) throws JSONException {
        return walk(response, 0);
    }

    private static boolean walk(Object value, int depth) throws JSONException {
        if (depth > MAX_DEPTH) {
            LOG.warning("Skipping feed metadata on deeply nested Reddit content.");
            return false;
        }
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            boolean changed = false;
            for (int i = 0; i < array.length(); i++) changed |= walk(array.opt(i), depth + 1);
            return changed;
        }
        if (!(value instanceof JSONObject)) return false;
        JSONObject thing = (JSONObject) value;
        JSONObject data = thing.optJSONObject("data");
        switch (thing.optString("kind")) {
            case "Listing":
                return data != null && walk(data.optJSONArray("children"), depth + 1);
            case "t3":
                return data != null && attachThing(data, true, depth);
            case "t1":
                return data != null && attachThing(data, false, depth);
            case "more":
                if (data == null) return false;
                JSONObject placeholder = new JSONObject().put("kind", "more");
                copy(data, placeholder, new String[]{"id", "name", "parent_id"});
                metadata(data).put(KEY, placeholder);
                return true;
            case "":
                JSONObject envelope = thing.optJSONObject("json");
                if (envelope == null) return false;
                JSONArray errors = envelope.optJSONArray("errors");
                if (errors != null && errors.length() != 0) return false;
                JSONObject result = envelope.optJSONObject("data");
                return result != null && walk(result.optJSONArray("things"), depth + 1);
            default:
                return false;
        }
    }

    private static boolean attachThing(JSONObject data, boolean post, int depth) throws JSONException {
        JSONObject snapshot = new JSONObject().put("kind", post ? "t3" : "t1");
        Object blocked = data.opt("author_is_blocked");
        if (blocked instanceof Boolean) snapshot.put("author_is_blocked", blocked);
        copy(data, snapshot, COMMON);
        copy(data, snapshot, post ? POST : COMMENT);
        if (FeedFilterRules.hasVisibleScore(data)) snapshot.put("score", data.opt("score"));
        if (post) {
            String domain = FeedFilterRules.postDomain(data, FeedFilterRules.subredditName(data));
            if (domain != null) snapshot.put("domain", domain);
            FeedFilterRules.PostType type = RedditPostType.contentType(data);
            if (type != null) snapshot.put("post_type", type.value());
            snapshot.put("is_crosspost", RedditPostType.isCrosspost(data));
        }
        // Replace rather than merge so missing fields, including block status, don't stay stale.
        metadata(data).put(KEY, snapshot);

        if (post) {
            JSONArray parents = data.optJSONArray("crosspost_parent_list");
            if (parents != null) {
                if (depth >= MAX_DEPTH) {
                    LOG.warning("Skipping feed metadata on deeply nested Reddit crossposts.");
                } else {
                    for (int i = 0; i < parents.length(); i++) {
                        JSONObject parent = parents.optJSONObject(i);
                        if (parent != null) attachThing(parent, true, depth + 1);
                    }
                }
            }
        } else {
            walk(data.optJSONObject("replies"), depth + 1);
        }
        return true;
    }

    private static JSONObject metadata(JSONObject data) throws JSONException {
        JSONObject metadata = data.optJSONObject(ThingMetadata.KEY);
        if (metadata == null) {
            metadata = new JSONObject();
            data.put(ThingMetadata.KEY, metadata);
        }
        return metadata;
    }

    private static void copy(JSONObject data, JSONObject snapshot, String[] keys) throws JSONException {
        for (String key : keys) {
            Object value = data.opt(key);
            if (value == JSONObject.NULL || value instanceof String || value instanceof Boolean || value instanceof Number) {
                snapshot.put(key, value);
            }
        }
    }
}
