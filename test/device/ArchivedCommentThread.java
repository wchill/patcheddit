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
        this(asset("thread.json"), asset("thread-limited.json"));
    }

    private ArchivedCommentThread(JSONArray full, JSONArray limited) throws Exception {
        index(full, false);
        initial = limited;
        index(initial, true);
    }

    static ArchivedCommentThread synthetic() throws Exception {
        JSONArray full = new JSONArray();
        JSONArray limited = new JSONArray();
        for (String parent : new String[]{EARLIER, LATER}) {
            JSONArray children = new JSONArray();
            JSONArray ids = new JSONArray();
            int count = parent.equals(LATER) ? 25 : 1;
            for (int i = 0; i < count; i++) {
                String id = (parent.equals(LATER) ? "fixturelater" : "fixtureearlier") + i;
                ids.put(id);
                children.put(comment(id, "t1_" + parent, 1, new JSONArray()));
            }
            full.put(comment(parent, "t3_" + POST, 0, children));
            JSONObject more = new JSONObject().put("kind", "more").put("data", new JSONObject()
                    .put("id", ids.getString(0)).put("name", "t1_" + ids.getString(0))
                    .put("parent_id", "t1_" + parent).put("depth", 1).put("children", ids).put("count", count));
            limited.put(comment(parent, "t3_" + POST, 0, new JSONArray().put(more)));
        }
        JSONObject deep = comment(DEEP_PARENT, "t1_fixtureancestor27", 28,
                new JSONArray().put(comment(DEEP_CHILD, "t1_" + DEEP_PARENT, 29, new JSONArray())));
        for (int i = 27; i >= 0; i--) {
            deep = comment("fixtureancestor" + i, i == 0 ? "t3_" + POST : "t1_fixtureancestor" + (i - 1),
                    i, new JSONArray().put(deep));
        }
        full.put(deep);
        limited.put(new JSONObject(deep.toString()));
        return new ArchivedCommentThread(full, limited);
    }

    private static JSONObject comment(String id, String parent, int depth, JSONArray replies) throws Exception {
        return new JSONObject().put("kind", "t1").put("data", new JSONObject()
                .put("id", id).put("name", "t1_" + id).put("link_id", "t3_" + POST)
                .put("parent_id", parent).put("depth", depth).put("body", "Owned fixture")
                .put("author", "fixture").put("author_flair_text", JSONObject.NULL)
                .put("subreddit", "fixture").put("is_submitter", false).put("distinguished", "")
                .put("body_html", "<p>Owned fixture</p>").put("permalink", "/comments/" + POST + "/fixture/" + id)
                .put("score", 1).put("likes", JSONObject.NULL).put("created_utc", 1)
                .put("score_hidden", false).put("saved", false).put("send_replies", true)
                .put("locked", false).put("can_mod_post", false).put("collapsed", false)
                .put("replies", replies.length() == 0 ? "" : listing(replies)));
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
