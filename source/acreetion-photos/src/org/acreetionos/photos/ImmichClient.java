package org.acreetionos.photos;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONObject;

/** Direct, native client for the user's own Immich server. No web view involved. */
public final class ImmichClient {
    public static final class Page {
        public final List<PhotoItem> items = new ArrayList<PhotoItem>();
        public int nextPage = -1;
    }

    public static final class Album {
        public String id = "";
        public String name = "";
        public int assetCount;
        public String thumbAssetId = "";
    }

    public static final class Config {
        public String server = "";
        public String apiKey = "";
        public String source = "";
        public boolean connected() {
            return !server.isEmpty() && !apiKey.isEmpty();
        }
    }

    private final Context ctx;
    private final SharedPreferences sp;
    private String server = "";
    private String apiKey = "";
    private String source = "";

    public ImmichClient(Context c) {
        this.ctx = c.getApplicationContext();
        this.sp = ctx.getSharedPreferences("immich", Context.MODE_PRIVATE);
        reload();
    }

    public static String normalizeServer(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return "";
        if (!s.contains("://")) s = "https://" + s;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    public void reload() {
        server = "";
        apiKey = "";
        source = "";
        String savedServer = sp.getString("server", "");
        String savedKey = SecretBox.decrypt(sp.getString("apikey_enc", null));
        // Migrate an old plaintext key if one somehow exists.
        if (savedKey == null) {
            String legacy = sp.getString("apikey", null);
            if (legacy != null && !legacy.isEmpty()) {
                savedKey = legacy;
                String enc = SecretBox.encrypt(legacy);
                SharedPreferences.Editor ed = sp.edit().remove("apikey");
                if (enc != null) ed.putString("apikey_enc", enc);
                ed.apply();
            }
        }
        if (!savedServer.isEmpty() && savedKey != null && !savedKey.isEmpty()) {
            server = normalizeServer(savedServer);
            apiKey = savedKey;
            source = "This device";
            return;
        }
        if (!sp.getBoolean("ignore_relay", false)) {
            try {
                JSONObject p = Relay.activeProvider("photos");
                if (p != null && Relay.hasKind(p, "immich")) {
                    String rs = normalizeServer(p.optString("baseUrl", ""));
                    JSONObject sec = Relay.secret(p.optString("id", ""));
                    String rk = sec != null ? sec.optString("secret", "") : "";
                    if (!rs.isEmpty() && !rk.isEmpty()) {
                        server = rs;
                        apiKey = rk;
                        source = "AcreetionServices";
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    public boolean isConnected() {
        return !server.isEmpty() && !apiKey.isEmpty();
    }

    public String server() { return server; }
    public String source() { return source; }
    private String apiKey() { return apiKey; }

    public void save(String rawServer, String key) throws Exception {
        String s = normalizeServer(rawServer);
        if (s.isEmpty()) throw new Exception("Enter your Immich server address");
        if (!s.startsWith("https://") && !s.startsWith("http://")) {
            throw new Exception("Server address must start with https://");
        }
        if (s.startsWith("http://")) throw new Exception("Use an https:// server address");
        if (key == null || key.trim().isEmpty()) throw new Exception("Enter an Immich API key");
        String enc = SecretBox.encrypt(key.trim());
        if (enc == null) throw new Exception("Could not secure the API key on this device");
        sp.edit().putString("server", s).putString("apikey_enc", enc)
                .remove("apikey").putBoolean("ignore_relay", true).apply();
        reload();
    }

    public void disconnect() {
        sp.edit().clear().putBoolean("ignore_relay", true).apply();
        server = "";
        apiKey = "";
        source = "";
    }

    private Map<String, String> headers() {
        Map<String, String> h = new HashMap<String, String>();
        h.put("x-api-key", apiKey());
        h.put("Accept", "application/json");
        return h;
    }

    public Map<String, String> authHeaders() {
        return headers();
    }

    public void test() throws Exception {
        if (!isConnected()) throw new Exception("Not connected");
        verify(server, apiKey());
    }

    /** Checks a server address and API key without saving them. */
    public static void verify(String rawServer, String rawKey) throws Exception {
        String s = normalizeServer(rawServer);
        if (s.isEmpty()) throw new Exception("Enter your Immich server address");
        if (!s.startsWith("https://")) throw new Exception("Use an https:// server address");
        String key = rawKey == null ? "" : rawKey.trim();
        if (key.isEmpty()) throw new Exception("Enter an Immich API key");
        Map<String, String> h = new HashMap<String, String>();
        h.put("x-api-key", key);
        h.put("Accept", "application/json");
        Http.Resp r = Http.req("GET", s + "/api/users/me", h, null);
        if (r.code != 200) {
            String body = r.text();
            throw new Exception("Immich answered HTTP " + r.code + (body.isEmpty() ? "" : ": " + Ui.ellipsize(body, 120)));
        }
    }

    public Page searchPage(int page) throws Exception {
        JSONObject body = new JSONObject();
        body.put("page", page);
        body.put("size", 100);
        body.put("order", "desc");
        Map<String, String> h = headers();
        h.put("Content-Type", "application/json");
        Http.Resp r = Http.req("POST", server + "/api/search/metadata", h, body.toString().getBytes("UTF-8"));
        if (r.code != 200) {
            throw new Exception("Immich search HTTP " + r.code + ": " + Ui.ellipsize(r.text(), 140));
        }
        JSONObject root = new JSONObject(r.text());
        JSONObject assets = root.optJSONObject("assets");
        Page out = new Page();
        JSONArray arr = null;
        if (assets != null) {
            arr = assets.optJSONArray("items");
            Object np = assets.opt("nextPage");
            if (np != null && !JSONObject.NULL.equals(np)) {
                try {
                    out.nextPage = Integer.parseInt(String.valueOf(np));
                } catch (Throwable ignored) {}
            }
        } else {
            arr = root.optJSONArray("items");
        }
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.items.add(parseAsset(o));
            }
        }
        return out;
    }

    private PhotoItem parseAsset(JSONObject o) {
        PhotoItem it = new PhotoItem();
        it.local = false;
        it.remoteId = o.optString("id", "");
        it.key = "immich:" + server + ":" + it.remoteId;
        it.name = o.optString("originalFileName", o.optString("name", ""));
        String type = o.optString("type", "IMAGE");
        it.video = "VIDEO".equalsIgnoreCase(type) || "VIDEO".equalsIgnoreCase(o.optString("mediaType", ""));
        it.mime = o.optString("mimeType", it.video ? "video/*" : "image/*");
        it.dateMs = parseDate(o.optString("fileCreatedAt", o.optString("createdAt", "")));
        if (it.dateMs <= 0) it.dateMs = System.currentTimeMillis();
        it.width = o.optInt("width", 0);
        it.height = o.optInt("height", 0);
        it.durationMs = parseDuration(o.opt("duration"));
        it.remoteThumbUrl = thumbUrl(it.remoteId);
        it.remotePreviewUrl = previewUrl(it.remoteId);
        it.remoteOriginalUrl = originalUrl(it.remoteId);
        return it;
    }

    private static long parseDate(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            return Instant.parse(s).toEpochMilli();
        } catch (Throwable ignored) {}
        try {
            return OffsetDateTime.parse(s).toInstant().toEpochMilli();
        } catch (Throwable ignored) {}
        String[] patterns = {"yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss.SSSXXX"};
        for (String p : patterns) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("UTC"));
                Date d = f.parse(s);
                if (d != null) return d.getTime();
            } catch (Throwable ignored) {}
        }
        return 0;
    }

    private static long parseDuration(Object d) {
        if (d == null || JSONObject.NULL.equals(d)) return 0;
        try {
            if (d instanceof Number) return ((Number) d).longValue();
            String s = String.valueOf(d).trim();
            if (s.isEmpty()) return 0;
            if (s.contains(":")) {
                String[] p = s.split(":");
                double seconds = 0;
                for (String part : p) seconds = seconds * 60 + Double.parseDouble(part);
                return Math.round(seconds * 1000);
            }
            return Math.round(Double.parseDouble(s) * 1000);
        } catch (Throwable t) {
            return 0;
        }
    }

    public String thumbUrl(String id) {
        return server + "/api/assets/" + id + "/thumbnail?size=thumbnail";
    }

    public String previewUrl(String id) {
        return server + "/api/assets/" + id + "/thumbnail?size=preview";
    }

    public String originalUrl(String id) {
        return server + "/api/assets/" + id + "/original";
    }

    public byte[] fetch(String url) throws Exception {
        Http.Resp r = Http.req("GET", url, headers(), null);
        if (r.code != 200) throw new Exception("Immich fetch HTTP " + r.code);
        return r.body;
    }

    public List<Album> albums() throws Exception {
        Http.Resp r = Http.req("GET", server + "/api/albums?withoutAssets=true", headers(), null);
        if (r.code != 200) {
            r = Http.req("GET", server + "/api/albums", headers(), null);
        }
        if (r.code != 200) throw new Exception("Immich albums HTTP " + r.code);
        JSONArray arr = new JSONArray(r.text());
        List<Album> out = new ArrayList<Album>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Album a = new Album();
            a.id = o.optString("id", "");
            a.name = o.optString("albumName", "Album");
            a.assetCount = o.optInt("assetCount", 0);
            a.thumbAssetId = o.optString("albumThumbnailAssetId", "");
            out.add(a);
        }
        return out;
    }

    public List<PhotoItem> albumAssets(String albumId) throws Exception {
        Http.Resp r = Http.req("GET", server + "/api/albums/" + URLEncoder.encode(albumId, "UTF-8"), headers(), null);
        if (r.code != 200) throw new Exception("Immich album HTTP " + r.code);
        JSONObject o = new JSONObject(r.text());
        JSONArray arr = o.optJSONArray("assets");
        List<PhotoItem> out = new ArrayList<PhotoItem>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject a = arr.optJSONObject(i);
                if (a != null) out.add(parseAsset(a));
            }
        }
        return out;
    }

    public String uploadAsset(InputStream in, long size, String filename, String mime, long createdMs) throws Exception {
        if (!isConnected()) throw new Exception("Not connected to Immich");
        String boundary = "acreetion" + System.currentTimeMillis();
        String safeName = (filename == null || filename.isEmpty() ? "photo.jpg" : filename)
                .replace("\"", "_").replace("\r", "_").replace("\n", "_");
        if (mime == null || mime.isEmpty()) mime = "application/octet-stream";
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        iso.setTimeZone(TimeZone.getTimeZone("UTC"));
        String when = iso.format(new Date(createdMs > 0 ? createdMs : System.currentTimeMillis()));
        String deviceId = "acreetion-" + safeName + "-" + (size >= 0 ? size : System.currentTimeMillis());
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        writeField(head, boundary, "deviceAssetId", deviceId);
        writeField(head, boundary, "deviceId", "Acreetion Photos");
        writeField(head, boundary, "fileCreatedAt", when);
        writeField(head, boundary, "fileModifiedAt", when);
        writeField(head, boundary, "isFavorite", "false");
        head.write(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"assetData\"; filename=\"" + safeName + "\"\r\n"
                + "Content-Type: " + mime + "\r\n\r\n").getBytes("UTF-8"));
        byte[] headBytes = head.toByteArray();
        byte[] tailBytes = ("\r\n--" + boundary + "--\r\n").getBytes("UTF-8");

        HttpURLConnection c = (HttpURLConnection) new URL(server + "/api/assets").openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(30000);
        c.setReadTimeout(600000);
        c.setDoOutput(true);
        c.setRequestProperty("x-api-key", apiKey());
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        if (size >= 0) {
            long total = headBytes.length + size + tailBytes.length;
            c.setFixedLengthStreamingMode(total);
        } else {
            c.setChunkedStreamingMode(65536);
        }
        OutputStream out = c.getOutputStream();
        out.write(headBytes);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        out.write(tailBytes);
        out.flush();
        out.close();
        int code = c.getResponseCode();
        byte[] resp = Http.readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
        c.disconnect();
        String text = new String(resp, "UTF-8");
        if (code != 200 && code != 201) {
            throw new Exception("Immich upload HTTP " + code + ": " + Ui.ellipsize(text, 160));
        }
        return new JSONObject(text).optString("id", "");
    }

    private static void writeField(ByteArrayOutputStream out, String boundary, String name, String value) throws Exception {
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name
                + "\"\r\n\r\n" + value + "\r\n").getBytes("UTF-8"));
    }
}
