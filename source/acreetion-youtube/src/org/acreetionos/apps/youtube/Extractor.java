package org.acreetionos.apps.youtube;

import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** NewPipeExtractor wrapper for ad-free native stream URLs; metadata/search comes from the official API. */
public class Extractor {
    private static boolean initialized = false;

    public static class QualityOption {
        public String label = "";
        public String videoUrl = "";
        public String audioUrl = null;
        public int height = 0;
        public String codec = "";
        public boolean hls = false;
        @Override public String toString() { return label; }
    }

    public static class StreamResult {
        public String title = "";
        public String uploader = "";
        public String channelId = "";
        public String description = "";
        public long duration = -1;
        public long views = -1;
        public List<QualityOption> qualities = new ArrayList<>();
        public List<Video> related = new ArrayList<>();
        public String error = null;
    }

    private static synchronized void init() {
        if (!initialized) {
            NewPipe.init(new DownloaderImpl());
            initialized = true;
        }
    }

    private static int codecScore(String codec) {
        if (codec == null) return 0;
        String c = codec.toLowerCase();
        if (c.startsWith("avc1")) return 3;
        if (c.startsWith("vp9") || c.startsWith("vp09")) return 2;
        if (c.startsWith("av01")) return 1;
        return 0;
    }

    public static StreamResult fetch(String videoId) {
        StreamResult res = new StreamResult();
        try {
            init();
            StreamingService yt = NewPipe.getService("YouTube");
            StreamInfo info = StreamInfo.getInfo(yt, "https://www.youtube.com/watch?v=" + videoId);
            res.title = info.getName() == null ? "" : info.getName();
            res.uploader = info.getUploaderName() == null ? "" : info.getUploaderName();
            res.channelId = extractChannelId(info.getUploaderUrl());
            res.description = info.getDescription() == null ? "" : info.getDescription().content();
            res.duration = info.getDuration();
            res.views = info.getViewCount();

            // Best audio track (highest average bitrate).
            String audioUrl = null;
            int bestAudioBitrate = -1;
            for (AudioStream a : info.getAudioStreams()) {
                if (a.getContent() == null || a.getContent().isEmpty()) continue;
                int br = a.getAverageBitrate() > 0 ? a.getAverageBitrate() : a.getBitrate();
                if (br > bestAudioBitrate) {
                    bestAudioBitrate = br;
                    audioUrl = a.getContent();
                }
            }

            // Choose one video-only stream per height: prefer avc1, then vp9, then av01, then bitrate.
            Map<Integer, VideoStream> byHeight = new HashMap<>();
            for (VideoStream vs : info.getVideoOnlyStreams()) {
                if (vs.getContent() == null || vs.getContent().isEmpty()) continue;
                int h = vs.getHeight();
                if (h <= 0) continue;
                VideoStream cur = byHeight.get(h);
                if (cur == null
                        || codecScore(vs.getCodec()) > codecScore(cur.getCodec())
                        || (codecScore(vs.getCodec()) == codecScore(cur.getCodec()) && vs.getBitrate() > cur.getBitrate())) {
                    byHeight.put(h, vs);
                }
            }
            List<Integer> heights = new ArrayList<>(byHeight.keySet());
            Collections.sort(heights, Collections.reverseOrder());
            for (Integer h : heights) {
                VideoStream vs = byHeight.get(h);
                QualityOption q = new QualityOption();
                q.height = h;
                q.codec = vs.getCodec() == null ? "" : vs.getCodec();
                q.videoUrl = vs.getContent();
                q.audioUrl = audioUrl;
                q.label = h + "p" + (q.codec.startsWith("avc1") ? " • mp4" : q.codec.startsWith("vp9") ? " • webm" : q.codec.startsWith("av01") ? " • av1" : "");
                res.qualities.add(q);
            }

            // Muxed/progressive streams (if the site still provides any).
            for (VideoStream vs : info.getVideoStreams()) {
                if (vs.getContent() == null || vs.getContent().isEmpty()) continue;
                int h = vs.getHeight() > 0 ? vs.getHeight() : 0;
                boolean exists = false;
                for (QualityOption q : res.qualities) {
                    if (!q.hls && q.height == h) { exists = true; break; }
                }
                if (exists) continue;
                QualityOption q = new QualityOption();
                q.height = h;
                q.codec = vs.getCodec() == null ? "" : vs.getCodec();
                q.videoUrl = vs.getContent();
                q.audioUrl = null;
                q.label = (h > 0 ? h + "p" : vs.getResolution()) + " • muxed";
                res.qualities.add(q);
            }

            // Live/HLS stream as a fallback (and preferred for live broadcasts).
            String hls = info.getHlsUrl();
            if (hls != null && !hls.isEmpty() && (info.getStreamType() == StreamType.LIVE_STREAM || res.qualities.isEmpty())) {
                QualityOption q = new QualityOption();
                q.label = "Live / HLS";
                q.videoUrl = hls;
                q.audioUrl = null;
                q.hls = true;
                res.qualities.add(0, q);
            }

            if (res.qualities.isEmpty()) {
                res.error = "No playable streams found for this video.";
            }

            // Related videos.
            try {
                for (InfoItem it : info.getRelatedStreams()) {
                    if (it instanceof StreamInfoItem) {
                        StreamInfoItem r = (StreamInfoItem) it;
                        String id = YouTubeApi.parseVideoId(r.getUrl());
                        if (id == null || id.equals(videoId)) continue;
                        Video v = new Video(id, r.getName() == null ? "" : r.getName());
                        v.channel = r.getUploaderName() == null ? "" : r.getUploaderName();
                        v.channelId = extractChannelId(r.getUploaderUrl());
                        v.views = r.getViewCount();
                        if (r.getDuration() > 0) {
                            v.durationSeconds = r.getDuration();
                            v.durationText = YouTubeApi.formatDuration(r.getDuration());
                        }
                        if (r.getShortDescription() != null) v.description = r.getShortDescription();
                        res.related.add(v);
                        if (res.related.size() >= 12) break;
                    }
                }
            } catch (Throwable ignored) {}
        } catch (Throwable t) {
            res.error = "Stream extraction failed: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
        }
        return res;
    }

    private static final Pattern P_CHANNEL = Pattern.compile("/channel/(UC[A-Za-z0-9_-]+)");
    private static String extractChannelId(String url) {
        if (url == null) return "";
        Matcher m = P_CHANNEL.matcher(url);
        if (m.find()) return m.group(1);
        return "";
    }

    /** Pick a sensible default: best <=1080p, or the lowest available. */
    public static int defaultQualityIndex(List<QualityOption> list) {
        if (list == null || list.isEmpty()) return 0;
        for (int i = 0; i < list.size(); i++) {
            QualityOption q = list.get(i);
            if (!q.hls && q.height > 0 && q.height <= 1080) return i;
        }
        return list.size() - 1;
    }
}
