/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.redditisfun.http;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import app.morphe.extension.redditisfun.ImgurAlbumsPatch;
import app.morphe.extension.redditisfun.RedgifsApiPatch;
import app.morphe.extension.redditisfun.media.VideoPrefetch;
import app.morphe.extension.shared.fixes.api.FailedGalleryMetadataPatch;
import app.morphe.extension.shared.fixes.api.RedditInfoResponsePatch;
import app.morphe.extension.shared.fixes.comments.MoreChildrenResponsePatch;
import app.morphe.extension.shared.fixes.feed.RAllPatch;
import app.morphe.extension.shared.fixes.feed.RandomSubredditInterceptor;
import app.morphe.extension.shared.fixes.links.EscapedUrlsPatch;
import app.morphe.extension.shared.requests.BaseOkHttpRequestHook;
import okhttp3.Interceptor;

public final class OkHttpRequestHook extends BaseOkHttpRequestHook {
    private OkHttpRequestHook() {}

    // RIF pins HTTP/1.1 and keeps two idle connections for the API, images and video together, so
    // about one request in five pays for a new TCP and TLS handshake.
    @Override
    protected boolean useSharedTransport() { return true; }

    public static synchronized void init() {
        if (INSTANCE == null) INSTANCE = new OkHttpRequestHook();
    }

    @Override
    protected List<Interceptor> getInterceptors() {
        return Arrays.asList(new EscapedUrlsPatch(), new FailedGalleryMetadataPatch(), new RedditInfoResponsePatch(),
                new MoreChildrenResponsePatch(),
                new ImgurAlbumsPatch(), new RedgifsApiPatch(), new RAllPatch(), new RandomSubredditInterceptor(),
                new VideoPrefetch());
    }

    @Override
    protected List<Interceptor> getNetworkInterceptors() {
        return Collections.emptyList();
    }
}
