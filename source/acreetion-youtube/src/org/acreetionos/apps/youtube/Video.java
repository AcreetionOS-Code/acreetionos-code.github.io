package org.acreetionos.apps.youtube;

import org.json.JSONObject;

/** A video card / detail record used across the native UI. */
public class Video {
    public String id = "";
    public String title = "";
    public String channel = "";
    public String channelId = "";
    public String description = "";
    public String publishedAt = "";
    public String durationText = "";
    public long views = -1;
    public long durationSeconds = -1;

    public Video() {}

    public Video(String id, String title) {
        this.id = id == null ? "" : id;
        this.title = title == null ? "" : title;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("title", title);
            o.put("channel", channel);
            o.put("channelId", channelId);
            o.put("description", description);
            o.put("publishedAt", publishedAt);
            o.put("durationText", durationText);
            o.put("views", views);
            o.put("durationSeconds", durationSeconds);
        } catch (Exception ignored) {}
        return o;
    }

    public static Video fromJson(JSONObject o) {
        Video v = new Video();
        if (o == null) return v;
        v.id = o.optString("id", "");
        v.title = o.optString("title", "");
        v.channel = o.optString("channel", "");
        v.channelId = o.optString("channelId", "");
        v.description = o.optString("description", "");
        v.publishedAt = o.optString("publishedAt", "");
        v.durationText = o.optString("durationText", "");
        v.views = o.optLong("views", -1);
        v.durationSeconds = o.optLong("durationSeconds", -1);
        return v;
    }
}
