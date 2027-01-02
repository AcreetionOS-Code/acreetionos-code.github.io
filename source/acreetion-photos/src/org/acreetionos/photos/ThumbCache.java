package org.acreetionos.photos;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small asynchronous thumbnail loader with an in-memory LRU cache. */
public final class ThumbCache {
    public interface Loader {
        Bitmap load() throws Exception;
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> CACHE;

    static {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024L);
        CACHE = new LruCache<String, Bitmap>(Math.max(4096, maxKb / 8)) {
            @Override protected int sizeOf(String key, Bitmap value) {
                return Math.max(1, value.getByteCount() / 1024);
            }
        };
    }

    private ThumbCache() {}

    public static void clear() {
        CACHE.evictAll();
    }

    public static Bitmap loadDeviceBlocking(Context c, PhotoItem item, int px) {
        try {
            Uri uri = item.localUri;
            if (Build.VERSION.SDK_INT >= 29) {
                return c.getContentResolver().loadThumbnail(uri, new Size(px, px), null);
            }
            if (item.video) {
                return MediaStoreVideoThumb(c, item.mediaId);
            }
            return MediaStoreImageThumb(c, item.mediaId);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap MediaStoreImageThumb(Context c, long id) {
        try {
            return MediaStore.Images.Thumbnails.getThumbnail(c.getContentResolver(), id,
                    MediaStore.Images.Thumbnails.MINI_KIND, null);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap MediaStoreVideoThumb(Context c, long id) {
        try {
            return MediaStore.Video.Thumbnails.getThumbnail(c.getContentResolver(), id,
                    MediaStore.Video.Thumbnails.MINI_KIND, null);
        } catch (Throwable t) {
            return null;
        }
    }

    public static void load(ImageView view, String key, int px, Loader loader) {
        view.setTag(key);
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageDrawable(null);
        POOL.execute(new Runnable() {
            @Override public void run() {
                final Bitmap bmp;
                try {
                    bmp = loader.load();
                } catch (Throwable t) {
                    return;
                }
                if (bmp != null) CACHE.put(key, bmp);
                MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (key.equals(view.getTag()) && bmp != null) {
                            view.setImageBitmap(bmp);
                        }
                    }
                });
            }
        });
    }

    public static Bitmap decodeDownsampled(byte[] data, int maxPx) {
        if (data == null) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        int sample = 1;
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            while (bounds.outWidth / sample > maxPx * 2 || bounds.outHeight / sample > maxPx * 2) {
                sample *= 2;
            }
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    }
}
