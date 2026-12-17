/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.util.AttributeSet;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.concurrent.atomic.AtomicReference;

/** Real system-IME commitContent IPC into an actual native FormattingBar-bound editor. */
public final class BoostKeyboardEditorUiDeviceTest {
    private static final String KEY = "morphe_patch_support_keyboard_gif_insertion";
    private static final String URL = "https://media.giphy.com/media/PatchedditFixture/keyboard/giphy.gif";
    private static final Uri GIF = Uri.parse("content://app.patcheddit.fixture.content/owned.gif");

    public static void run(Context context, Bundle args) throws Exception {
        try (BoostNativeUiSupport scope = new BoostNativeUiSupport(context, args, "44-native-ime-editor")) {
            BoostInlineMediaDeviceTest.installTransport(context);
            scope.preferences.edit().putBoolean(KEY, true)
                    .putBoolean("morphe_patch_preview_images_in_the_editor", true).commit();
            Object providerBefore = scope.preferences.getAll().get("morphe_boost_external_image_host");
            Activity host = scope.publicHost("Actual native editor and dictionary-free system IME");
            AtomicReference<EditText> editor = new AtomicReference<>();
            int stableId = View.generateViewId();
            BoostNativeUiSupport.onMain(() -> { editor.set(editor(scope, host, stableId)); return null; });
            Application app = (Application) context.getApplicationContext();
            Application.ActivityLifecycleCallbacks recreate = new Application.ActivityLifecycleCallbacks() {
                public void onActivityCreated(Activity a, Bundle b) {}
                @Override public void onActivityPostCreated(Activity a, Bundle b) {
                    if (!a.getClass().getName().endsWith(".SettingsActivityCompat")) return;
                    try { editor.set(editor(scope, a, stableId)); }
                    catch (Exception failure) { throw new RuntimeException("Owned editor recreation failed", failure); }
                }
                public void onActivityStarted(Activity a) {}
                public void onActivityResumed(Activity a) {}
                public void onActivityPaused(Activity a) {}
                public void onActivityStopped(Activity a) {}
                public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                public void onActivityDestroyed(Activity a) {}
            };
            app.registerActivityLifecycleCallbacks(recreate);
            try {
                show(editor.get());
                scope.recordingReady();
                BoostNativeUiSupport.onMain(() -> {
                    editor.get().setText("left right");
                    editor.get().setSelection(5);
                    return null;
                });
                BoostSearchInteractionDeviceTest.keyboard("GIF");
                BoostNativeUiSupport.await(() -> text(editor).contains(URL), "Actual system IME GIF did not reach native editor", 8000);
                BoostNativeUiSupport.check(text(editor).startsWith("left ") && text(editor).endsWith("right"),
                        "Actual IME insertion lost cursor-surrounding draft text");
                scope.event("actual-system-ime-commitContent-native-formattingbar-cursor-insertion");
                if (scope.record) Thread.sleep(2000);
                BoostSearchInteractionDeviceTest.keyboard("GIF");
                BoostNativeUiSupport.await(() -> count(text(editor), URL) == 2,
                        "Repeated actual IME content duplicated or lost the insertion", 8000);
                String beforeBad = text(editor);
                BoostSearchInteractionDeviceTest.keyboard("Bad");
                BoostSearchInteractionDeviceTest.keyboard("MIME");
                Thread.sleep(300);
                BoostNativeUiSupport.check(beforeBad.equals(text(editor)), "Unsupported actual IME content changed draft");
                scope.event("actual-ime-repeat-and-no-public-url-preserve-draft");
                BoostSearchInteractionDeviceTest.keyboard("Revoke");
                BoostNativeUiSupport.await(() -> !permitted(context), "Fixture URI permission was not revoked", 8000);
                BoostSearchInteractionDeviceTest.keyboard("Grant");
                BoostNativeUiSupport.await(() -> permitted(context), "Fixture URI permission was not granted", 8000);
                try (var input = context.getContentResolver().openInputStream(GIF)) {
                    BoostNativeUiSupport.check(input != null && input.read() == 'G' && input.read() == 'I' && input.read() == 'F',
                            "Granted provider did not return the owned GIF bytes");
                }
                BoostSearchInteractionDeviceTest.keyboard("Revoke");
                BoostNativeUiSupport.await(() -> !permitted(context), "Fixture URI read permission survived revoke", 8000);
                scope.event("actual-grant-readable-owned-gif-and-revoke-without-user-files");
                String previewMarker = "PatchedditSyntheticGif-" + java.util.UUID.randomUUID().toString().replace("-", "");
                BoostNativeUiSupport.onMain(() -> {
                    editor.get().append("\nhttps://i.imgur.com/" + previewMarker + ".gif");
                    editor.get().setSelection(editor.get().length());
                    return null;
                });
                BoostNativeUiSupport.await(() -> previewLoaded(scope.activity(".SettingsActivityCompat")),
                        "Actual native FormattingBar editor GIF preview did not decode", 10000);
                BoostNativeUiSupport.check(BoostInlineMediaDeviceTest.requestedOwnedMarker(previewMarker),
                        "Editor GIF preview did not traverse its owned transport (possibly an unrelated cached error image)");
                String beforeRotation = text(editor);
                BoostNativeUiSupport.onMain(() -> { host.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE); return null; });
                try {
                    BoostNativeUiSupport.await(() -> {
                        Activity current = scope.activity(".SettingsActivityCompat");
                        return current != null && BoostNativeUiSupport.onMain(() -> current.getWindow().getDecorView().getWidth()
                                > current.getWindow().getDecorView().getHeight()) && beforeRotation.equals(text(editor));
                    }, "Actual editor draft did not survive native host rotation", 12000);
                } catch (AssertionError failure) {
                    Activity current = scope.activity(".SettingsActivityCompat");
                    scope.event("ime-rotation-technical-state " + BoostNativeUiSupport.onMain(() ->
                            "requested=" + current.getRequestedOrientation() + " config="
                                    + current.getResources().getConfiguration().orientation
                                    + " width=" + current.getWindow().getDecorView().getWidth()
                                    + " height=" + current.getWindow().getDecorView().getHeight()
                                    + " editor-attached=" + editor.get().isAttachedToWindow()
                                    + " draft-retained=" + beforeRotation.equals(editor.get().getText().toString())));
                    throw failure;
                }
                Activity landscape = scope.activity(".SettingsActivityCompat");
                show(editor.get());
                BoostSearchInteractionDeviceTest.keyboard("GIF");
                BoostNativeUiSupport.await(() -> count(text(editor), URL) == 3,
                        "IME content did not resume after native editor rotation", 8000);
                scope.event("actual-ime-native-editor-view-state-rotation-and-repeated-content");
                BoostSearchInteractionDeviceTest.keyboard("Hide");
                BoostNativeUiSupport.await(() -> previewLoaded(scope.activity(".SettingsActivityCompat")),
                        "Actual native editor GIF preview did not survive host rotation", 10000);
                BoostNativeUiSupport.check(java.util.Objects.equals(providerBefore,
                                scope.preferences.getAll().get("morphe_boost_external_image_host")),
                        "Editor preview/rotation changed attachment hosting provider");
                scope.event("actual-native-editor-gif-preview-rotation-provider-unchanged");
                if (scope.record) Thread.sleep(1800);
                scope.preferences.edit().putBoolean(KEY, false).commit();
                BoostNativeUiSupport.onMain(() -> {
                    editor.set(editor(scope, landscape, View.generateViewId()));
                    editor.get().setText("Disabled fixture draft");
                    editor.get().setSelection(editor.get().length());
                    return null;
                });
                show(editor.get());
                String disabled = text(editor);
                BoostSearchInteractionDeviceTest.keyboard("GIF");
                Thread.sleep(350);
                BoostNativeUiSupport.check(disabled.equals(text(editor)), "Disabled native keyboard patch inserted a GIF");
                scope.event("actual-disabled-formattingbar-binding-rejects-ime-content");
                if (scope.record) Thread.sleep(1800);
            } finally { app.unregisterActivityLifecycleCallbacks(recreate); }
        }
    }

    private static boolean previewLoaded(Activity host) throws Exception {
        return host != null && BoostNativeUiSupport.onMain(() -> {
            View preview = host.getWindow().getDecorView().findViewWithTag("morphe_boost_editor_image_preview_issue66_v1");
            return preview != null && preview.isShown() && hasDrawable(preview);
        });
    }

    private static boolean hasDrawable(View view) {
        if (view instanceof android.widget.ImageView) {
            android.graphics.drawable.Drawable drawable = ((android.widget.ImageView) view).getDrawable();
            if (drawable instanceof android.graphics.drawable.BitmapDrawable
                    || drawable instanceof android.graphics.drawable.Animatable) return true;
        }
        if (view instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) view).getChildCount(); i++)
            if (hasDrawable(((android.view.ViewGroup) view).getChildAt(i))) return true;
        return false;
    }

    private static EditText editor(BoostNativeUiSupport scope, Activity host, int id) throws Exception {
        LinearLayout root = new LinearLayout(host); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 80, 20, 20); root.setBackgroundColor(android.graphics.Color.rgb(18, 19, 23));
        TextView title = new TextView(host);
        title.setText("Public fixture · actual native editor\nReal keyboard GIF IPC · repeat · unsupported · URI grant/revoke · rotation · off");
        title.setTextColor(android.graphics.Color.WHITE);
        root.addView(title);
        EditText edit = new EditText(host); edit.setId(id); edit.setMinLines(3);
        edit.setTextColor(android.graphics.Color.WHITE); edit.setHintTextColor(android.graphics.Color.LTGRAY);
        edit.setSaveEnabled(true); edit.setSingleLine(false);
        root.addView(edit, new LinearLayout.LayoutParams(-1, -2));
        Object bar = scope.loader.loadClass("com.rubenmayayo.reddit.ui.customviews.FormattingBar")
                .getConstructor(Context.class, AttributeSet.class).newInstance(host, null);
        root.addView((View) bar);
        bar.getClass().getMethod("setEditText", EditText.class).invoke(bar, edit);
        host.setContentView(root);
        return edit;
    }
    private static void show(EditText editor) throws Exception {
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(editor::hasWindowFocus),
                "Owned native editor did not receive window focus", 10000);
        BoostNativeUiSupport.onMain(() -> {
            editor.requestFocus();
            return null;
        });
        Thread.sleep(350);
        BoostNativeUiSupport.await(() -> BoostNativeUiSupport.onMain(() -> {
            ((InputMethodManager) editor.getContext().getSystemService(Context.INPUT_METHOD_SERVICE))
                    .showSoftInput(editor, InputMethodManager.SHOW_FORCED);
            return editor.getRootWindowInsets() != null
                    && editor.getRootWindowInsets().isVisible(android.view.WindowInsets.Type.ime());
        }), "Owned native editor IME did not become visible", 10000);
    }
    private static String text(AtomicReference<EditText> editor) throws Exception {
        return BoostNativeUiSupport.onMain(() -> editor.get().getText().toString());
    }
    private static boolean permitted(Context context) {
        return context.checkUriPermission(GIF, Process.myPid(), Process.myUid(),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }
    private static int count(String text, String value) { return (text.length() - text.replace(value, "").length()) / value.length(); }
}
