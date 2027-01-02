package org.acreetionos.photos;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads the phone's own photo/video library through MediaStore. No network, no cloud. */
public final class MediaStoreLoader {
    public static final class AlbumInfo {
        public String name;
        public final List<PhotoItem> items = new ArrayList<PhotoItem>();
    }

    private MediaStoreLoader() {}

    public static boolean hasAnyPermission(Context c) {
        if (Build.VERSION.SDK_INT >= 33) {
            return c.checkSelfPermission("android.permission.READ_MEDIA_IMAGES") == 0
                    || c.checkSelfPermission("android.permission.READ_MEDIA_VIDEO") == 0
                    || (Build.VERSION.SDK_INT >= 34
                    && c.checkSelfPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == 0);
        }
        return c.checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE") == 0;
    }

    public static boolean isPartial(Context c) {
        if (Build.VERSION.SDK_INT < 34) return false;
        boolean full = c.checkSelfPermission("android.permission.READ_MEDIA_IMAGES") == 0
                || c.checkSelfPermission("android.permission.READ_MEDIA_VIDEO") == 0;
        return !full && c.checkSelfPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == 0;
    }

    public static String[] permissions() {
        if (Build.VERSION.SDK_INT >= 34) {
            return new String[]{
                    "android.permission.READ_MEDIA_IMAGES",
                    "android.permission.READ_MEDIA_VIDEO",
                    "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
            };
        }
        if (Build.VERSION.SDK_INT == 33) {
            return new String[]{
                    "android.permission.READ_MEDIA_IMAGES",
                    "android.permission.READ_MEDIA_VIDEO"
            };
        }
        return new String[]{"android.permission.READ_EXTERNAL_STORAGE"};
    }

    public static List<PhotoItem> load(Context c) {
        List<PhotoItem> out = new ArrayList<PhotoItem>();
        String[] cols = {"_id", "media_type", "_display_name", "bucket_display_name",
                "mime_type", "date_modified", "date_added", "duration", "width", "height"};
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(
                    MediaStore.Files.getContentUri("external"),
                    cols,
                    "media_type IN (?,?)",
                    new String[]{String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE),
                            String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO)},
                    "date_modified DESC");
        } catch (Throwable t) {
            try {
                cur = c.getContentResolver().query(
                        MediaStore.Files.getContentUri("external"),
                        new String[]{"_id", "media_type", "_display_name", "bucket_display_name",
                                "mime_type", "date_modified", "date_added"},
                        "media_type IN (?,?)",
                        new String[]{String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE),
                                String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO)},
                        "date_modified DESC");
            } catch (Throwable ignored) {}
        }
        if (cur == null) return out;
        try {
            int cId = cur.getColumnIndex("_id");
            int cType = cur.getColumnIndex("media_type");
            int cName = cur.getColumnIndex("_display_name");
            int cBucket = cur.getColumnIndex("bucket_display_name");
            int cMime = cur.getColumnIndex("mime_type");
            int cMod = cur.getColumnIndex("date_modified");
            int cAdded = cur.getColumnIndex("date_added");
            int cDur = cur.getColumnIndex("duration");
            int cW = cur.getColumnIndex("width");
            int cH = cur.getColumnIndex("height");
            while (cur.moveToNext()) {
                PhotoItem it = new PhotoItem();
                it.local = true;
                it.mediaId = cur.getLong(cId);
                it.key = "local:" + it.mediaId;
                it.video = cur.getInt(cType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO;
                it.name = cName >= 0 && !cur.isNull(cName) ? cur.getString(cName) : "";
                it.bucket = cBucket >= 0 && !cur.isNull(cBucket) ? cur.getString(cBucket) : "Camera";
                it.mime = cMime >= 0 && !cur.isNull(cMime) ? cur.getString(cMime)
                        : (it.video ? "video/*" : "image/*");
                long sec = 0;
                if (cMod >= 0 && !cur.isNull(cMod)) sec = cur.getLong(cMod);
                if (sec == 0 && cAdded >= 0 && !cur.isNull(cAdded)) sec = cur.getLong(cAdded);
                it.dateMs = sec > 100000000000L ? sec : sec * 1000L;
                if (cDur >= 0 && !cur.isNull(cDur)) it.durationMs = cur.getLong(cDur);
                if (cW >= 0 && !cur.isNull(cW)) it.width = cur.getInt(cW);
                if (cH >= 0 && !cur.isNull(cH)) it.height = cur.getInt(cH);
                Uri base = it.video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                it.localUri = ContentUris.withAppendedId(base, it.mediaId);
                out.add(it);
            }
        } finally {
            cur.close();
        }
        Collections.sort(out, new Comparator<PhotoItem>() {
            @Override public int compare(PhotoItem a, PhotoItem b) {
                return Long.compare(b.dateMs, a.dateMs);
            }
        });
        return out;
    }

    public static List<AlbumInfo> albums(Context c) {
        return albumsFrom(load(c));
    }

    public static List<AlbumInfo> albumsFrom(List<PhotoItem> items) {
        Map<String, AlbumInfo> byName = new LinkedHashMap<String, AlbumInfo>();
        for (PhotoItem it : items) {
            String name = Ui.empty(it.bucket) ? "Other" : it.bucket;
            AlbumInfo a = byName.get(name);
            if (a == null) {
                a = new AlbumInfo();
                a.name = name;
                byName.put(name, a);
            }
            a.items.add(it);
        }
        List<AlbumInfo> out = new ArrayList<AlbumInfo>(byName.values());
        Collections.sort(out, new Comparator<AlbumInfo>() {
            @Override public int compare(AlbumInfo a, AlbumInfo b) {
                if (a.items.isEmpty() || b.items.isEmpty()) return 0;
                return Long.compare(b.items.get(0).dateMs, a.items.get(0).dateMs);
            }
        });
        return out;
    }
}
