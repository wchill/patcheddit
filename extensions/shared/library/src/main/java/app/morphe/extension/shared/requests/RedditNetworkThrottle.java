/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.shared.requests;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URI;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.vendored.RateLimiter;

public final class RedditNetworkThrottle {
    private static final int STARTS_PER_SECOND = 20;
    private static final int MAX_ACTIVE = 20;
    private static final long CANCEL_POLL_MILLIS = 50;
    private static final RedditNetworkThrottle SHARED = new RedditNetworkThrottle();

    // Warm up for one request interval so idle time doesn't accumulate burst credits.
    private final RateLimiter starts = RateLimiter.create(
            STARTS_PER_SECOND, TimeUnit.SECONDS.toMillis(1) / STARTS_PER_SECOND, TimeUnit.MILLISECONDS);
    private final Semaphore slots = new Semaphore(MAX_ACTIVE, true);

    @FunctionalInterface
    public interface Cancellation {
        boolean isCanceled();
    }

    public static Permit acquire(URI uri) throws IOException {
        return acquire(uri.getHost(), () -> false);
    }

    public static Permit acquire(String host, Cancellation cancellation) throws IOException {
        return SHARED.enter(host, cancellation);
    }

    Permit enter(String host, Cancellation cancellation) throws IOException {
        if (!RedditRouteResponseShim.isRedditHost(host)) return Permit.NONE;
        try {
            do {
                checkCanceled(cancellation);
            } while (!slots.tryAcquire(CANCEL_POLL_MILLIS, TimeUnit.MILLISECONDS));

            boolean admitted = false;
            try {
                do {
                    checkCanceled(cancellation);
                } while (!starts.tryAcquire(1, CANCEL_POLL_MILLIS, TimeUnit.MILLISECONDS));
                checkCanceled(cancellation);
                Permit permit = new Permit(slots);
                admitted = true;
                return permit;
            } finally {
                if (!admitted) slots.release();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            InterruptedIOException failure = new InterruptedIOException("Interrupted waiting for Reddit");
            failure.initCause(exception);
            throw failure;
        }
    }

    private static void checkCanceled(Cancellation cancellation) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Interrupted waiting for Reddit");
        if (cancellation.isCanceled()) throw new IOException("Canceled");
    }

    public static final class Permit implements AutoCloseable {
        private static final Permit NONE = new Permit(null);
        private final Semaphore slots;
        private final AtomicBoolean released = new AtomicBoolean();

        private Permit(Semaphore slots) {
            this.slots = slots;
        }

        @Override public void close() {
            if (slots != null && released.compareAndSet(false, true)) slots.release();
        }
    }
}
