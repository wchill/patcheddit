/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.util.AttributeSet;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Real native Reddit uploader single/gallery callbacks; every asset POST is rejected in-process. */
public final class BoostNativeUploadHandoffDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        List<File> owned = new ArrayList<>();
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "47-native-upload-handoff")) {
            scope.preferences.edit().putBoolean("morphe_patch_use_reddit_for_image_uploads", true)
                    .putBoolean("morphe_patch_configure_editor_image_hosting", true)
                    .putBoolean("morphe_patch_log_exceptions", false)
                    .putBoolean("morphe_patch_preview_images_in_the_editor", false)
                    .putString("morphe_boost_external_image_host", "imgbb").commit();
            AtomicInteger assets = new AtomicInteger();
            scope.installReadOnlyRoutes(request -> {
                String path = java.net.URI.create(scope.url(request)).getPath();
                if (path.startsWith("/api/media/asset")) {
                    assets.incrementAndGet();
                    return scope.response(request, 400, "{\"error\":400,\"message\":\"Owned fixture rejects asset registration\"}");
                }
                String method = (String) scope.loader.loadClass("okhttp3.Request").getMethod("method").invoke(request);
                if (!method.equals("GET") && !method.equals("HEAD") && !path.equals("/api/v1/access_token"))
                    throw new java.io.IOException("Owned upload fixture forbids every other server write");
                return null;
            });
            Activity host = scope.publicHost("Actual native Reddit upload routing/callbacks\nGenerated2MiB files only; asset POSTs rejected locally; no post/gallery submitted");
            Object[] formatting = {null};
            EditText editor = BoostNativeUiSupport.onMain(() -> {
                LinearLayout page = new LinearLayout(host); page.setOrientation(LinearLayout.VERTICAL);
                page.setPadding(24, 90, 24, 24); page.setBackgroundColor(Color.rgb(18, 19, 23));
                TextView title = new TextView(host); title.setTextColor(Color.WHITE);
                title.setText("Owned native FormattingBar editor · native upload single/gallery handoff\nNo live upload/submission");
                page.addView(title);
                EditText draft = new EditText(host); draft.setText("Owned unsent upload fixture");
                draft.setTextColor(Color.WHITE); draft.setShowSoftInputOnFocus(false); page.addView(draft);
                Object bar = scope.loader.loadClass("com.rubenmayayo.reddit.ui.customviews.FormattingBar")
                        .getConstructor(Context.class, AttributeSet.class).newInstance(host, null);
                formatting[0] = bar;
                page.addView((android.view.View) bar);
                bar.getClass().getMethod("setEditText", EditText.class).invoke(bar, draft);
                host.setContentView(page); return draft;
            });
            scope.recordingReady();
            BoostNativeUiSupport.onMain(() -> {
                formatting[0].getClass().getMethod("formatImage", android.view.View.class)
                        .invoke(formatting[0], formatting[0]);
                return null;
            });
            BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
                Object dialog = BoostNativeUiSupport.field(formatting[0].getClass(), "A").get(formatting[0]);
                return dialog instanceof android.app.Dialog && ((android.app.Dialog) dialog).isShowing();
            }), "Actual native image-source picker did not open", 8000);
            if (scope.record) Thread.sleep(2000);
            BoostNativeUiSupport.onMain(() -> {
                ((android.app.Dialog) BoostNativeUiSupport.field(formatting[0].getClass(), "A").get(formatting[0])).cancel();
                return null;
            });
            BoostNativeUiSupport.check(assets.get() == 0 && BoostNativeUiSupport.onMain(() ->
                            editor.getText().toString().equals("Owned unsent upload fixture") && editor.isEnabled()),
                    "Cancelling actual native image-source picker changed draft or started an upload");
            scope.event("actual-native-image-source-picker-cancelled-editor-preserved-zero-asset-posts");
            for (String provider : new String[]{"imgur_free", "imgbb"}) {
                scope.preferences.edit().putString("morphe_boost_external_image_host", provider).commit();
                BoostNativeUiSupport.check(provider.equals(scope.loader.loadClass("we2").getMethod("c", String.class)
                                .invoke(null, "uploader_format")),
                        "Actual native attachment getter did not follow provider switch");
                for (String key : new String[]{"uploader_submit", "uploader_submit_multiple"})
                    BoostNativeUiSupport.check("reddit".equals(scope.loader.loadClass("we2")
                                    .getMethod("c", String.class).invoke(null, key)),
                            "Switching attachment provider changed native post/gallery provider");
            }
            scope.event("actual-native-attachment-provider-switches-keep-post-gallery-reddit");
            Class<?> upload = scope.loader.loadClass("com.rubenmayayo.reddit.models.imgur.Upload");
            List<Object> files = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                File file = new File(context.getCacheDir(), "patcheddit-native-upload-" + java.util.UUID.randomUUID() + ".png");
                owned.add(file);
                Bitmap image = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888); image.eraseColor(i == 0 ? Color.RED : Color.BLUE);
                try (var output = new FileOutputStream(file)) { image.compress(Bitmap.CompressFormat.PNG, 100, output); }
                image.recycle();
                try (var bytes = new RandomAccessFile(file, "rw")) { bytes.setLength(2 * 1024 * 1024L); }
                Object item = upload.getConstructor().newInstance();
                BoostNativeUiSupport.field(upload, "image").set(item, file);
                BoostNativeUiSupport.field(upload, "title").set(item, "Owned caption " + i);
                BoostNativeUiSupport.field(upload, "url").set(item, "https://example.com/owned-" + i);
                files.add(item);
            }
            Class<?> progress = scope.loader.loadClass("aa2$b"), listener = scope.loader.loadClass("as1");
            Object meter = Proxy.newProxyInstance(scope.loader, new Class<?>[]{progress}, (proxy, method, values) -> null);
            for (boolean gallery : new boolean[]{false, true}) {
                String key = gallery ? "uploader_submit_multiple" : "uploader_submit";
                String provider = (String) scope.loader.loadClass("we2").getMethod("c", String.class).invoke(null, key);
                BoostNativeUiSupport.check(provider.equals("reddit"), "Remote provider overrode native Reddit handoff");
                Object engine = scope.loader.loadClass("hz").getMethod("g", String.class).invoke(null, provider);
                BoostNativeUiSupport.check(engine.getClass().getName().endsWith(".RedditUploader"),
                        "Actual native factory did not return RedditUploader");
                AtomicInteger failures = new AtomicInteger(), successes = new AtomicInteger();
                java.util.concurrent.atomic.AtomicReference<String> prototypeProblem = new java.util.concurrent.atomic.AtomicReference<>("");
                CountDownLatch done = new CountDownLatch(1);
                Object callback = Proxy.newProxyInstance(scope.loader, new Class<?>[]{listener}, (proxy, method, values) -> {
                    if (method.getName().equals("d")) {
                        if (values.length != 2 || !(values[0] instanceof Exception)
                                || values[1] != null && !(values[1] instanceof String))
                            prototypeProblem.set("Actual native failure did not use Exception,nullable-String prototype");
                        failures.incrementAndGet(); done.countDown();
                    } else if (method.getName().equals("b") || method.getName().equals("c") || method.getName().equals("e")) {
                        successes.incrementAndGet(); done.countDown();
                    }
                    return null;
                });
                int before = assets.get();
                BoostNativeUiSupport.onMain(() -> {
                    if (gallery) engine.getClass().getMethod("a", List.class, progress, listener).invoke(engine, files, meter, callback);
                    else engine.getClass().getMethod("c", upload, progress, listener).invoke(engine, files.get(0), meter, callback);
                    return null;
                });
                BoostNativeUiSupport.check(done.await(15, TimeUnit.SECONDS) && failures.get() == 1
                                && successes.get() == 0 && assets.get() == before + 1 && prototypeProblem.get().isEmpty(),
                        "Native single/gallery error did not stop exactly at the locally rejected asset POST");
                BoostNativeUiSupport.check(BoostNativeUiSupport.onMain(() -> editor.getText().toString()
                                .equals("Owned unsent upload fixture") && editor.isEnabled()),
                        "Native upload error changed/discarded the owned editor");
                scope.event("actual-native-" + (gallery ? "gallery" : "single")
                        + "-2MiB-handoff-asset-post-rejected-failure-Exception-String-editor-preserved");
                if (scope.record) Thread.sleep(2000);
            }
            CountDownLatch delivered = new CountDownLatch(1);
            AtomicInteger count = new AtomicInteger(), failures = new AtomicInteger();
            for (int i = 0; i < files.size(); i++) BoostNativeUiSupport.field(upload, "redditAssetId")
                    .set(files.get(i), "owned_fixture_asset_" + i);
            Object callback = Proxy.newProxyInstance(scope.loader, new Class<?>[]{listener}, (proxy, method, values) -> {
                if (method.getName().equals("e")) { count.set(((List<?>) values[0]).size()); delivered.countDown(); }
                if (method.getName().equals("d")) { failures.incrementAndGet(); delivered.countDown(); }
                return null;
            });
            Object nativeGallery = scope.loader.loadClass("hz").getMethod("g", String.class).invoke(null, "reddit");
            int beforeCached = assets.get();
            BoostNativeUiSupport.onMain(() -> {
                nativeGallery.getClass().getMethod("a", List.class, progress, listener).invoke(nativeGallery, files, meter, callback);
                return null;
            });
            BoostNativeUiSupport.check(delivered.await(10, TimeUnit.SECONDS) && count.get() == 2
                            && failures.get() == 0 && assets.get() == beforeCached,
                    "Actual native cached gallery handoff did not preserve both owned asset IDs without network");
            BoostNativeUiSupport.check("imgbb".equals(scope.loader.loadClass(
                            "app.morphe.extension.boost.upload.ExternalImageUploadSettings").getMethod("getEditorProvider").invoke(null)),
                    "Native post/gallery policy overwrote the independent attachment provider");
            BoostNativeUiSupport.check("imgbb".equals(scope.loader.loadClass("we2").getMethod("c", String.class)
                            .invoke(null, "uploader_format")),
                    "Actual native attachment getter was changed by post/gallery routing");
            scope.event("actual-native-two-item-cached-gallery-handoff-no-network-attachment-provider-independent");
            if (scope.record) Thread.sleep(2200);
        } finally { for (File file : owned) if (file.exists() && !file.delete()) throw new AssertionError("Owned upload fixture file not removed"); }
    }
}
