package org.acreetionos.mobile.support;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Direct JSON client for the Acreetion Support service (support.acreetionos.org). */
public final class SupportApi {
    public static final String BASE = "https://support.acreetionos.org";

    private SupportApi() {}

    public static JSONObject config() throws Exception { return request("GET", "/api/public/config", null); }
    public static JSONObject help() throws Exception { return request("GET", "/api/public/help", null); }
    public static JSONObject submitReport(JSONObject body) throws Exception { return request("POST", "/api/reports", body); }
    public static JSONObject submitContact(JSONObject body) throws Exception { return request("POST", "/api/contact", body); }

    public static JSONObject followupRequest(String ticketId, String email) throws Exception {
        JSONObject b = new JSONObject();
        b.put("ticketId", ticketId);
        b.put("email", email);
        return request("POST", "/api/followup/request", b);
    }

    public static JSONObject followupGet(String ticketId, String token) throws Exception {
        String t = URLEncoder.encode(ticketId == null ? "" : ticketId.toUpperCase(), "UTF-8");
        String tok = URLEncoder.encode(token == null ? "" : token, "UTF-8");
        return request("GET", "/api/followup/" + t + "?token=" + tok, null);
    }

    public static JSONObject followupPost(String ticketId, String token, String body) throws Exception {
        String t = URLEncoder.encode(ticketId == null ? "" : ticketId.toUpperCase(), "UTF-8");
        JSONObject b = new JSONObject();
        b.put("token", token);
        b.put("body", body);
        return request("POST", "/api/followup/" + t + "/message", b);
    }

    public static JSONObject setResolution(String ticketId, String token, boolean resolved) throws Exception {
        String t = URLEncoder.encode(ticketId == null ? "" : ticketId.toUpperCase(), "UTF-8");
        JSONObject b = new JSONObject();
        b.put("token", token);
        b.put("resolved", resolved);
        return request("POST", "/api/followup/" + t + "/resolution", b);
    }

    private static JSONObject request(String method, String path, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Accept", "application/json");
        if (body != null) {
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setFixedLengthStreamingMode(data.length);
            OutputStream out = c.getOutputStream();
            out.write(data);
            out.close();
        }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        byte[] raw = readAll(in);
        c.disconnect();
        String text = new String(raw, StandardCharsets.UTF_8).trim();
        JSONObject json = new JSONObject();
        if (!text.isEmpty()) {
            try {
                json = new JSONObject(text);
            } catch (Throwable t) {
                if (code >= 400) throw new Exception("Support HTTP " + code + ": " + Ui.ellipsize(text, 140));
                throw new Exception("Unexpected response from Support service");
            }
        }
        if (code < 200 || code >= 300) {
            String err = json.optString("error", "");
            if (err.isEmpty()) err = json.optString("message", "");
            if (err.isEmpty()) err = "Support service answered HTTP " + code;
            throw new Exception(err);
        }
        return json;
    }

    private static byte[] readAll(InputStream in) throws Exception {
        if (in == null) return new byte[0];
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }
}
