/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.patcheddit.fixture;

import android.content.Context;
import android.os.Bundle;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;

public final class SyncUserInfoCacheDeviceTest {
    public static void run(Context context, Bundle arguments) throws Exception {
        FutureTask<String> result = new FutureTask<>(() ->
                reproduce(context, "true".equals(arguments.getString("expect-collision"))));
        PatchedditInstrumentation.instance.runOnMainSync(result);
        Bundle evidence = new Bundle();
        evidence.putString("stream", "\n" + result.get() + "\n");
        PatchedditInstrumentation.instance.sendStatus(0, evidence);
    }

    private static String reproduce(Context context, boolean expectCollision) throws Exception {
        ClassLoader loader = context.getClassLoader();
        Class<?> request = loader.loadClass("com.android.volley.Request");
        Class<?> response = loader.loadClass("com.android.volley.Response");
        Class<?> listener = loader.loadClass("com.android.volley.Response$Listener");
        Class<?> errors = loader.loadClass("com.android.volley.Response$ErrorListener");
        Class<?> infoType = loader.loadClass("y8.c1");
        Class<?> goldType = loader.loadClass("y8.s");
        Class<?> cache = loader.loadClass("com.android.volley.Cache");
        Class<?> delivery = loader.loadClass("com.android.volley.ResponseDelivery");
        Class<?> dispatcher = loader.loadClass("com.android.volley.CacheDispatcher");
        Class<?> waiter = loader.loadClass("com.android.volley.WaitingRequestManager");

        Class<?> job = loader.loadClass("com.laurencedawson.reddit_sync.jobs.CheckUserJob");
        Class<?> callback = loader.loadClass(job.getName() + "$b");
        Class<?> completion = loader.loadClass("j8.a");
        boolean[] finished = {false};
        Object onFinished = Proxy.newProxyInstance(loader, new Class<?>[]{completion}, (proxy, method, args) -> {
            if (method.getName().equals("onFinished")) finished[0] = true;
            return null;
        });
        var constructor = callback.getDeclaredConstructor(job, completion);
        constructor.setAccessible(true);
        Object onUserInfo = constructor.newInstance(null, onFinished);
        ClassCastException[] crash = {null};
        String[] payload = {null};
        Object observe = Proxy.newProxyInstance(loader, new Class<?>[]{listener}, (proxy, method, args) -> {
            payload[0] = args[0].getClass().getName();
            try {
                method.invoke(onUserInfo, args);
            } catch (InvocationTargetException e) {
                if (!(e.getCause() instanceof ClassCastException failure)) throw e.getCause();
                crash[0] = failure;
            }
            return null;
        });
        Class<?> account = loader.loadClass("com.laurencedawson.reddit_sync.singleton.a");
        String username = String.valueOf(account.getMethod("h").invoke(account.getMethod("d").invoke(null)));
        Object gold = goldType.getConstructor(Context.class, listener, errors).newInstance(context, null, null);
        Object info = infoType.getConstructor(Context.class, String.class, listener, errors)
                .newInstance(context, username, observe, null);
        Object duplicate = infoType.getConstructor(Context.class, String.class, listener, errors)
                .newInstance(context, username, null, null);
        Method url = request.getMethod("getUrl");
        check(url.invoke(gold).equals(url.invoke(info)), "Test requests must use the same URL");
        check((boolean) request.getMethod("shouldCache").invoke(info), "Account caching was disabled");

        Method deliver = request.getDeclaredMethod("deliverResponse", Object.class);
        deliver.setAccessible(true);
        var parsedResult = response.getField("result");
        Object deliveryProbe = Proxy.newProxyInstance(loader, new Class<?>[]{delivery}, (proxy, method, args) -> {
            check(method.getName().equals("postResponse"), "Unexpected Volley delivery: " + method.getName());
            deliver.invoke(args[0], parsedResult.get(args[1]));
            return null;
        });
        Object cacheDispatcher = dispatcher.getConstructor(BlockingQueue.class, BlockingQueue.class, cache, delivery)
                .newInstance(new LinkedBlockingQueue<>(), new LinkedBlockingQueue<>(), null, deliveryProbe);
        var waitingRequests = dispatcher.getDeclaredField("mWaitingRequestManager");
        waitingRequests.setAccessible(true);
        Object waiting = waitingRequests.get(cacheDispatcher);
        Method enqueue = waiter.getDeclaredMethod("maybeAddToWaitingRequests", request);
        Method respond = waiter.getDeclaredMethod("onResponseReceived", request, response);
        enqueue.setAccessible(true);
        respond.setAccessible(true);

        Class<?> networkResponse = loader.loadClass("com.android.volley.NetworkResponse");
        Object json = networkResponse.getConstructor(byte[].class).newInstance((Object)
                "{\"data\":{\"is_gold\":true}}".getBytes(StandardCharsets.UTF_8));
        Object goldResponse = goldType.getMethod("parseNetworkResponse", networkResponse).invoke(gold, json);
        Object infoResponse = infoType.getMethod("parseNetworkResponse", networkResponse).invoke(info, json);
        check(Boolean.TRUE.equals(parsedResult.get(goldResponse)), "Gold parser did not return Boolean true");
        check("ua.c".equals(parsedResult.get(infoResponse).getClass().getName()), "Account parser did not return User");

        // Put both requests in flight before either response completes.
        check(!(boolean) enqueue.invoke(waiting, gold), "The first request unexpectedly waited");
        boolean shared = (boolean) enqueue.invoke(waiting, info);
        check((boolean) enqueue.invoke(waiting, duplicate), "Same-parser requests no longer coalesce");
        respond.invoke(waiting, gold, goldResponse);
        if (!shared) {
            check(payload[0] == null, "Gold response reached the account callback");
            deliver.invoke(info, parsedResult.get(infoResponse));
            respond.invoke(waiting, info, infoResponse);
        }
        if (expectCollision) {
            check(shared && crash[0] != null && !finished[0], "Known crash did not reproduce");
            check(crash[0].getStackTrace()[0].getClassName().equals(callback.getName()),
                    "The exception did not come from CheckUserJob");
            return "Shared Volley key: yes\nCheckUserJob received: " + payload[0]
                    + "\nCheckUserJob.onResponse: ClassCastException";
        }
        check(!shared && crash[0] == null && finished[0], "Account callback did not finish safely");
        check("ua.c".equals(payload[0]), "CheckUserJob did not receive User");
        return "Shared Volley key: no\nCheckUserJob received: " + payload[0]
                + " (User)\nCheckUserJob.onResponse: completed";
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
