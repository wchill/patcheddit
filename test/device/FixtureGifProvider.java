/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */
package app.patcheddit.fixture;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;

/** Grantable fixture-only GIF; no user files or external storage paths are served. */
public final class FixtureGifProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return "image/gif"; }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"/owned.gif".equals(uri.getPath()) || !"r".equals(mode)) throw new FileNotFoundException("Not a fixture GIF");
        try {
            File file = new File(getContext().getCacheDir(), "owned-ime.gif");
            try (var input = getContext().getAssets().open("inline-animation.gif");
                 var output = new FileOutputStream(file)) { input.transferTo(output); }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (Exception failure) { throw new FileNotFoundException("Fixture GIF unavailable"); }
    }
}
