package org.acreetionos.photos;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import java.io.InputStream;

/** Background upload of one content URI to Immich, with main-thread callbacks. */
public final class Uploader {
    public interface Callback {
        void onDone(String id);
        void onError(String message);
    }

    private Uploader() {}

    public static void upload(final Context ctx, final ImmichClient client, final Uri uri,
                              final long createdMs, final Callback cb) {
        final Handler main = new Handler(Looper.getMainLooper());
        final Context app = ctx.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String name = null;
                    long size = -1;
                    Cursor cur = null;
                    try {
                        cur = app.getContentResolver().query(uri,
                                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null);
                        if (cur != null && cur.moveToFirst()) {
                            int ni = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                            int si = cur.getColumnIndex(OpenableColumns.SIZE);
                            if (ni >= 0 && !cur.isNull(ni)) name = cur.getString(ni);
                            if (si >= 0 && !cur.isNull(si)) size = cur.getLong(si);
                        }
                    } finally {
                        if (cur != null) cur.close();
                    }
                    String mime = app.getContentResolver().getType(uri);
                    if (name == null || name.isEmpty()) {
                        String ext = mime != null && mime.startsWith("video") ? "mp4" : "jpg";
                        name = "acreetion-" + System.currentTimeMillis() + "." + ext;
                    }
                    InputStream in = app.getContentResolver().openInputStream(uri);
                    if (in == null) throw new Exception("Could not open the selected file");
                    final String id = client.uploadAsset(in, size, name, mime, createdMs);
                    main.post(new Runnable() {
                        @Override public void run() { cb.onDone(id); }
                    });
                } catch (final Throwable t) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            cb.onError(t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
                        }
                    });
                }
            }
        }).start();
    }
}
