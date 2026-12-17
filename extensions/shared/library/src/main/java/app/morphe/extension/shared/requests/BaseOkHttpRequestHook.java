/*
 * Copyright 2026 wchill.
 * https://github.com/wchill/patcheddit
 *
 * See the included NOTICE file for GPLv3 §7(b) and §7(c) terms that apply to this code.
 */

package app.morphe.extension.shared.requests;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import app.morphe.extension.shared.fixes.feed.FeedMetadataInterceptor;
import app.morphe.extension.shared.fixes.feed.MatureContentInterceptor;
import app.morphe.extension.shared.settings.FeedFilterSettings;
import okhttp3.ConnectionPool;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;


/**
 * @noinspection unused
 */
public abstract class BaseOkHttpRequestHook {
    protected static BaseOkHttpRequestHook INSTANCE;

    protected BaseOkHttpRequestHook() {}

    protected abstract List<Interceptor> getInterceptors();
    protected abstract List<Interceptor> getNetworkInterceptors();

    // One pool for every client built from the app's, so idle connections survive between requests.
    private static final ConnectionPool POOL = new ConnectionPool(16, 5, TimeUnit.MINUTES);

    /**
     * Whether to allow HTTP/2 and share {@link #POOL} instead of the app's own transport settings.
     * Overrides must not mention OkHttp types: the patcher cannot join such overrides across extensions.
     */
    protected boolean useSharedTransport() { return false; }

    public static OkHttpClient.Builder installInterceptor(OkHttpClient.Builder builder) {
        if (INSTANCE.useSharedTransport()) {
            builder.protocols(Arrays.asList(Protocol.HTTP_2, Protocol.HTTP_1_1)).connectionPool(POOL);
        }
        if (FeedFilterSettings.isPatchIncluded()) {
            Interceptor feedMetadata = new FeedMetadataInterceptor();
            if (!contains(builder.interceptors(), feedMetadata)) {
                builder.interceptors().add(0, feedMetadata);
            }
        }
        Interceptor matureContent = new MatureContentInterceptor();
        if (!contains(builder.interceptors(), matureContent)) {
            // Filter the final response, including content produced by other Patcheddit interceptors.
            builder.interceptors().add(0, matureContent);
        }
        for (Interceptor interceptor : INSTANCE.getInterceptors()) {
            if (!contains(builder.interceptors(), interceptor)) {
                builder.addInterceptor(interceptor);
            }
        }

        Interceptor throttle = new RedditThrottlingInterceptor();
        if (!contains(builder.networkInterceptors(), throttle)) {
            builder.addNetworkInterceptor(throttle);
        }
        for (Interceptor interceptor : INSTANCE.getNetworkInterceptors()) {
            if (!contains(builder.networkInterceptors(), interceptor)) {
                builder.addNetworkInterceptor(interceptor);
            }
        }

        return builder;
    }

    private static boolean contains(List<Interceptor> installed, Interceptor candidate) {
        for (Interceptor interceptor : installed) {
            if (interceptor.getClass() == candidate.getClass()) return true;
        }
        return false;
    }
}
