/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.requests;

import java.io.IOException;

import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import okio.BufferedSource;
import okio.ForwardingSource;
import okio.RealBufferedSource;

public final class RedditThrottlingInterceptor implements Interceptor {
    @Override public Response intercept(Chain chain) throws IOException {
        String host = chain.request().url().host();
        if (!RedditRouteResponseShim.isRedditHost(host)) return chain.proceed(chain.request());

        RedditNetworkThrottle.Permit permit = RedditNetworkThrottle.acquire(host, chain.call()::isCanceled);
        boolean transferred = false;
        try {
            Response response = chain.proceed(chain.request());
            ResponseBody body = response.body();
            if (body == null || body.contentLength() == 0) return response;
            Response wrapped = response.newBuilder().body(track(body, permit)).build();
            transferred = true;
            return wrapped;
        } finally {
            if (!transferred) permit.close();
        }
    }

    static ResponseBody track(ResponseBody body, RedditNetworkThrottle.Permit permit) {
        long length = body.contentLength();
        // Boost retains the buffer constructor, but inlines the Okio.buffer facade.
        BufferedSource source = new RealBufferedSource(new ForwardingSource(body.source()) {
            private long remaining = length;

            @Override public long read(Buffer sink, long byteCount) throws IOException {
                try {
                    long read = super.read(sink, byteCount);
                    if (read == -1 || (length >= 0 && (remaining -= read) == 0)) permit.close();
                    return read;
                } catch (IOException | RuntimeException exception) {
                    permit.close();
                    throw exception;
                }
            }

            @Override public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    permit.close();
                }
            }
        });
        return new ResponseBody() {
            @Override public MediaType contentType() { return body.contentType(); }
            @Override public long contentLength() { return length; }
            @Override public BufferedSource source() { return source; }
        };
    }
}
