package org.acreetionos.apps.youtube;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Official YouTube Data API v3 client (user's own API key) + shared formatting helpers. */
public class YouTubeApi {
    public static final String DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36";
    private static final String BASE = "https://www.googleapis.com/youtube/v3/";

    public static class Page {
        public List<Video> videos = new ArrayList<>();
        public String nextToken = null;
    }

    public static class ApiException extends IOException {
        public ApiException(String msg) { super(msg); }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toString("UTF-8");
    }

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", DESKTOP_UA);
        c.setRequestProperty("Accept", "application/json");
        c.setInstanceFollowRedirects(true);
        try {
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = in == null ? "" : readAll(in);
            if (code < 200 || code >= 300) {
                String msg = "HTTP " + code;
                try {
                    JSONObject o = new JSONObject(body);
                    JSONObject err = o.optJSONObject("error");
                    if (err != null) {
                        String m = err.optString("message", "");
                        if (!m.isEmpty()) msg = m;
                    }
                } catch (Exception ignored) {}
                throw new ApiException("YouTube API: " + msg);
            }
            return body;
        } finally {
            c.disconnect();
        }
    }

    private static JSONObject parseJson(String body) throws IOException {
        try {
            return new JSONObject(body);
        } catch (Exception e) {
            throw new ApiException("YouTube API returned invalid JSON");
        }
    }

    public static class Channel {
        public String id = "";
        public String name = "";
        public String thumbUrl = "";
        public String publishedAt = "";
    }

    public static class ChannelInfo {
        public String id = "";
        public String name = "";
        public String description = "";
        public String thumbUrl = "";
        public String customUrl = "";
        public long subscribers = -1;
        public long videos = -1;
    }

    /** Channel header details (avatar, description, subscriber/video counts) via channels.list. */
    public static ChannelInfo channelInfo(Context ctx, String channelId) throws IOException {
        ChannelInfo info = new ChannelInfo();
        if (channelId == null || channelId.isEmpty()) return info;
        String auth = authParam(ctx);
        String url = BASE + "channels?part=snippet,statistics&id=" + enc(channelId) + auth;
        JSONObject root = parseJson(get(url));
        JSONArray items = root.optJSONArray("items");
        if (items == null || items.length() == 0) return info;
        JSONObject ch = items.optJSONObject(0);
        if (ch == null) return info;
        info.id = ch.optString("id", channelId);
        JSONObject sn = ch.optJSONObject("snippet");
        if (sn != null) {
            info.name = sn.optString("title", "");
            info.description = sn.optString("description", "");
            info.customUrl = sn.optString("customUrl", "");
            JSONObject th = sn.optJSONObject("thumbnails");
            if (th != null) {
                JSONObject d = th.optJSONObject("medium");
                if (d == null) d = th.optJSONObject("high");
                if (d == null) d = th.optJSONObject("default");
                if (d != null) info.thumbUrl = d.optString("url", "");
            }
        }
        JSONObject st = ch.optJSONObject("statistics");
        if (st != null) {
            if (st.has("subscriberCount")) info.subscribers = st.optLong("subscriberCount", -1);
            if (st.has("videoCount")) info.videos = st.optLong("videoCount", -1);
        }
        return info;
    }

    /** Returns "&key=..." when an API key is set, otherwise "&access_token=..." from OAuth. */
    private static String authParam(Context ctx) throws IOException {
        String key = Store.apiKey(ctx);
        if (!key.isEmpty()) return "&key=" + enc(key);
        if (OAuth.isConnected(ctx)) {
            String tok = OAuth.getAccessToken(ctx);
            if (tok != null && !tok.isEmpty()) return "&access_token=" + enc(tok);
        }
        throw new ApiException("No YouTube Data API key or connected YouTube account. Open Settings to add your official Google API key or connect your YouTube account.");
    }

    /** Official YouTube account subscriptions (requires OAuth read-only connection). */
    public static List<Channel> subscriptions(Context ctx) throws IOException {
        if (!OAuth.isConnected(ctx)) {
            throw new ApiException("YouTube account not connected. Open Settings → Connect YouTube account to load your subscriptions from YouTube.");
        }
        List<Channel> out = new ArrayList<>();
        String pageToken = null;
        for (int page = 0; page < 100; page++) {
            String url = BASE + "subscriptions?part=snippet&mine=true&maxResults=50&order=alphabetical"
                    + (pageToken != null && !pageToken.isEmpty() ? "&pageToken=" + enc(pageToken) : "");
            String body = OAuth.authorizedGet(ctx, url);
            JSONObject root;
            try { root = new JSONObject(body); } catch (Exception e) { throw new ApiException("YouTube API returned invalid JSON"); }
            JSONArray items = root.optJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject it = items.optJSONObject(i);
                    if (it == null) continue;
                    JSONObject sn = it.optJSONObject("snippet");
                    if (sn == null) continue;
                    JSONObject res = sn.optJSONObject("resourceId");
                    String cid = res == null ? "" : res.optString("channelId", "");
                    if (cid.isEmpty()) continue;
                    Channel ch = new Channel();
                    ch.id = cid;
                    ch.name = sn.optString("title", "");
                    ch.publishedAt = sn.optString("publishedAt", "");
                    JSONObject th = sn.optJSONObject("thumbnails");
                    if (th != null) {
                        JSONObject d = th.optJSONObject("medium");
                        if (d == null) d = th.optJSONObject("default");
                        if (d == null) d = th.optJSONObject("high");
                        if (d != null) ch.thumbUrl = d.optString("url", "");
                    }
                    out.add(ch);
                }
            }
            pageToken = root.optString("nextPageToken", null);
            if (pageToken == null || pageToken.isEmpty()) break;
        }
        return out;
    }

    public static Page popular(Context ctx, String pageToken) throws IOException {
        String auth = authParam(ctx);
        String region = Store.region(ctx);
        String url = BASE + "videos?part=snippet,contentDetails,statistics&chart=mostPopular&maxResults=25&regionCode="
                + enc(region) + auth
                + (pageToken != null && !pageToken.isEmpty() ? "&pageToken=" + enc(pageToken) : "");
        JSONObject root = parseJson(get(url));
        Page p = new Page();
        p.nextToken = root.optString("nextPageToken", null);
        if (p.nextToken != null && p.nextToken.isEmpty()) p.nextToken = null;
        JSONArray items = root.optJSONArray("items");
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it != null) {
                    Video v = parseVideoResource(it);
                    if (!v.id.isEmpty()) p.videos.add(v);
                }
            }
        }
        return p;
    }

    public static Page search(Context ctx, String query, String pageToken) throws IOException {
        String auth = authParam(ctx);
        String url = BASE + "search?part=snippet&type=video&maxResults=25&q=" + enc(query)
                + auth
                + (pageToken != null && !pageToken.isEmpty() ? "&pageToken=" + enc(pageToken) : "");
        JSONObject root = parseJson(get(url));
        Page p = new Page();
        p.nextToken = root.optString("nextPageToken", null);
        if (p.nextToken != null && p.nextToken.isEmpty()) p.nextToken = null;
        List<String> ids = new ArrayList<>();
        Map<String, Video> byId = new HashMap<>();
        JSONArray items = root.optJSONArray("items");
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null) continue;
                JSONObject idObj = it.optJSONObject("id");
                String vid = idObj == null ? "" : idObj.optString("videoId", "");
                if (vid.isEmpty()) continue;
                JSONObject sn = it.optJSONObject("snippet");
                Video v = new Video(vid, sn == null ? "" : sn.optString("title", ""));
                if (sn != null) {
                    v.channel = sn.optString("channelTitle", "");
                    v.channelId = sn.optString("channelId", "");
                    v.description = sn.optString("description", "");
                    v.publishedAt = sn.optString("publishedAt", "");
                }
                byId.put(vid, v);
                ids.add(vid);
            }
        }
        if (!ids.isEmpty()) {
            StringBuilder idList = new StringBuilder();
            for (int i = 0; i < ids.size(); i++) {
                if (i > 0) idList.append(',');
                idList.append(ids.get(i));
            }
            try {
                String url2 = BASE + "videos?part=contentDetails,statistics&id=" + enc(idList.toString()) + auth;
                JSONObject r2 = parseJson(get(url2));
                JSONArray items2 = r2.optJSONArray("items");
                if (items2 != null) {
                    for (int i = 0; i < items2.length(); i++) {
                        JSONObject it = items2.optJSONObject(i);
                        if (it == null) continue;
                        String vid = it.optString("id", "");
                        Video v = byId.get(vid);
                        if (v == null) continue;
                        applyDetails(v, it);
                    }
                }
            } catch (Exception ignored) {
                // Search still works without duration/view details.
            }
        }
        for (String id : ids) {
            Video v = byId.get(id);
            if (v != null) p.videos.add(v);
        }
        return p;
    }

    /**
     * Latest uploads for a channel via channels.list -> uploads playlist -> playlistItems -> videos.
     * Uses only the official Data API v3 with the user's own key.
     */
    public static List<Video> channelVideos(Context ctx, String channelId, int maxResults) throws IOException {
        String auth = authParam(ctx);
        List<Video> out = new ArrayList<>();
        String url1 = BASE + "channels?part=snippet,contentDetails&id=" + enc(channelId) + auth;
        JSONObject r1 = parseJson(get(url1));
        JSONArray items1 = r1.optJSONArray("items");
        if (items1 == null || items1.length() == 0) return out;
        JSONObject ch = items1.optJSONObject(0);
        if (ch == null) return out;
        String channelName = ch.optJSONObject("snippet") == null ? "" : ch.optJSONObject("snippet").optString("title", "");
        JSONObject cd = ch.optJSONObject("contentDetails");
        JSONObject rel = cd == null ? null : cd.optJSONObject("relatedPlaylists");
        String uploads = rel == null ? "" : rel.optString("uploads", "");
        if (uploads.isEmpty()) return out;
        String url2 = BASE + "playlistItems?part=snippet,contentDetails&playlistId=" + enc(uploads)
                + "&maxResults=" + Math.max(1, Math.min(50, maxResults)) + auth;
        JSONObject r2 = parseJson(get(url2));
        JSONArray items2 = r2.optJSONArray("items");
        List<String> ids = new ArrayList<>();
        Map<String, Video> byId = new HashMap<>();
        if (items2 != null) {
            for (int i = 0; i < items2.length(); i++) {
                JSONObject it = items2.optJSONObject(i);
                if (it == null) continue;
                JSONObject sn = it.optJSONObject("snippet");
                JSONObject cdet = it.optJSONObject("contentDetails");
                String vid = cdet == null ? "" : cdet.optString("videoId", "");
                if (vid.isEmpty() && sn != null) vid = sn.optString("videoId", "");
                if (vid.isEmpty()) continue;
                Video v = new Video(vid, sn == null ? "" : sn.optString("title", ""));
                if (sn != null) {
                    v.channel = channelName.isEmpty() ? sn.optString("videoOwnerChannelTitle", "") : channelName;
                    v.channelId = channelId;
                    v.description = sn.optString("description", "");
                    v.publishedAt = sn.optString("publishedAt", "");
                }
                ids.add(vid);
                byId.put(vid, v);
            }
        }
        if (!ids.isEmpty()) {
            StringBuilder idList = new StringBuilder();
            for (int i = 0; i < ids.size(); i++) {
                if (i > 0) idList.append(',');
                idList.append(ids.get(i));
            }
            try {
                String url3 = BASE + "videos?part=contentDetails,statistics&id=" + enc(idList.toString()) + auth;
                JSONObject r3 = parseJson(get(url3));
                JSONArray items3 = r3.optJSONArray("items");
                if (items3 != null) {
                    for (int i = 0; i < items3.length(); i++) {
                        JSONObject it = items3.optJSONObject(i);
                        if (it != null) {
                            Video v = byId.get(it.optString("id", ""));
                            if (v != null) applyDetails(v, it);
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
        for (String id : ids) {
            Video v = byId.get(id);
            if (v != null) out.add(v);
        }
        return out;
    }

    private static Video parseVideoResource(JSONObject it) {
        Video v = new Video();
        v.id = it.optString("id", "");
        JSONObject sn = it.optJSONObject("snippet");
        if (sn != null) {
            v.title = sn.optString("title", "");
            v.channel = sn.optString("channelTitle", "");
            v.channelId = sn.optString("channelId", "");
            v.description = sn.optString("description", "");
            v.publishedAt = sn.optString("publishedAt", "");
        }
        applyDetails(v, it);
        return v;
    }

    private static void applyDetails(Video v, JSONObject it) {
        JSONObject cd = it.optJSONObject("contentDetails");
        if (cd != null) {
            long secs = parseDuration(cd.optString("duration", ""));
            if (secs >= 0) {
                v.durationSeconds = secs;
                v.durationText = formatDuration(secs);
            }
        }
        JSONObject st = it.optJSONObject("statistics");
        if (st != null && st.has("viewCount")) {
            try { v.views = Long.parseLong(st.optString("viewCount", "-1")); } catch (Exception ignored) {}
        }
    }

    public static long parseDuration(String iso) {
        if (iso == null || iso.isEmpty()) return -1;
        try {
            String s = iso.toUpperCase(Locale.US);
            if (!s.startsWith("PT") && !s.startsWith("P")) return -1;
            int idx = s.indexOf('T');
            String datePart = idx >= 0 ? s.substring(0, idx) : s;
            String timePart = idx >= 0 ? s.substring(idx + 1) : "";
            long total = 0;
            long days = 0;
            Matcher dm = Pattern.compile("(\\d+)D").matcher(datePart);
            if (dm.find()) days = Long.parseLong(dm.group(1));
            total += days * 86400L;
            Matcher m = Pattern.compile("(\\d+)([HMS])").matcher(timePart);
            while (m.find()) {
                long n = Long.parseLong(m.group(1));
                char u = m.group(2).charAt(0);
                if (u == 'H') total += n * 3600L;
                else if (u == 'M') total += n * 60L;
                else total += n;
            }
            return total;
        } catch (Exception e) {
            return -1;
        }
    }

    public static String formatDuration(long seconds) {
        if (seconds < 0) return "";
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    public static String formatCount(long n) {
        if (n < 0) return "?";
        if (n >= 1_000_000_000L) {
            String s = String.format(Locale.US, "%.1f", n / 1_000_000_000.0);
            if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
            return s + "B";
        }
        if (n >= 1_000_000L) {
            String s = String.format(Locale.US, "%.1f", n / 1_000_000.0);
            if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
            return s + "M";
        }
        if (n >= 1_000L) {
            String s = String.format(Locale.US, "%.1f", n / 1_000.0);
            if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
            return s + "K";
        }
        return String.valueOf(n);
    }

    private static final Pattern P_V = Pattern.compile("[?&]v=([A-Za-z0-9_-]{11})");
    private static final Pattern P_SHORT = Pattern.compile("youtu\\.be/([A-Za-z0-9_-]{11})");
    private static final Pattern P_SHORTS = Pattern.compile("/shorts/([A-Za-z0-9_-]{11})");
    private static final Pattern P_EMBED = Pattern.compile("/embed/([A-Za-z0-9_-]{11})");
    private static final Pattern P_LIVE = Pattern.compile("/live/([A-Za-z0-9_-]{11})");
    private static final Pattern P_ID = Pattern.compile("^[A-Za-z0-9_-]{11}$");

    public static String parseVideoId(String input) {
        if (input == null) return null;
        String s = input.trim();
        if (s.isEmpty()) return null;
        Matcher m = P_V.matcher(s);
        if (m.find()) return m.group(1);
        m = P_SHORT.matcher(s);
        if (m.find()) return m.group(1);
        m = P_SHORTS.matcher(s);
        if (m.find()) return m.group(1);
        m = P_EMBED.matcher(s);
        if (m.find()) return m.group(1);
        m = P_LIVE.matcher(s);
        if (m.find()) return m.group(1);
        if (P_ID.matcher(s).matches()) return s;
        return null;
    }
}
