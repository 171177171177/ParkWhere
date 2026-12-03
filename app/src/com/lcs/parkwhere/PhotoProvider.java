package com.lcs.parkwhere;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Minimal, write-nothing ContentProvider used only to hand the system camera a
 * content:// URI for the parking-spot photo.
 *
 * Android 7 forbids file:// URIs across apps and AndroidX's FileProvider is not part
 * of the framework, so this class provides exactly the two things ACTION_IMAGE_CAPTURE
 * needs: an authority, and openFile() restricted to one directory.
 */
public class PhotoProvider extends ContentProvider {

    public static final String AUTHORITY = "com.lcs.parkwhere.files";
    public static final String DIR = "photos";

    public static File photoFile(Context c, String spotId) {
        File dir = new File(c.getFilesDir(), DIR);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return new File(dir, spotId + ".jpg");
    }

    public static Uri uriFor(Context c, String spotId) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(DIR)
                .appendPath(spotId + ".jpg")
                .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        Context c = getContext();
        if (c == null) {
            throw new FileNotFoundException("no context");
        }
        if (mode == null || !("r".equals(mode) || "w".equals(mode) || "wt".equals(mode)
                || "rw".equals(mode) || "rwt".equals(mode))) {
            throw new FileNotFoundException("bad mode");
        }
        // Only ever serve <files>/photos/<name>.jpg — nothing outside that directory.
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains("..")) {
            throw new FileNotFoundException("bad name");
        }
        File dir = new File(c.getFilesDir(), DIR);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        File f = new File(dir, name);
        int flags = "r".equals(mode)
                ? ParcelFileDescriptor.MODE_READ_ONLY
                : ParcelFileDescriptor.parseMode(mode) | ParcelFileDescriptor.MODE_CREATE;
        return ParcelFileDescriptor.open(f, flags);
    }

    @Override
    public String getType(Uri uri) {
        return "image/jpeg";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        String name = uri.getLastPathSegment();
        if (name == null) {
            return null;
        }
        Context c = getContext();
        if (c == null) {
            return null;
        }
        File f = new File(new File(c.getFilesDir(), DIR), name);
        if (!f.exists()) {
            return null;
        }
        String[] cols = projection != null ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cur = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) {
                row[i] = name;
            } else if (OpenableColumns.SIZE.equals(cols[i])) {
                row[i] = f.length();
            } else {
                row[i] = null;
            }
        }
        cur.addRow(row);
        return cur;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read/write via openFile only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
