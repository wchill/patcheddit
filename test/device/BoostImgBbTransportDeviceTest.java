/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.net.URLStreamHandlerFactory;
import java.nio.charset.StandardCharsets;
import java.util.Hashtable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Targets only the uploader's synthetic key; all unrelated framework URLs retain their original handler. */
public final class BoostImgBbTransportDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        ClassLoader loader = context.getClassLoader();
        Class<?> callback = loader.loadClass("app.morphe.extension.boost.upload.ImgBbUploader$Callback");
        Class<?> uploader = loader.loadClass("app.morphe.extension.boost.upload.ImgBbUploader");
        Method upload = uploader.getDeclaredMethod("upload", File.class, String.class, String.class, callback);
        upload.setAccessible(true);
        File own = new File(context.getCacheDir(), "patcheddit-owned-upload.png");
        check(!own.exists(), "Owned upload fixture already exists");
        Bitmap image = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        image.eraseColor(Color.BLUE);
        try (FileOutputStream stream = new FileOutputStream(own)) { image.compress(Bitmap.CompressFormat.PNG, 100, stream); }
        finally { image.recycle(); }
        try {
        URL reference = new URL("https://api.imgbb.com/1/upload");
        Field handlerField = URL.class.getDeclaredField("handler"); handlerField.setAccessible(true);
        URLStreamHandler originalHttps = (URLStreamHandler) handlerField.get(reference);
        Field factoryField = URL.class.getDeclaredField("factory"); factoryField.setAccessible(true);
        Field handlersField = URL.class.getDeclaredField("handlers"); handlersField.setAccessible(true);
        Object lock = URL.class;
        URLStreamHandlerFactory originalFactory = (URLStreamHandlerFactory) factoryField.get(null);
        @SuppressWarnings("unchecked") Hashtable<String, URLStreamHandler> handlers =
                (Hashtable<String, URLStreamHandler>) handlersField.get(null);
        Hashtable<String, URLStreamHandler> originalHandlers;
        int[] mode = {0}, sends = {0}, progress = {-1};
        String[] outcome = {null};
        URLStreamHandler targeted = new URLStreamHandler() {
            @Override protected URLConnection openConnection(URL url) throws java.io.IOException {
                if (!url.getHost().equals("api.imgbb.com") || !"/1/upload".equals(url.getPath())
                        || !"key=fixture-owned-upload-only".equals(url.getQuery())) {
                    return new URL(null, url.toExternalForm(), originalHttps).openConnection();
                }
                return new HttpURLConnection(url) {
                    final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    @Override public java.io.OutputStream getOutputStream() { return bytes; }
                    @Override public int getResponseCode() {
                        check("POST".equals(getRequestMethod()) && getRequestProperty("Content-Type").startsWith("multipart/form-data; boundary="),
                                "Native uploader did not create multipart POST");
                        check(getRequestProperty("Authorization") == null && getRequestProperty("Cookie") == null,
                                "Owned uploader fixture received unrelated credentials");
                        check(bytes.size() > own.length() && bytes.size() < own.length() + 1000, "Multipart body has unexpected size");
                        sends[0]++;
                        return mode[0] == 1 ? 400 : 200;
                    }
                    byte[] response() {
                        return (mode[0] == 0 ? "{\"success\":true,\"data\":{\"url\":\"https://images.patcheddit.fixture/owned.png\"}}"
                                : mode[0] == 1 ? "{\"success\":false,\"error\":{\"message\":\"Synthetic rejection\"}}"
                                : "not-json").getBytes(StandardCharsets.UTF_8);
                    }
                    @Override public java.io.InputStream getInputStream() { return new ByteArrayInputStream(response()); }
                    @Override public java.io.InputStream getErrorStream() { return new ByteArrayInputStream(response()); }
                    @Override public void disconnect() {}
                    @Override public boolean usingProxy() { return false; }
                    @Override public void connect() {}
                };
            }
        };
        synchronized (lock) {
            originalHandlers = new Hashtable<>(handlers);
            check(originalFactory == null, "A framework factory already exists; refusing to replace it");
            URL.setURLStreamHandlerFactory(protocol -> protocol.equals("https") ? targeted : null);
        }
        Activity activity = null;
        try {
            if ("true".equals(args.getString("record"))) {
                activity = PatchedditInstrumentation.instance.startActivitySync(new Intent()
                        .setClassName(context, "com.rubenmayayo.reddit.ui.preferences.v2.SettingsActivityCompat")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                show(activity, "Public fixture: 10-editor-hosting-transport\nProduction uploader; generated blue PNG\nOnly fake-key requests intercepted; no real API key or live upload");
                Thread.sleep(8000);
            }
            for (int test = 0; test < 3; test++) {
                mode[0] = test; outcome[0] = null; progress[0] = -1;
                CountDownLatch done = new CountDownLatch(1);
                Object listener = Proxy.newProxyInstance(loader, new Class<?>[]{callback}, (proxy, method, values) -> {
                    if (method.getName().equals("onProgress")) progress[0] = (Integer) values[0];
                    if (method.getName().equals("onSuccess")) { outcome[0] = (String) values[0]; done.countDown(); }
                    if (method.getName().equals("onFailure")) { outcome[0] = "failure"; done.countDown(); }
                    return null;
                });
                upload.invoke(null, own, "image/png", "fixture-owned-upload-only", listener);
                check(done.await(10, TimeUnit.SECONDS), "Production uploader callback was not delivered on Android");
                check(test == 0 ? "https://images.patcheddit.fixture/owned.png".equals(outcome[0]) && progress[0] == 100
                        : "failure".equals(outcome[0]), "Unexpected production uploader response handling");
                if (activity != null) {
                    show(activity, "Public fixture: 10-editor-hosting-transport\n"
                            + (test == 0 ? "PASS real multipart serialization, synthetic HTTP 200, progress=100 and success callback"
                            : test == 1 ? "PASS synthetic HTTP 400 -> failure callback"
                            : "PASS malformed HTTP 200 body -> failure callback")
                            + "\nNo native preferences/account/token/session replaced");
                    Thread.sleep(2200);
                }
            }
            check(sends[0] == 3, "Uploader did not execute all three owned exchanges");
            Bundle result = new Bundle();
            result.putString("stream", "PASS actual production ImgBB multipart HTTP success/rejection/malformed response and Android main callbacks; no live upload or real API key\n");
            PatchedditInstrumentation.instance.sendStatus(0, result);
        } finally {
            synchronized (lock) { factoryField.set(null, originalFactory); handlers.clear(); handlers.putAll(originalHandlers); }
            check(factoryField.get(null) == originalFactory, "Framework URL factory was not restored");
            if (activity != null) {
                Activity host = activity;
                FutureTask<Void> finish = new FutureTask<>(() -> { host.finish(); return null; });
                PatchedditInstrumentation.instance.runOnMainSync(finish); finish.get();
            }
            java.nio.file.Files.deleteIfExists(own.toPath());
        }
        } finally { java.nio.file.Files.deleteIfExists(own.toPath()); }
    }

    private static void show(Activity activity, String message) throws Exception {
        FutureTask<Void> display = new FutureTask<>(() -> {
            TextView view = new TextView(activity); view.setText(message); view.setTextSize(20);
            view.setTextColor(Color.BLACK); view.setBackgroundColor(Color.WHITE);
            view.setPadding(24, 70, 24, 24); activity.setContentView(view); return null;
        });
        PatchedditInstrumentation.instance.runOnMainSync(display); display.get();
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
