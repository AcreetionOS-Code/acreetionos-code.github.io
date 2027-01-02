package org.acreetionos.apps.youtube;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native video detail page: official-API metadata, NewPipeExtractor stream choices, Subscribe, related. */
public class DetailActivity extends Activity {
    private String videoId;
    private Video video = new Video();
    private Extractor.StreamResult result;
    private List<Extractor.QualityOption> qualities = new ArrayList<>();
    private int selectedQuality = 0;
    private TextView titleView, metaView, descView, statusView, playBtn, qualityBtn, subBtn, channelBtn;
    private LinearLayout relatedContainer;
    private ImageView thumb;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean loading = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        Intent intent = getIntent();
        videoId = intent == null ? null : intent.getStringExtra("video_id");
        if ((videoId == null || videoId.isEmpty()) && intent != null && intent.getData() != null) {
            videoId = YouTubeApi.parseVideoId(intent.getData().toString());
        }
        if (videoId == null || videoId.isEmpty()) {
            Toast.makeText(this, "No video selected", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        video.id = videoId;
        if (intent != null) {
            video.title = nz(intent.getStringExtra("title"));
            video.channel = nz(intent.getStringExtra("channel"));
            video.channelId = nz(intent.getStringExtra("channel_id"));
            video.description = nz(intent.getStringExtra("description"));
            video.views = intent.getLongExtra("views", -1);
            video.durationSeconds = intent.getLongExtra("duration", -1);
            video.durationText = nz(intent.getStringExtra("duration_text"));
        }
        buildUi();
        refreshFields();
        startExtraction();
    }

    private static String nz(String s) { return s == null ? "" : s; }

    @Override
    protected void onDestroy() {
        pool.shutdownNow();
        super.onDestroy();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
        TextView back = Ui.button(this, "Back", false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        header.addView(back);
        TextView htitle = Ui.text(this, "Acreetion YouTube", 17f, Ui.FG, true);
        htitle.setPadding(Ui.dp(this, 12), 0, 0, 0);
        header.addView(htitle);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 28));

        int screenW = getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 24);
        int thumbH = Math.round(screenW * 9f / 16f);
        android.widget.FrameLayout tf = new android.widget.FrameLayout(this);
        tf.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, thumbH));
        tf.setBackground(Ui.round(this, Ui.CARD2, 10));
        thumb = new ImageView(this);
        thumb.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tf.addView(thumb);
        ImgLoader.load(thumb, videoId);
        body.addView(tf);
        body.addView(Ui.spacer(this, 12));

        titleView = Ui.text(this, "", 19f, Ui.FG, true);
        titleView.setText(video.title.isEmpty() ? "Loading…" : video.title);
        body.addView(titleView);
        body.addView(Ui.spacer(this, 6));

        metaView = Ui.text(this, "", 13f, Ui.MUTED, false);
        body.addView(metaView);
        body.addView(Ui.spacer(this, 12));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        playBtn = Ui.button(this, "▶  Play", true);
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playSelected(); }
        });
        actions.addView(playBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f));
        View gap = new View(this);
        actions.addView(gap, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        qualityBtn = Ui.button(this, "Quality: …", false);
        qualityBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseQuality(); }
        });
        actions.addView(qualityBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(actions);
        body.addView(Ui.spacer(this, 8));

        subBtn = Ui.button(this, "Subscribe", false);
        subBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleSubscribe(); }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        body.addView(subBtn, slp);
        body.addView(Ui.spacer(this, 8));

        channelBtn = Ui.button(this, "View channel", false);
        channelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (video.channelId == null || video.channelId.isEmpty()) {
                    Toast.makeText(DetailActivity.this, "Channel info not ready yet", Toast.LENGTH_SHORT).show();
                    return;
                }
                Intent i = new Intent(DetailActivity.this, ChannelActivity.class);
                i.putExtra("channel_id", video.channelId);
                i.putExtra("channel_name", video.channel);
                startActivity(i);
            }
        });
        LinearLayout.LayoutParams chlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        body.addView(channelBtn, chlp);
        body.addView(Ui.spacer(this, 8));

        statusView = Ui.text(this, "Loading stream options…", 13f, Ui.MUTED, false);
        body.addView(statusView);
        body.addView(Ui.spacer(this, 12));

        descView = Ui.text(this, video.description, 14f, Ui.MUTED, false);
        body.addView(descView);
        body.addView(Ui.spacer(this, 18));

        TextView relTitle = Ui.text(this, "Up next", 16f, Ui.FG, true);
        body.addView(relTitle);
        body.addView(Ui.spacer(this, 8));
        relatedContainer = new LinearLayout(this);
        relatedContainer.setOrientation(LinearLayout.VERTICAL);
        body.addView(relatedContainer);

        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private void refreshFields() {
        titleView.setText(video.title.isEmpty() ? "Loading…" : video.title);
        StringBuilder m = new StringBuilder();
        if (!video.channel.isEmpty()) m.append(video.channel);
        if (video.views >= 0) {
            if (m.length() > 0) m.append("  •  ");
            m.append(YouTubeApi.formatCount(video.views)).append(" views");
        }
        if (video.durationSeconds >= 0) {
            if (m.length() > 0) m.append("  •  ");
            m.append(YouTubeApi.formatDuration(video.durationSeconds));
        }
        metaView.setText(m.toString());
        descView.setText(cleanDescription(video.description));
        boolean sub = Store.isSubscribed(this, video.channelId);
        subBtn.setText(sub ? "Subscribed ✓ (tap to unsubscribe)" : "Subscribe");
        subBtn.setTextColor(sub ? Ui.ACCENT_DARK : Ui.FG);
        subBtn.setBackground(Ui.round(this, sub ? Ui.ACCENT : Ui.CARD2, 10));
        if (channelBtn != null) {
            boolean hasCh = video.channelId != null && !video.channelId.isEmpty();
            channelBtn.setAlpha(hasCh ? 1f : 0.55f);
        }
    }

    private static String cleanDescription(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        try {
            CharSequence cs = android.text.Html.fromHtml(raw, android.text.Html.FROM_HTML_MODE_LEGACY);
            return cs == null ? "" : cs.toString().trim();
        } catch (Throwable ignored) {
            return raw;
        }
    }

    private static String shortQualityLabel(Extractor.QualityOption q) {
        if (q == null) return "";
        if (q.height > 0) return q.height + "p";
        return q.label == null ? "" : q.label;
    }

    private void startExtraction() {
        loading = true;
        playBtn.setAlpha(0.55f);
        statusView.setText("Resolving ad-free streams…");
        pool.execute(new Runnable() {
            @Override public void run() {
                final Extractor.StreamResult r = Extractor.fetch(videoId);
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        loading = false;
                        playBtn.setAlpha(1f);
                        result = r;
                        if (r.error != null) {
                            statusView.setText(r.error);
                            playBtn.setAlpha(0.55f);
                            return;
                        }
                        if (!r.title.isEmpty() && (video.title.isEmpty() || video.title.equals("Loading…"))) video.title = r.title;
                        if (!r.uploader.isEmpty() && video.channel.isEmpty()) video.channel = r.uploader;
                        if (!r.channelId.isEmpty() && video.channelId.isEmpty()) video.channelId = r.channelId;
                        if (!r.description.isEmpty() && video.description.isEmpty()) video.description = r.description;
                        if (r.duration > 0) {
                            video.durationSeconds = r.duration;
                            video.durationText = YouTubeApi.formatDuration(r.duration);
                        }
                        if (r.views >= 0) video.views = r.views;
                        qualities = r.qualities;
                        if (!qualities.isEmpty()) {
                            selectedQuality = Extractor.defaultQualityIndex(qualities);
                        }
                        refreshFields();
                        statusView.setText(qualities.isEmpty() ? "No stream options." : ("Ready • " + qualities.size() + " ad-free stream choices"));
                        if (!qualities.isEmpty()) {
                            qualityBtn.setText("Quality: " + shortQualityLabel(qualities.get(selectedQuality)));
                        }
                        relatedContainer.removeAllViews();
                        if (r.related.isEmpty()) {
                            relatedContainer.addView(Ui.text(DetailActivity.this, "No related videos available.", 13f, Ui.MUTED, false));
                        } else {
                            for (final Video rv : r.related) {
                                Ui.addVideoCard(DetailActivity.this, relatedContainer, rv, new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        Intent i = new Intent(DetailActivity.this, DetailActivity.class);
                                        i.putExtra("video_id", rv.id);
                                        i.putExtra("title", rv.title);
                                        i.putExtra("channel", rv.channel);
                                        i.putExtra("channel_id", rv.channelId);
                                        i.putExtra("description", rv.description);
                                        i.putExtra("views", rv.views);
                                        i.putExtra("duration", rv.durationSeconds);
                                        i.putExtra("duration_text", rv.durationText);
                                        startActivity(i);
                                    }
                                });
                            }
                        }
                    }
                });
            }
        });
    }

    private void chooseQuality() {
        if (qualities == null || qualities.isEmpty()) {
            Toast.makeText(this, loading ? "Still resolving streams…" : "No stream choices available", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] labels = new String[qualities.size()];
        for (int i = 0; i < qualities.size(); i++) labels[i] = qualities.get(i).label;
        new AlertDialog.Builder(this)
                .setTitle("Video quality")
                .setSingleChoiceItems(labels, selectedQuality, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        selectedQuality = which;
                        qualityBtn.setText("Quality: " + shortQualityLabel(qualities.get(which)));
                        dialog.dismiss();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void toggleSubscribe() {
        if (video.channelId == null || video.channelId.isEmpty()) {
            Toast.makeText(this, "Channel info not ready yet", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean nowSub = Store.toggleChannel(this, video.channelId, video.channel);
        Toast.makeText(this, nowSub ? "Subscribed (stored on this device)" : "Unsubscribed", Toast.LENGTH_SHORT).show();
        refreshFields();
    }

    private void playSelected() {
        if (loading) {
            Toast.makeText(this, "Still resolving streams…", Toast.LENGTH_SHORT).show();
            return;
        }
        if (result == null || result.error != null || qualities == null || qualities.isEmpty()) {
            Toast.makeText(this, "No playable stream", Toast.LENGTH_SHORT).show();
            return;
        }
        Extractor.QualityOption q = qualities.get(selectedQuality);
        video.description = cleanDescription(video.description);
        Store.addHistory(this, video);
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("video_url", q.videoUrl);
        i.putExtra("audio_url", q.audioUrl == null ? "" : q.audioUrl);
        i.putExtra("title", video.title == null || video.title.isEmpty() ? "Acreetion YouTube" : video.title);
        i.putExtra("video_id", videoId);
        i.putExtra("quality", q.label);
        i.putExtra("sponsorblock", Store.sponsorBlock(this));
        startActivity(i);
    }
}
