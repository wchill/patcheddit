/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

import java.lang.reflect.Method;
import java.util.List;
import java.util.regex.Pattern;

/** Reads saved crash details only in-process; exports static stack frames/classes, never exception messages. */
public final class BoostNativeCrashFramesDeviceTest {
    public static void run(Context context, Bundle args) throws Exception {
        ClassLoader loader = context.getClassLoader();
        if ("true".equals(args.getString("class-details"))) {
            Class<?> gallery = loader.loadClass("com.rubenmayayo.reddit.ui.activities.GalleryCommentsActivity");
            Bundle details = new Bundle();
            details.putString("stream", "GALLERY_CLASS_DETAILS parent=" + gallery.getSuperclass().getName()
                    + " fields=" + java.util.Arrays.stream(gallery.getDeclaredFields())
                    .map(f -> f.getName() + ":" + f.getType().getName()).toList()
                    + " methods=" + java.util.Arrays.stream(gallery.getDeclaredMethods())
                    .map(Method::toString).toList() + "\n");
            PatchedditInstrumentation.instance.sendStatus(0, details);
        }
        Class<?> fatal = loader.loadClass("app.morphe.extension.shared.debug.FatalCrashLogs");
        Object listing = fatal.getMethod("list", Context.class).invoke(null, context);
        Class<?> entryType = loader.loadClass("app.morphe.extension.shared.debug.FatalCrashLogs$Entry");
        Pattern frame = Pattern.compile("^\\s*at [A-Za-z0-9_.$]+\\([^()\\r\\n]*\\)\\s*$");
        Pattern type = Pattern.compile("^(?:Caused by: )?((?:java|android|com|net)\\.[A-Za-z0-9_.$]+)(?::.*)?$");
        int reports = 0;
        long start = new java.io.File(context.getNoBackupFilesDir(), "patcheddit-device-pre-upgrade.json").lastModified();
        for (Object entry : (List<?>) listing.getClass().getField("entries").get(listing)) {
            Uri uri = (Uri) entryType.getField("uri").get(entry);
            long modified = 0;
            if ("file".equals(uri.getScheme())) modified = new java.io.File(uri.getPath()).lastModified();
            else try (var cursor = context.getContentResolver().query(uri,
                    new String[]{android.provider.MediaStore.MediaColumns.DATE_MODIFIED}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) modified = cursor.getLong(0) * 1000;
            }
            if (start > 0 && modified < start) continue;
            Object preview = fatal.getMethod("preview", Context.class, Uri.class, int.class)
                    .invoke(null, context, uri, 262144);
            String text = (String) preview.getClass().getField("text").get(preview);
            if (!"all".equals(args.getString("match")) && !text.contains("ui.activities.Gallery")
                    && !text.contains("BoostGalleryLifecycleDeviceTest")) continue;
            StringBuilder output = new StringBuilder("STATIC_NATIVE_GALLERY_CRASH\n");
            for (String line : text.split("\\r?\\n")) {
                var cast = Pattern.compile("([A-Za-z0-9_.$]+) cannot be cast to ([A-Za-z0-9_.$]+)").matcher(line);
                if (cast.find()) output.append("cast=").append(cast.group(1)).append("->").append(cast.group(2)).append('\n');
                var match = type.matcher(line.strip());
                if (match.matches()) output.append("exception=").append(match.group(1)).append('\n');
                else if (frame.matcher(line).matches()) output.append(line.strip()).append('\n');
            }
            Bundle status = new Bundle(); status.putString("stream", output.toString());
            PatchedditInstrumentation.instance.sendStatus(0, status); reports++;
        }
        Bundle status = new Bundle(); status.putString("stream", "Gallery technical reports inspected=" + reports + "\n");
        PatchedditInstrumentation.instance.sendStatus(0, status);
    }
}
