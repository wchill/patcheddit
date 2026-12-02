/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

final class ArchivedCommentThread {
    static final String POST = "1ya8t7g";
    static final String EARLIER = "19th575m4f0jm";
    static final String LATER = "19th5nxzfhtvm";
    static final String DEEP_PARENT = "19thfe9tv34hw";
    static final String DEEP_CHILD = "19thfl8z42cn9";

    final Map<String, JSONObject> comments = new HashMap<>();
    final Map<String, JSONObject> placeholders = new HashMap<>();
    final JSONArray initial;

    ArchivedCommentThread() throws Exception {
        index(asset("thread.json"), false);
        initial = asset("thread-limited.json");
        index(initial, true);
    }

    static JSONObject listing(JSONArray children) throws Exception {
        return new JSONObject().put("kind", "Listing").put("data", new JSONObject()
                .put("children", children).put("before", JSONObject.NULL).put("after", JSONObject.NULL));
    }

    JSONObject withoutReplies(String id) throws Exception {
        JSONObject copy = new JSONObject(comments.get(id).toString());
        copy.getJSONObject("data").put("replies", "");
        return copy;
    }

    JSONArray childIds(String parent) throws Exception {
        return placeholders.get("t1_" + parent).getJSONObject("data").getJSONArray("children");
    }

    private static JSONArray asset(String name) throws Exception {
        try (InputStream stream = PatchedditInstrumentation.instance.getContext().getAssets().open(name)) {
            return new JSONObject(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getJSONArray("data");
        }
    }

    private void index(JSONArray things, boolean limited) throws Exception {
        for (int i = 0; i < things.length(); i++) {
            JSONObject thing = things.getJSONObject(i);
            JSONObject data = thing.getJSONObject("data");
            if ("more".equals(thing.getString("kind"))) {
                if (limited) placeholders.put(data.getString("parent_id"), thing);
            } else {
                if (!limited) comments.put(data.getString("id"), thing);
                JSONObject replies = data.optJSONObject("replies");
                if (replies != null) index(replies.getJSONObject("data").getJSONArray("children"), limited);
            }
        }
    }
}
