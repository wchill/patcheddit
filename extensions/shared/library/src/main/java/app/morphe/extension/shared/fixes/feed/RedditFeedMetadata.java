/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.fixes.feed;

import org.json.JSONException;
import org.json.JSONTokener;

import java.util.logging.Logger;

import app.morphe.extension.shared.requests.RedditRouteResponseShim;
import app.morphe.extension.shared.settings.FeedFilterSettings;
import okhttp3.HttpUrl;

public final class RedditFeedMetadata {
    public static final int MAX_BODY_BYTES = 8 * 1024 * 1024;
    private static final Logger LOG = Logger.getLogger("PatchedditFeedMetadata");

    private RedditFeedMetadata() {}

    public static boolean matchesRequest(String method, String host, String encodedPath) {
        if (!RedditRouteResponseShim.isRedditHost(host)) return false;
        String path = RedditRouteResponseShim.normalizePath(encodedPath);
        return "GET".equals(method) || ("POST".equals(method)
                && (path.equals("/api/morechildren") || path.equals("/api/info") || path.equals("/api/v1/info")));
    }

    public static boolean shouldReadBody(int status, String contentType, String encoding) {
        return status >= 200 && status < 300 && MatureContentFilter.isJson(contentType)
                && (encoding == null || encoding.equalsIgnoreCase("identity"));
    }

    public static String annotateLegacyResponse(String body, String url, int code, String contentType, String method) {
        if (!FeedFilterSettings.isPatchIncluded() || url == null || body == null
                || !shouldReadBody(code, contentType, null)) return body;
        HttpUrl route = HttpUrl.parse(url);
        return route != null && matchesRequest(method, route.host(), route.encodedPath())
                ? annotateResponse(body) : body;
    }

    public static String annotateResponse(String body) {
        if (body.length() > MAX_BODY_BYTES) return body;
        try {
            JSONTokener tokener = new JSONTokener(body);
            Object root = tokener.nextValue();
            if (tokener.nextClean() != 0) throw new JSONException("Unexpected trailing content.");
            return FeedFilterMetadata.attach(root) ? root.toString() : body;
        } catch (JSONException | StackOverflowError failure) {
            LOG.warning("Could not annotate Reddit feed JSON; leaving it unchanged.");
            return body;
        }
    }
}
