/*
 * Copyright 2026 wchill.
 * https://github.com/wchill/patcheddit
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.fixes.comments;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.requests.RedditRequestParameters;
import app.morphe.extension.shared.requests.RedditRouteResponseShim;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class MoreChildrenResponsePatch extends RedditRouteResponseShim {
    private static final MediaType JSON = MediaType.get("application/json");
    private static final int MAX_REMEMBERED_CHILDREN = 10_000;
    private static final Map<String, Placement> RECENT_PLACEMENTS = new LinkedHashMap<>(16, 0.75f, true);

    public MoreChildrenResponsePatch() {
        super("/api/morechildren", "GET", "POST");
    }

    @Override
    public boolean isPatchIncluded() {
        // Overridden by patch.
        return false;
    }

    @NonNull
    @Override
    protected Response shimResponse(@NonNull Chain chain, @NonNull Request request)
            throws IOException {
        Map<String, String> parameters = RedditRequestParameters.read(request);
        String linkId = required(parameters, "link_id");
        String children = required(parameters, "children");
        String postId = stripPrefix(linkId, "t3_");
        String sort = parameters.get("sort");
        String profileImg = parameters.get("profile_img");

        LinkedHashSet<String> targetIds = new LinkedHashSet<>();
        for (String child : children.split(",")) {
            if (!child.isEmpty()) targetIds.add(stripPrefix(child, "t1_"));
        }
        if (targetIds.isEmpty()) throw new IOException("Reddit morechildren request has no child IDs");

        List<JSONObject> things = new ArrayList<>();
        Set<String> emittedIds = new HashSet<>();
        Set<String> emittedFullNames = new HashSet<>();
        Map<String, JSONObject> bulkComments = new HashMap<>();
        Map<String, Placement> placements = new HashMap<>();
        List<String> deferredIds = new ArrayList<>();
        boolean bulkAttempted = false;
        Response failure = null;
        Response.Builder responseBuilder = null;

        try {
            for (String childId : targetIds) {
                if (emittedIds.contains(childId)) continue;

                JSONObject focused = bulkComments.get(childId);
                if (focused == null) {
                    Request focusedRequest = request.newBuilder()
                            .url(focusedCommentUrl(request.url(), postId, childId, sort, profileImg))
                            .get()
                            .build();
                    Response response = chain.proceed(focusedRequest);
                    if (!response.isSuccessful()) {
                        if (response.code() < 500) return response;
                        closeQuietly(failure);
                        // Don't keep an exchange slot while looking up another comment.
                        try (Response unavailable = response) {
                            failure = unavailable.newBuilder()
                                    .removeHeader("Content-Length")
                                    .body(unavailable.peekBody(64 * 1024L))
                                    .build();
                        }
                        deferredIds.add(childId);
                        continue;
                    }

                    try (Response success = response) {
                        if (responseBuilder == null) responseBuilder = success.newBuilder();
                        focused = focusedComment(responseBody(success), childId);
                    }
                }
                if (focused == null) continue;

                String parentId = focused.getJSONObject("data").optString("parent_id");
                flattenThing(focused, emittedIds, emittedFullNames, things);

                int remaining = 0;
                if (!bulkAttempted) {
                    for (String id : targetIds) {
                        if (!emittedIds.contains(id) && ++remaining == 2) break;
                    }
                }
                if (remaining >= 2
                        && (parentId.startsWith("t1_") || parentId.equals("t3_" + postId))) {
                    bulkAttempted = true;
                    boolean topLevel = parentId.startsWith("t3_");
                    String parentCommentId = topLevel ? null : stripPrefix(parentId, "t1_");
                    Request bulkRequest = request.newBuilder()
                            .url(parentListingUrl(request.url(), postId, parentCommentId, sort, profileImg))
                            .get()
                            .build();
                    Response bulkResponse = chain.proceed(bulkRequest);
                    int code = bulkResponse.code();
                    if (!bulkResponse.isSuccessful() && code != 404 && code < 500) return bulkResponse;
                    try (Response bulk = bulkResponse) {
                        if (!bulk.isSuccessful()) continue;
                        String bulkJson = responseBody(bulk);
                        JSONArray candidates;
                        if (topLevel) {
                            candidates = listingChildren(bulkJson);
                        } else {
                            JSONObject parent = focusedComment(bulkJson, parentCommentId);
                            candidates = parent == null ? null : replyChildren(parent.getJSONObject("data").opt("replies"));
                        }
                        if (candidates != null) {
                            collectComments(candidates, targetIds, bulkComments, placements, postId);
                        }
                    }
                }
            }

            // A later bulk lookup can recover targets that failed earlier in the loop.
            for (String id : deferredIds) {
                JSONObject recovered = bulkComments.get(id);
                if (recovered != null && !emittedIds.contains(id)) {
                    flattenThing(recovered, emittedIds, emittedFullNames, things);
                }
            }
            for (JSONObject thing : things) {
                if ("more".equals(thing.getString("kind"))) {
                    indexPlacement(placements, postId, thing.getJSONObject("data"));
                }
            }

            if (responseBuilder == null) {
                if (failure != null) {
                    Response retry = failure;
                    failure = null;
                    return retry;
                }
                throw new IOException("Reddit returned no focused comments");
            }

            Map<String, JSONObject> continuations = new LinkedHashMap<>();
            for (String id : deferredIds) {
                if (emittedIds.contains(id)) continue;
                String key = placementKey(postId, id);
                Placement placement = placements.get(key);
                if (placement == null) {
                    synchronized (RECENT_PLACEMENTS) {
                        placement = RECENT_PLACEMENTS.get(key);
                    }
                }
                if (placement == null) {
                    // The request only contains IDs; placing an unverified child under a sibling
                    // silently corrupts the tree. Leave the original expansion available for retry.
                    if (failure != null) {
                        Response retry = failure;
                        failure = null;
                        return retry;
                    }
                    throw new IOException("Could not locate Reddit continuation parent for " + id);
                }
                JSONObject continuation = continuations.get(placement.parentId);
                if (continuation == null) {
                    continuation = new JSONObject()
                            .put("name", "t1_" + id)
                            .put("id", id)
                            .put("parent_id", placement.parentId)
                            .put("children", new JSONArray());
                    if (placement.depth >= 0) continuation.put("depth", placement.depth);
                    continuations.put(placement.parentId, continuation);
                }
                JSONArray pending = continuation.getJSONArray("children");
                pending.put(id);
                continuation.put("count", pending.length());
            }
            for (JSONObject continuation : continuations.values()) {
                things.add(new JSONObject().put("kind", "more").put("data", continuation));
            }
            JSONArray ordered = orderThings(things, emittedFullNames, emittedIds, targetIds);
            JSONObject data = new JSONObject().put("things", ordered);
            JSONObject json = new JSONObject()
                    .put("errors", new JSONArray())
                    .put("data", data);
            String responseJson = new JSONObject().put("json", json).toString();
            return responseBuilder
                    .request(request)
                    .removeHeader("Content-Length")
                    .header("Content-Type", "application/json")
                    .body(ResponseBody.create(responseJson, JSON))
                    .build();
        } catch (JSONException exception) {
            throw new IOException("Could not read or build Reddit morechildren response", exception);
        } finally {
            closeQuietly(failure);
        }
    }

    /** Records where Reddit placed the placeholder, not the contents of any comment. */
    public static void rememberPlaceholder(String postId, JSONObject data) {
        synchronized (RECENT_PLACEMENTS) {
            indexPlacement(RECENT_PLACEMENTS, postId, data);
            Iterator<String> oldest = RECENT_PLACEMENTS.keySet().iterator();
            while (RECENT_PLACEMENTS.size() > MAX_REMEMBERED_CHILDREN) {
                oldest.next();
                oldest.remove();
            }
        }
    }

    private static String placementKey(String postId, String childId) {
        return postId + ":" + childId;
    }

    private static void indexPlacement(Map<String, Placement> placements, String postId, JSONObject data) {
        String parentId = data.optString("parent_id");
        JSONArray children = data.optJSONArray("children");
        if (children == null || (!parentId.startsWith("t1_") && !parentId.equals("t3_" + postId))) return;
        Placement placement = new Placement(parentId, data.optInt("depth", -1));
        for (int i = 0; i < children.length(); i++) {
            String childId = children.optString(i);
            if (!childId.isEmpty()) placements.put(placementKey(postId, childId), placement);
        }
    }

    private static final class Placement {
        final String parentId;
        final int depth;

        Placement(String parentId, int depth) {
            this.parentId = parentId;
            this.depth = depth;
        }
    }

    private static JSONArray orderThings(
            List<JSONObject> things, Set<String> names, Set<String> ids, Set<String> targets
    ) throws JSONException, IOException {
        List<JSONObject> roots = new ArrayList<>();
        Map<String, List<JSONObject>> replies = new HashMap<>();
        Map<String, JSONObject> moreByParent = new LinkedHashMap<>();
        Map<String, Set<String>> pendingByParent = new HashMap<>();
        int commentCount = 0;

        for (JSONObject thing : things) {
            JSONObject data = thing.getJSONObject("data");
            String parent = data.optString("parent_id");
            if (parent.startsWith("t1_") && targets.contains(parent.substring(3)) && !names.contains(parent)) {
                // An in-batch parent that could not be loaded is not a root in the client's tree.
                throw new IOException("Missing requested Reddit parent " + parent);
            }
            boolean comment = "t1".equals(thing.getString("kind"));
            if (comment) {
                commentCount++;
            } else {
                JSONArray pending = data.getJSONArray("children");
                // Some clients keep just one paged placeholder per parent.
                if (pending.length() > 0) {
                    JSONObject more = moreByParent.computeIfAbsent(parent, key -> thing);
                    Set<String> children = pendingByParent.computeIfAbsent(parent, key -> new LinkedHashSet<>());
                    for (int i = 0; i < pending.length(); i++) {
                        String id = pending.getString(i);
                        if (!ids.contains(id)) children.add(id);
                    }
                    JSONObject moreData = more.getJSONObject("data");
                    moreData.put("count", Math.max(moreData.optInt("count"), data.optInt("count")));
                    continue;
                }
            }
            appendThing(thing, parent, names, roots, replies);
        }

        for (Map.Entry<String, JSONObject> entry : moreByParent.entrySet()) {
            String parent = entry.getKey();
            Set<String> children = pendingByParent.get(parent);
            if (children.isEmpty()) continue;
            JSONObject thing = entry.getValue();
            JSONObject data = thing.getJSONObject("data");
            if (ids.contains(data.optString("id"))) {
                String first = children.iterator().next();
                data.put("id", first).put("name", "t1_" + first);
            }
            data.put("children", new JSONArray(children));
            data.put("count", Math.max(data.optInt("count"), children.size()));
            appendThing(thing, parent, names, roots, replies);
        }

        // Some clients walk the flat response in order, so each subtree must stay together.
        JSONArray ordered = new JSONArray();
        ArrayDeque<Iterator<JSONObject>> branches = new ArrayDeque<>();
        branches.push(roots.iterator());
        while (!branches.isEmpty()) {
            Iterator<JSONObject> branch = branches.peek();
            if (!branch.hasNext()) {
                branches.pop();
                continue;
            }
            JSONObject thing = branch.next();
            ordered.put(thing);
            if ("t1".equals(thing.getString("kind"))) {
                commentCount--;
                List<JSONObject> children = replies.get(thing.getJSONObject("data").getString("name"));
                if (children != null) branches.push(children.iterator());
            }
        }
        if (commentCount != 0) throw new JSONException("Cycle in Reddit comment parents");
        return ordered;
    }

    private static void appendThing(JSONObject thing, String parent, Set<String> names,
                                    List<JSONObject> roots, Map<String, List<JSONObject>> replies) {
        List<JSONObject> siblings = names.contains(parent)
                ? replies.computeIfAbsent(parent, key -> new ArrayList<>())
                : roots;
        siblings.add(thing);
    }

    private static HttpUrl focusedCommentUrl(
            HttpUrl original,
            String postId,
            String commentId,
            String sort,
            String profileImg
    ) {
        HttpUrl.Builder url = original.newBuilder()
                .encodedPath("/comments/" + postId + "/comment/" + commentId + ".json")
                .query(null)
                .addQueryParameter("context", "0")
                .addQueryParameter("raw_json", "1");
        if (sort != null && !sort.isEmpty()) url.addQueryParameter("sort", sort);
        if (profileImg != null && !profileImg.isEmpty()) {
            url.addQueryParameter("profile_img", profileImg);
        }
        return url.build();
    }

    private static HttpUrl parentListingUrl(
            HttpUrl original, String postId, String parentCommentId, String sort, String profileImg
    ) {
        HttpUrl.Builder url = (parentCommentId == null
                ? original.newBuilder().encodedPath("/comments/" + postId + ".json").query(null)
                : focusedCommentUrl(original, postId, parentCommentId, sort, profileImg).newBuilder())
                .addQueryParameter("limit", "500")
                .addQueryParameter("depth", parentCommentId == null ? "2" : "10");
        if (parentCommentId == null) {
            url.addQueryParameter("raw_json", "1");
            if (sort != null && !sort.isEmpty()) url.addQueryParameter("sort", sort);
            if (profileImg != null && !profileImg.isEmpty()) {
                url.addQueryParameter("profile_img", profileImg);
            }
        }
        return url.build();
    }

    private static void closeQuietly(Response response) {
        if (response != null) response.close();
    }

    private static String responseBody(Response response) throws IOException {
        ResponseBody body = response.body();
        if (body == null) {
            response.close();
            throw new IOException("Reddit comment response has no body");
        }
        return body.string();
    }

    private static JSONArray listingChildren(String responseJson) throws JSONException {
        return new JSONArray(responseJson).getJSONObject(1)
                .getJSONObject("data").getJSONArray("children");
    }

    private static JSONObject focusedComment(String responseJson, String expectedId)
            throws JSONException, IOException {
        JSONArray children = listingChildren(responseJson);
        if (children.length() == 0) return null;

        JSONObject focused = children.getJSONObject(0);
        String id = focused.getJSONObject("data").optString("id");
        if (!expectedId.equals(id)) {
            throw new IOException("Reddit returned unexpected focused comment " + id);
        }
        return focused;
    }

    private static JSONArray replyChildren(Object replies) {
        if (!(replies instanceof JSONObject)) return null;
        JSONObject data = ((JSONObject) replies).optJSONObject("data");
        return data == null ? null : data.optJSONArray("children");
    }

    private static void collectComments(
            JSONArray children,
            Set<String> targets,
            Map<String, JSONObject> comments,
            Map<String, Placement> placements,
            String postId
    ) throws JSONException {
        for (int i = 0; i < children.length(); i++) {
            JSONObject thing = children.getJSONObject(i);
            String kind = thing.getString("kind");
            JSONObject data = thing.getJSONObject("data");
            if ("more".equals(kind)) {
                indexPlacement(placements, postId, data);
                continue;
            }
            if (!"t1".equals(kind)) continue;
            String id = data.getString("id");
            if (targets.contains(id)) comments.put(id, thing);
            JSONArray replies = replyChildren(data.opt("replies"));
            if (replies != null) collectComments(replies, targets, comments, placements, postId);
        }
    }

    private static void flattenThing(
            JSONObject thing,
            Set<String> emittedIds,
            Set<String> emittedFullNames,
            List<JSONObject> output
    ) throws JSONException {
        String kind = thing.getString("kind");
        JSONObject data = thing.getJSONObject("data");

        if ("t1".equals(kind)) {
            Object replies = data.opt("replies");
            String id = data.getString("id");
            if (emittedIds.add(id)) {
                if (!emittedFullNames.add(data.getString("name"))) {
                    throw new JSONException("Duplicate Reddit comment fullname");
                }
                // morechildren is flat, but a focused listing includes complete reply subtrees.
                data.put("replies", "");
                output.add(thing);
            }
            flattenReplies(replies, emittedIds, emittedFullNames, output);
        } else if ("more".equals(kind)
                && emittedFullNames.contains(data.optString("parent_id"))) {
            output.add(thing);
        } else {
            throw new JSONException("Unexpected focused comment kind or parent: " + kind);
        }
    }

    private static void flattenReplies(
            Object replies,
            Set<String> emittedIds,
            Set<String> emittedFullNames,
            List<JSONObject> output
    ) throws JSONException {
        JSONArray children = replyChildren(replies);
        if (children == null) return;
        for (int i = 0; i < children.length(); i++) {
            flattenThing(
                    children.getJSONObject(i),
                    emittedIds,
                    emittedFullNames,
                    output
            );
        }
    }

    private static String required(Map<String, String> parameters, String name) throws IOException {
        String value = parameters.get(name);
        if (value == null || value.isEmpty()) {
            throw new IOException("Reddit morechildren request is missing " + name);
        }
        return value;
    }

    private static String stripPrefix(String value, String prefix) throws IOException {
        if (value == null || !value.startsWith(prefix)) return value;
        String stripped = value.substring(prefix.length());
        if (stripped.isEmpty()) throw new IOException("Invalid Reddit fullname " + value);
        return stripped;
    }
}
