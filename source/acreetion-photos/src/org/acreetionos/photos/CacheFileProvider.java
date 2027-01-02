package org.acreetionos.photos;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;

/** Minimal read-only provider for files Photos downloaded into its cache to share. */
public final class CacheFileProvider extends ContentProvider {
    public static final String AUTHORITY = "org.acreetionos.photos.files";

    public static File sharedDir(Context c) {
        File d = new File(c.getCacheDir(), "shared");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static Uri uriFor(Context c, File file) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
                .appendPath("shared").appendPath(file.getName()).build();
    }

    private File resolve(Uri uri) {
        if (getContext() == null) return null;
        File base = sharedDir(getContext());
        if (uri.getPathSegments() == null || uri.getPathSegments().size() < 2
                || !"shared".equals(uri.getPathSegments().get(0))) return null;
        String name = uri.getPathSegments().get(1);
        if (name.contains("/") || name.contains("..")) return null;
        return new File(base, name);
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
        File f = resolve(uri);
        if (f == null || !f.isFile()) throw new java.io.FileNotFoundException(String.valueOf(uri));
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name != null) {
            int dot = name.lastIndexOf('.');
            if (dot >= 0) {
                String ext = name.substring(dot + 1).toLowerCase(java.util.Locale.US);
                String mime = java.net.URLConnection.guessContentTypeFromName("file." + ext);
                if (mime != null) return mime;
            }
        }
        return "application/octet-stream";
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File f = resolve(uri);
        if (f == null || !f.isFile()) return null;
        if (projection == null) projection = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        String[] cols = new String[projection.length];
        Object[] vals = new Object[projection.length];
        for (int i = 0; i < projection.length; i++) {
            String col = projection[i];
            if (OpenableColumns.DISPLAY_NAME.equals(col)) {
                cols[i] = OpenableColumns.DISPLAY_NAME;
                vals[i] = f.getName();
            } else if (OpenableColumns.SIZE.equals(col)) {
                cols[i] = OpenableColumns.SIZE;
                vals[i] = f.length();
            } else {
                cols[i] = col;
                vals[i] = null;
            }
        }
        MatrixCursor cursor = new MatrixCursor(cols, 1);
        cursor.addRow(vals);
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
}
