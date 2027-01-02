package org.acreetionos.apps.youtube;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * Google OAuth 2.0 device flow for YouTube Data API read-only access.
 * No Google Play services, no SDK: pure HTTPS to oauth2.googleapis.com.
 * The user creates a "TV and Limited Input devices" OAuth client in Google Cloud
 * and enters its client id/secret in Settings.
 */
public class OAuth {
    public static final String SCOPE = "https://www.googleapis.com/auth/youtube.readonly";
    private static final String PREFS = "acreetion_youtube_oauth";
    private static final String DEVICE_URL = "https://oauth2.googleapis.com/device/code";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String clientId(Context c) { return prefs(c).getString("client_id", "").trim(); }
    public static String clientSecret(Context c) { return prefs(c).getString("client_secret", "").trim(); }
    public static void setClient(Context c, String id, String secret) {
        prefs(c).edit().putString("client_id", id == null ? "" : id.trim())
                .putString("client_secret", secret == null ? "" : secret.trim()).apply();
    }

    public static boolean isConnected(Context c) {
        String refresh = prefs(c).getString("refresh_token", "");
        String access = prefs(c).getString("access_token", "");
        long exp = prefs(c).getLong("expires_at", 0);
        return !refresh.isEmpty() || (!access.isEmpty() && exp > System.currentTimeMillis() + 30000);
    }

    public static void disconnect(Context c) {
        prefs(c).edit().remove("access_token").remove("refresh_token").remove("expires_at").apply();
    }

    /** Persist an in-progress device authorization so returning from the browser can finish it. */
    public static void savePending(Context c, DeviceCode d) {
        long until = System.currentTimeMillis() + d.expiresIn * 1000L;
        prefs(c).edit()
                .putString("pending_device_code", d.deviceCode)
                .putString("pending_user_code", d.userCode)
                .putString("pending_verification_url", d.verificationUrl)
                .putInt("pending_interval", d.interval)
                .putLong("pending_until", until)
                .apply();
    }

    public static DeviceCode pending(Context c) {
        SharedPreferences p = prefs(c);
        String dc = p.getString("pending_device_code", "");
        if (dc == null || dc.isEmpty()) return null;
        if (p.getLong("pending_until", 0) <= System.currentTimeMillis()) {
            clearPending(c);
            return null;
        }
        DeviceCode d = new DeviceCode();
        d.deviceCode = dc;
        d.userCode = p.getString("pending_user_code", "");
        String vu = p.getString("pending_verification_url", "");
        if (!vu.isEmpty()) d.verificationUrl = vu;
        d.interval = Math.max(2, p.getInt("pending_interval", 5));
        d.expiresIn = (int) Math.max(1, (p.getLong("pending_until", 0) - System.currentTimeMillis()) / 1000L);
        return d;
    }

    public static void clearPending(Context c) {
        prefs(c).edit().remove("pending_device_code").remove("pending_user_code")
                .remove("pending_verification_url").remove("pending_interval")
                .remove("pending_until").apply();
    }

    private static void saveTokens(Context c, JSONObject json) throws IOException {
        SharedPreferences.Editor e = prefs(c).edit();
        if (json.has("access_token")) e.putString("access_token", json.optString("access_token", ""));
        if (json.has("refresh_token")) e.putString("refresh_token", json.optString("refresh_token", ""));
        long expiresIn = json.optLong("expires_in", 3600);
        e.putLong("expires_at", System.currentTimeMillis() + expiresIn * 1000L);
        e.apply();
    }

    private static JSONObject postForm(String urlStr, String form) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        c.setRequestProperty("User-Agent", YouTubeApi.DESKTOP_UA);
        byte[] data = form.getBytes("UTF-8");
        try (OutputStream os = c.getOutputStream()) { os.write(data); }
        try {
            int code = c.getResponseCode();
            Log.d("AcrOAuth", "postForm " + urlStr + " -> HTTP " + code);
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
            }
            return new JSONObject(bos.toString("UTF-8"));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Bad OAuth response: " + e.getMessage());
        } finally {
            c.disconnect();
        }
    }

    public static class DeviceCode {
        public String deviceCode = "";
        public String userCode = "";
        public String verificationUrl = "https://www.google.com/device";
        public int interval = 5;
        public int expiresIn = 1800;
    }

    public static DeviceCode requestDeviceCode(Context ctx) throws IOException {
        String id = clientId(ctx);
        if (id.isEmpty()) throw new IOException("Set your Google OAuth client ID in Settings first");
        String form = "client_id=" + URLEncoder.encode(id, "UTF-8")
                + "&scope=" + URLEncoder.encode(SCOPE, "UTF-8");
        JSONObject o = postForm(DEVICE_URL, form);
        if (o.has("error")) throw new IOException(o.optString("error_description", o.optString("error", "OAuth error")));
        DeviceCode d = new DeviceCode();
        d.deviceCode = o.optString("device_code", "");
        d.userCode = o.optString("user_code", "");
        String vu = o.optString("verification_url", o.optString("verification_uri", "https://www.google.com/device"));
        if (!vu.isEmpty()) d.verificationUrl = vu;
        d.interval = Math.max(2, o.optInt("interval", 5));
        d.expiresIn = Math.max(60, o.optInt("expires_in", 1800));
        if (d.deviceCode.isEmpty()) throw new IOException("Google did not return a device code");
        return d;
    }

    /** Returns 0 = pending, 1 = connected, 2 = fatal error, 3 = transient network error. */
    public static int pollDeviceToken(Context ctx, DeviceCode d, String[] errorOut) {
        try {
            String id = clientId(ctx);
            String secret = clientSecret(ctx);
            String form = "client_id=" + URLEncoder.encode(id, "UTF-8")
                    + "&device_code=" + URLEncoder.encode(d.deviceCode, "UTF-8")
                    + "&grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:device_code", "UTF-8");
            if (!secret.isEmpty()) form += "&client_secret=" + URLEncoder.encode(secret, "UTF-8");
            JSONObject o = postForm(TOKEN_URL, form);
            Log.d("AcrOAuth", "poll has_access=" + o.has("access_token")
                    + " error=" + o.optString("error", "")
                    + " desc=" + o.optString("error_description", ""));
            if (o.has("access_token")) {
                saveTokens(ctx, o);
                return 1;
            }
            String err = o.optString("error", "");
            if ("authorization_pending".equals(err) || "slow_down".equals(err)) return 0;
            if (errorOut != null) errorOut[0] = o.optString("error_description", err.isEmpty() ? "OAuth error" : err);
            return 2;
        } catch (Exception e) {
            // Network/DNS errors are transient (VPN reconnect, background freeze, etc.):
            // report as retryable so the caller keeps polling until the code expires.
            if (errorOut != null) errorOut[0] = e.getMessage();
            Log.e("AcrOAuth", "device poll network error", e);
            return 3;
        }
    }

    public static String getAccessToken(Context ctx) throws IOException {
        SharedPreferences p = prefs(ctx);
        String access = p.getString("access_token", "");
        long exp = p.getLong("expires_at", 0);
        if (!access.isEmpty() && exp > System.currentTimeMillis() + 30000) return access;
        String refresh = p.getString("refresh_token", "");
        String id = clientId(ctx);
        String secret = clientSecret(ctx);
        if (refresh.isEmpty() || id.isEmpty()) {
            throw new IOException("YouTube account not connected. Open Settings → Connect YouTube account.");
        }
        String form = "client_id=" + URLEncoder.encode(id, "UTF-8")
                + "&refresh_token=" + URLEncoder.encode(refresh, "UTF-8")
                + "&grant_type=refresh_token";
        if (!secret.isEmpty()) form += "&client_secret=" + URLEncoder.encode(secret, "UTF-8");
        JSONObject o = postForm(TOKEN_URL, form);
        if (!o.has("access_token")) {
            throw new IOException(o.optString("error_description", o.optString("error", "Could not refresh YouTube token")));
        }
        saveTokens(ctx, o);
        return o.optString("access_token", "");
    }

    public static String authorizedGet(Context ctx, String url) throws IOException {
        String token = getAccessToken(ctx);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", YouTubeApi.DESKTOP_UA);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("Authorization", "Bearer " + token);
        try {
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
            }
            String body = bos.toString("UTF-8");
            if (code == 401) {
                // token might have been revoked/expired early: try one refresh
                disconnectAccessOnly(ctx);
                String token2 = getAccessToken(ctx);
                HttpURLConnection c2 = (HttpURLConnection) new URL(url).openConnection();
                c2.setConnectTimeout(20000);
                c2.setReadTimeout(30000);
                c2.setRequestProperty("User-Agent", YouTubeApi.DESKTOP_UA);
                c2.setRequestProperty("Accept", "application/json");
                c2.setRequestProperty("Authorization", "Bearer " + token2);
                int code2 = c2.getResponseCode();
                InputStream in2 = code2 >= 400 ? c2.getErrorStream() : c2.getInputStream();
                ByteArrayOutputStream bos2 = new ByteArrayOutputStream();
                if (in2 != null) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in2.read(buf)) > 0) bos2.write(buf, 0, n);
                    in2.close();
                }
                c2.disconnect();
                body = bos2.toString("UTF-8");
                code = code2;
            }
            if (code < 200 || code >= 300) {
                String msg = "YouTube API HTTP " + code;
                try {
                    JSONObject o = new JSONObject(body);
                    JSONObject err = o.optJSONObject("error");
                    if (err != null && !err.optString("message", "").isEmpty()) msg = err.optString("message");
                } catch (Exception ignored) {}
                throw new IOException(msg);
            }
            return body;
        } finally {
            c.disconnect();
        }
    }

    private static void disconnectAccessOnly(Context c) {
        prefs(c).edit().remove("access_token").putLong("expires_at", 0).apply();
    }
}
