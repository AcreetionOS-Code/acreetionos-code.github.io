package org.acreetionos.apps.youtube;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Small local preference/subscription/history store. No accounts, no cloud. */
public class Store {
    private static final String PREFS = "acreetion_youtube";

    public static class Channel {
        public String id = "";
        public String name = "";
        public Channel() {}
        public Channel(String id, String name) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String apiKey(Context c) {
        return prefs(c).getString("api_key", "").trim();
    }

    public static void setApiKey(Context c, String key) {
        prefs(c).edit().putString("api_key", key == null ? "" : key.trim()).apply();
    }

    public static String region(Context c) {
        String r = prefs(c).getString("region", "US").trim().toUpperCase();
        return r.length() == 2 ? r : "US";
    }

    public static void setRegion(Context c, String region) {
        String r = region == null ? "US" : region.trim().toUpperCase();
        if (r.length() != 2) r = "US";
        prefs(c).edit().putString("region", r).apply();
    }

    public static boolean sponsorBlock(Context c) {
        return prefs(c).getBoolean("sponsorblock", true);
    }

    public static void setSponsorBlock(Context c, boolean on) {
        prefs(c).edit().putBoolean("sponsorblock", on).apply();
    }

    /** Saved playback position (seconds) for a YouTube video, VLC-style resume. */
    public static double getPosition(Context c, String videoId) {
        if (videoId == null || videoId.isEmpty()) return 0;
        try {
            return Double.parseDouble(prefs(c).getString("pos_" + videoId, "0"));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static void setPosition(Context c, String videoId, double seconds, double duration) {
        if (videoId == null || videoId.isEmpty()) return;
        try {
            if (seconds < 5 || duration <= 0 || seconds > duration - 8) {
                prefs(c).edit().remove("pos_" + videoId).apply();
            } else {
                prefs(c).edit().putString("pos_" + videoId, Double.toString(seconds)).apply();
            }
        } catch (Throwable ignored) {}
    }

    public static List<Channel> channels(Context c) {
        List<Channel> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString("channels", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Channel ch = new Channel(o.optString("id", ""), o.optString("name", ""));
                if (!ch.id.isEmpty()) out.add(ch);
            }
        } catch (Exception ignored) {}
        return out;
    }

    private static void saveChannels(Context c, List<Channel> list) {
        JSONArray arr = new JSONArray();
        for (Channel ch : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", ch.id);
                o.put("name", ch.name);
                arr.put(o);
            } catch (Exception ignored) {}
        }
        prefs(c).edit().putString("channels", arr.toString()).apply();
    }

    public static boolean isSubscribed(Context c, String channelId) {
        if (channelId == null || channelId.isEmpty()) return false;
        for (Channel ch : channels(c)) {
            if (channelId.equals(ch.id)) return true;
        }
        return false;
    }

    public static boolean toggleChannel(Context c, String channelId, String name) {
        if (channelId == null || channelId.isEmpty()) return false;
        List<Channel> list = channels(c);
        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (channelId.equals(list.get(i).id)) {
                list.remove(i);
                removed = true;
            }
        }
        if (!removed) list.add(0, new Channel(channelId, name));
        saveChannels(c, list);
        return !removed;
    }

    public static List<Video> history(Context c) {
        List<Video> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString("history", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) {
                    Video v = Video.fromJson(o);
                    if (!v.id.isEmpty()) out.add(v);
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    public static void addHistory(Context c, Video v) {
        if (v == null || v.id == null || v.id.isEmpty()) return;
        List<Video> list = history(c);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (v.id.equals(list.get(i).id)) list.remove(i);
        }
        list.add(0, v);
        while (list.size() > 60) list.remove(list.size() - 1);
        JSONArray arr = new JSONArray();
        for (Video item : list) arr.put(item.toJson());
        prefs(c).edit().putString("history", arr.toString()).apply();
    }
}
