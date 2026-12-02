/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.fixes.feed;

import java.io.IOException;

import okhttp3.HttpUrl;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class FeedMetadataInterceptor implements Interceptor {
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    @Override
    public Response intercept(Chain chain) throws IOException {
        Response response = chain.proceed(chain.request());
        HttpUrl url = response.request().url();
        ResponseBody body = response.body();
        if (body == null || body.contentType() == null
                || !RedditFeedMetadata.matchesRequest(response.request().method(), url.host(), url.encodedPath())
                || !RedditFeedMetadata.shouldReadBody(response.code(), body.contentType().toString(),
                response.header("Content-Encoding"))) return response;
        if (body.contentLength() > RedditFeedMetadata.MAX_BODY_BYTES) return response;
        try (ResponseBody peek = response.peekBody(RedditFeedMetadata.MAX_BODY_BYTES + 1L)) {
            if (peek.contentLength() > RedditFeedMetadata.MAX_BODY_BYTES) return response;
            String original = peek.string();
            String annotated = RedditFeedMetadata.annotateResponse(original);
            if (original == annotated) return response;
            Response rewritten = response.newBuilder()
                    .removeHeader("Content-Length")
                    .removeHeader("Transfer-Encoding")
                    .removeHeader("ETag")
                    .removeHeader("Last-Modified")
                    .header("Content-Type", JSON.toString())
                    .body(ResponseBody.create(annotated, JSON)).build();
            response.close();
            return rewritten;
        } catch (IOException failure) {
            response.close();
            throw failure;
        }
    }
}
