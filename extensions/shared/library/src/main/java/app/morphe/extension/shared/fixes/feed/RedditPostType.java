/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.fixes.feed;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

import app.morphe.extension.shared.fixes.feed.FeedFilterRules.PostType;
import okhttp3.HttpUrl;

final class RedditPostType {
    private RedditPostType() {}

    static boolean isCrosspost(JSONObject post) {
        String parentName = FeedFilterRules.text(post, "crosspost_parent");
        return (parentName != null && parentName.startsWith("t3_")) || crosspostOriginal(post) != null;
    }

    static PostType contentType(JSONObject post) {
        JSONObject original = crosspostOriginal(post);
        PostType type = original == null ? null : classify(original);
        return type == null ? classify(post) : type;
    }

    private static JSONObject crosspostOriginal(JSONObject post) {
        JSONArray parents = post.optJSONArray("crosspost_parent_list");
        return parents == null ? null : parents.optJSONObject(0);
    }

    private static PostType classify(JSONObject post) {
        if (post.optJSONObject("poll_data") != null) return PostType.POLL;
        if (post.optBoolean("is_gallery") || post.optJSONObject("gallery_data") != null) return PostType.GALLERY;

        String hint = post.optString("post_hint");
        if (post.optBoolean("is_self") || "self".equals(hint)) return PostType.TEXT;
        JSONObject video = videoMetadata(post.optJSONObject("secure_media"), "reddit_video");
        if (video == null) video = videoMetadata(post.optJSONObject("media"), "reddit_video");
        if (video == null) video = videoMetadata(post.optJSONObject("preview"), "reddit_video_preview");

        HttpUrl url = FeedFilterRules.postUrl(post);
        String path = url == null ? "" : url.encodedPath().toLowerCase(Locale.ROOT);
        if (path.endsWith(".gif") || path.endsWith(".gifv") || (video != null && video.optBoolean("is_gif"))) {
            return PostType.GIF;
        }
        if (video != null || post.optBoolean("is_video") || "hosted:video".equals(hint) || "rich:video".equals(hint)
                || path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".mov")) {
            return PostType.VIDEO;
        }
        if ("image".equals(hint) || path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png")
                || path.endsWith(".webp") || path.endsWith(".avif")) {
            return PostType.IMAGE;
        }
        if ("link".equals(hint) || url != null) return PostType.LINK;
        return null;
    }

    private static JSONObject videoMetadata(JSONObject object, String key) {
        return object == null ? null : object.optJSONObject(key);
    }
}
