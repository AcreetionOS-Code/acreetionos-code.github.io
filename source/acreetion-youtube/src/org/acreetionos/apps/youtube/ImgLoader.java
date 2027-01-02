package org.acreetionos.apps.youtube;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Asynchronous thumbnail loader with memory cache and hq720 -> hqdefault fallback. */
public class ImgLoader {
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void load(final ImageView view, final String videoId) {
        if (view == null) return;
        if (videoId == null || videoId.isEmpty()) return;
        final String key = videoId;
        view.setTag(key);
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageDrawable(null);
        POOL.execute(new Runnable() {
            @Override public void run() {
                Bitmap bmp = null;
                try {
                    bmp = fetch("https://i.ytimg.com/vi/" + key + "/hq720.jpg");
                } catch (Throwable ignored) {}
                if (bmp == null) {
                    try {
                        bmp = fetch("https://i.ytimg.com/vi/" + key + "/hqdefault.jpg");
                    } catch (Throwable ignored) {}
                }
                final Bitmap result = bmp;
                if (result != null) CACHE.put(key, result);
                MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (result != null && key.equals(view.getTag())) {
                            view.setImageBitmap(result);
                        }
                    }
                });
            }
        });
    }

    public static void loadUrl(final ImageView view, final String url) {
        if (view == null || url == null || url.isEmpty()) return;
        final String key = "url:" + url;
        view.setTag(key);
        Bitmap cached = CACHE.get(key);
        if (cached != null) { view.setImageBitmap(cached); return; }
        view.setImageDrawable(null);
        POOL.execute(new Runnable() {
            @Override public void run() {
                Bitmap bmp = null;
                try { bmp = fetch(url); } catch (Throwable ignored) {}
                final Bitmap result = bmp;
                if (result != null) CACHE.put(key, result);
                MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (result != null && key.equals(view.getTag())) view.setImageBitmap(result);
                    }
                });
            }
        });
    }

    private static Bitmap fetch(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", YouTubeApi.DESKTOP_UA);
        c.setInstanceFollowRedirects(true);
        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return null;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            byte[] data = bos.toByteArray();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= 640 && o.outHeight / (sample * 2) >= 360) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
        } finally {
            c.disconnect();
        }
    }
}
