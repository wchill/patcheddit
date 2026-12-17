/*
 * Copyright 2026 brealorg.
 * Adapted from https://github.com/brealorg/breal-morphe-patches (82d70f7).
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.boost.gifsearch;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.widget.EditText;

import app.morphe.extension.boost.media.MediaNativeBindings;

public final class GifUrlInsertion {
    private static final String LOG_TAG = "MorpheGifInsertion";

    private GifUrlInsertion() {
    }

    public static void handleImageMenuOption(Object formattingBar, Object menuOption) {
        if (!(formattingBar instanceof View)) return;
        Context context = ((View) formattingBar).getContext();
        int id = readMenuOptionId(menuOption);

        if (id != 0 && id == resourceId(context, "format_link")) {
            open(formattingBar);
            return;
        }

        if (id != 0 && id == resourceId(context, "attach_camera")) {
            callOriginalImageListener(formattingBar, true);
            return;
        }

        if (id != 0 && id == resourceId(context, "attach_gallery")) {
            callOriginalImageListener(formattingBar, false);
        }
    }

    private static int resourceId(Context context, String name) {
        return context.getResources().getIdentifier(name, "id", context.getPackageName());
    }

    private static int readMenuOptionId(Object menuOption) {
        try {
            return MediaNativeBindings.imageMenuOptionId(menuOption);
        } catch (Throwable throwable) {
            Log.w(LOG_TAG, "Unable to read image menu option", throwable);
            return -1;
        }
    }

    private static void callOriginalImageListener(Object formattingBar, boolean camera) {
        try {
            if (camera) {
                MediaNativeBindings.attachCamera(formattingBar);
            } else {
                MediaNativeBindings.attachGallery(formattingBar);
            }
        } catch (Throwable throwable) {
            Log.w(LOG_TAG, "Unable to attach image", throwable);
        }
    }

    public static void open(Object formattingBar) {
        if (!(formattingBar instanceof View)) {
            return;
        }

        Context context = ((View) formattingBar).getContext();
        if (context == null) {
            return;
        }

        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://media.giphy.com/media/.../giphy.gif");

        new AlertDialog.Builder(context)
                .setTitle("Insert GIF URL")
                .setView(input)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    String url = input.getText() == null ? "" : input.getText().toString().trim();
                    if (!url.isEmpty()) {
                        insertRawUrl(formattingBar, url);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void insertRawUrl(Object formattingBar, String url) {
        try {
            MediaNativeBindings.insertRawUrl(formattingBar, url);
        } catch (Throwable throwable) {
            Log.w(LOG_TAG, "Unable to insert GIF URL", throwable);
        }
    }
}
