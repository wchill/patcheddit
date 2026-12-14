/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.content.Context;
import android.os.Bundle;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public final class InfinityNetworkThrottleDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        check(context.getPackageName().startsWith("app.patcheddit.rollout."), "Requires a disposable APK");
        ClassLoader loader = context.getClassLoader();
        Class<?> clientType = loader.loadClass("lj4");
        Class<?> requestType = loader.loadClass("p7");
        Class<?> builderType = loader.loadClass("lj5");
        Class<?> callType = loader.loadClass("zj5");
        Class<?> responseType = loader.loadClass("ds5");
        Object client = clientType.getConstructor().newInstance();
        Field proxy = clientType.getDeclaredField("C");
        proxy.setAccessible(true);
        Field exchanges = loader.loadClass("app.morphe.extension.infinity.http.NativeRedditLookups")
                .getDeclaredField("EXCHANGES");
        exchanges.setAccessible(true);
        Map<?, ?> active = (Map<?, ?>) exchanges.get(null);
        var failure = new AtomicReference<Throwable>();
        var executor = Executors.newSingleThreadExecutor();
        try (var server = new ServerSocket(0, 10, InetAddress.getLoopbackAddress())) {
            proxy.set(client, new java.net.Proxy(java.net.Proxy.Type.HTTP,
                    new InetSocketAddress(InetAddress.getLoopbackAddress(), server.getLocalPort())));
            Thread responder = new Thread(() -> {
                try {
                    while (!server.isClosed()) {
                        try (var socket = server.accept()) {
                            socket.setSoTimeout(3000);
                            var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                            String line = reader.readLine();
                            check(line != null && line.startsWith("GET http://oauth.reddit.com/throttle-fixture/"),
                                    "Unexpected wire request");
                            while (!(line = reader.readLine()).isEmpty()) {
                                check(!line.regionMatches(true, 0, "Authorization:", 0, 14), "Fixture sent credentials");
                            }
                            socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n"
                                    + "Content-Length: 2\r\nConnection: close\r\n\r\n{}").getBytes(StandardCharsets.US_ASCII));
                        }
                    }
                } catch (Throwable error) {
                    if (!server.isClosed()) failure.set(error);
                }
            }, "Infinity throttle fixture");
            responder.setDaemon(true);
            responder.start();
            for (int i = 0; i < 35; i++) {
                Object builder = builderType.getConstructor().newInstance();
                builderType.getMethod("s", String.class).invoke(builder,
                        "http://oauth.reddit.com/throttle-fixture/" + i);
                Object request = builderType.getMethod("c").invoke(builder);
                Object call = callType.getConstructor(clientType, requestType).newInstance(client, request);
                var response = executor.submit(() -> {
                    try (AutoCloseable result = (AutoCloseable) callType.getMethod("e").invoke(call)) {
                        Object body = responseType.getField("x").get(result);
                        return body.getClass().getMethod("l").invoke(body);
                    }
                });
                try {
                    check("{}".equals(response.get(5, TimeUnit.SECONDS)), "Native response body changed");
                } finally {
                    callType.getMethod("cancel").invoke(call);
                    response.cancel(true);
                }
                check(failure.get() == null, "Local HTTP server failed: " + failure.get());
                synchronized (active) {
                    check(active.isEmpty(), "Completed native request retained " + active.size() + " exchange permits");
                }
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
