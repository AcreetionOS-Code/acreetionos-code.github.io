package org.acreetionos.photos;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** Reads the optional Immich provider configured in AcreetionServices over its loopback relay. */
public final class Relay {
    private static final String BASE = "http://127.0.0.1:18765";

    private Relay() {}

    public static JSONObject providers() {
        try {
            return call("GET", "/providers", null, 1200);
        } catch (Exception e) {
            return null;
        }
    }

    public static JSONObject activeProvider(String category) {
        JSONObject all = providers();
        if (all == null) return null;
        JSONObject active = all.optJSONObject("active");
        String activeId = active != null ? active.optString(category, "") : "";
        JSONArray list = all.optJSONArray("providers");
        if (list == null) return null;
        JSONObject fallback = null;
        for (int i = 0; i < list.length(); i++) {
            JSONObject p = list.optJSONObject(i);
            if (p == null) continue;
            if (!activeId.isEmpty() && activeId.equals(p.optString("id", ""))) return p;
            if (fallback == null) {
                JSONArray cats = p.optJSONArray("categories");
                if (cats != null) {
                    for (int k = 0; k < cats.length(); k++) {
                        if (category.equals(cats.optString(k))) {
                            fallback = p;
                            break;
                        }
                    }
                }
            }
        }
        return fallback;
    }

    public static boolean hasKind(JSONObject provider, String kind) {
        if (provider == null) return false;
        JSONArray kinds = provider.optJSONArray("kinds");
        if (kinds == null) return false;
        for (int i = 0; i < kinds.length(); i++) {
            if (kind.equals(kinds.optString(i))) return true;
        }
        return false;
    }

    public static JSONObject secret(String id) {
        try {
            JSONObject body = new JSONObject();
            body.put("id", id);
            return call("POST", "/provider/secret", body, 1200);
        } catch (Exception e) {
            return null;
        }
    }

    private static JSONObject call(String method, String path, JSONObject body, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        if (body != null) {
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            OutputStream out = c.getOutputStream();
            out.write(data);
            out.close();
        }
        InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in == null) return null;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bytes.write(buf, 0, n);
        in.close();
        String text = bytes.toString("UTF-8");
        return text.trim().isEmpty() ? null : new JSONObject(text);
    }
}
