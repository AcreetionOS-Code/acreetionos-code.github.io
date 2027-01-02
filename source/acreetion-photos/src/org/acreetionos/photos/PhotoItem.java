package org.acreetionos.photos;

import android.net.Uri;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One photo or video, either on the device or on an Immich server. */
public final class PhotoItem {
    public String key;
    public boolean local;
    public boolean video;
    public String name = "";
    public String mime = "";
    public String bucket = "";
    public long dateMs;
    public long durationMs;
    public int width;
    public int height;

    // Device fields
    public long mediaId;
    public Uri localUri;

    // Immich fields
    public String remoteId = "";
    public String remoteThumbUrl = "";
    public String remotePreviewUrl = "";
    public String remoteOriginalUrl = "";

    public boolean isVideo() {
        return video;
    }

    public String displayName() {
        return Ui.empty(name) ? (video ? "Video" : "Photo") : name;
    }

    public String sectionKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(dateMs));
    }

    public String sectionTitle() {
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        String today = day.format(new Date());
        String yesterday = day.format(new Date(System.currentTimeMillis() - 86400000L));
        String key = sectionKey();
        if (today.equals(key)) return "Today";
        if (yesterday.equals(key)) return "Yesterday";
        boolean sameYear = new SimpleDateFormat("yyyy", Locale.US).format(new Date(dateMs))
                .equals(new SimpleDateFormat("yyyy", Locale.US).format(new Date()));
        SimpleDateFormat out = new SimpleDateFormat(sameYear ? "EEEE, MMM d" : "MMM d, yyyy", Locale.US);
        return out.format(new Date(dateMs));
    }

    public String dateLine() {
        return new SimpleDateFormat("MMM d, yyyy \u00b7 h:mm a", Locale.US).format(new Date(dateMs));
    }

    public String durationLabel() {
        if (durationMs <= 0) return "";
        long sec = durationMs / 1000L;
        long h = sec / 3600L;
        long m = (sec % 3600L) / 60L;
        long s = sec % 60L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%d:%02d", m, s);
    }
}
