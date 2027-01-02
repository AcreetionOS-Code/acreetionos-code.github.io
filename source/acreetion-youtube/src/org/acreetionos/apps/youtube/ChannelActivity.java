package org.acreetionos.apps.youtube;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native channel page: header info, subscribe/unsubscribe, sortable uploads via official Data API v3. */
public class ChannelActivity extends Activity {
    private String channelId;
    private String channelName;
    private TextView statusView;
    private LinearLayout content;
    private LinearLayout list;
    private final List<Video> videos = new ArrayList<>();
    private YouTubeApi.ChannelInfo info = new YouTubeApi.ChannelInfo();
    private int sortMode = 0;
    private final String[] SORTS = {"Newest", "Oldest", "Most viewed", "Title A\u2013Z"};
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        channelId = getIntent() == null ? "" : getIntent().getStringExtra("channel_id");
        channelName = getIntent() == null ? "" : getIntent().getStringExtra("channel_name");
        if (channelId == null) channelId = "";
        if (channelName == null) channelName = "";
        if (channelId.isEmpty()) { finish(); return; }
        info.id = channelId;
        info.name = channelName;
        buildUi();
        render();
        load();
    }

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
        TextView title = Ui.text(this, "Channel", 17f, Ui.FG, true);
        title.setPadding(Ui.dp(this, 12), 0, 0, 0);
        title.setMaxLines(1);
        header.addView(title);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private void load() {
        statusView.setText("Loading channel…");
        pool.execute(new Runnable() {
            @Override public void run() {
                YouTubeApi.ChannelInfo fetchedInfo = null;
                List<Video> fetched = null;
                String error = null;
                try {
                    fetchedInfo = YouTubeApi.channelInfo(ChannelActivity.this, channelId);
                } catch (Exception e) {
                    error = e.getMessage();
                }
                try {
                    fetched = YouTubeApi.channelVideos(ChannelActivity.this, channelId, 50);
                } catch (Exception e) {
                    if (error == null) error = e.getMessage();
                }
                final YouTubeApi.ChannelInfo fi = fetchedInfo;
                final List<Video> fv = fetched;
                final String ferr = error;
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (fi != null) {
                            if (fi.name != null && !fi.name.isEmpty()) info.name = fi.name;
                            if (fi.description != null) info.description = fi.description;
                            if (fi.thumbUrl != null) info.thumbUrl = fi.thumbUrl;
                            if (fi.customUrl != null) info.customUrl = fi.customUrl;
                            info.subscribers = fi.subscribers;
                            info.videos = fi.videos;
                        }
                        if (fv != null) {
                            videos.clear();
                            videos.addAll(fv);
                        }
                        render();
                        if (videos.isEmpty() && ferr != null) {
                            statusView.setText("Error: " + ferr);
                        }
                    }
                });
            }
        });
    }

    private void sortVideos() {
        Collections.sort(videos, new Comparator<Video>() {
            @Override public int compare(Video a, Video b) {
                if (sortMode == 0) { // newest
                    String da = a.publishedAt == null ? "" : a.publishedAt;
                    String db = b.publishedAt == null ? "" : b.publishedAt;
                    return db.compareTo(da);
                }
                if (sortMode == 1) { // oldest
                    String da = a.publishedAt == null ? "" : a.publishedAt;
                    String db = b.publishedAt == null ? "" : b.publishedAt;
                    return da.compareTo(db);
                }
                if (sortMode == 2) { // most viewed
                    return Long.compare(b.views, a.views);
                }
                String ta = a.title == null ? "" : a.title;
                String tb = b.title == null ? "" : b.title;
                return ta.compareToIgnoreCase(tb);
            }
        });
    }

    private void render() {
        content.removeAllViews();
        // Channel header card
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        card.setBackground(Ui.round(this, Ui.CARD, 12));
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView avatar = new ImageView(this);
        avatar.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackground(Ui.round(this, Ui.CARD2, 32));
        if (info.thumbUrl != null && !info.thumbUrl.isEmpty()) ImgLoader.loadUrl(avatar, info.thumbUrl);
        top.addView(avatar);
        LinearLayout nameCol = new LinearLayout(this);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        nlp.leftMargin = Ui.dp(this, 12);
        nameCol.setLayoutParams(nlp);
        String titleText = info.name == null || info.name.isEmpty() ? (channelName.isEmpty() ? channelId : channelName) : info.name;
        TextView name = Ui.text(this, titleText, 18f, Ui.FG, true);
        name.setMaxLines(2);
        nameCol.addView(name);
        StringBuilder meta = new StringBuilder();
        if (info.subscribers >= 0) meta.append(YouTubeApi.formatCount(info.subscribers)).append(" subscribers");
        if (info.videos >= 0) {
            if (meta.length() > 0) meta.append("  •  ");
            meta.append(YouTubeApi.formatCount(info.videos)).append(" videos");
        }
        if (meta.length() > 0) {
            TextView m = Ui.text(this, meta.toString(), 12.5f, Ui.MUTED, false);
            m.setPadding(0, Ui.dp(this, 3), 0, 0);
            nameCol.addView(m);
        }
        top.addView(nameCol);
        card.addView(top);

        if (info.description != null && !info.description.trim().isEmpty()) {
            String desc = info.description.trim().replace('\n', ' ');
            if (desc.length() > 220) desc = desc.substring(0, 220) + "…";
            TextView dv = Ui.text(this, desc, 12.5f, Ui.MUTED, false);
            dv.setPadding(0, Ui.dp(this, 10), 0, 0);
            card.addView(dv);
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 12);
        actions.setLayoutParams(alp);
        boolean sub = Store.isSubscribed(this, channelId);
        final TextView subBtn = Ui.button(this, sub ? "Subscribed ✓" : "Subscribe", sub);
        subBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean now = Store.toggleChannel(ChannelActivity.this, channelId, info.name);
                Toast.makeText(ChannelActivity.this, now ? "Subscribed (stored on this device)" : "Unsubscribed", Toast.LENGTH_SHORT).show();
                render();
            }
        });
        actions.addView(subBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        View gap = new View(this);
        actions.addView(gap, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        TextView openYt = Ui.button(this, "Open on YouTube", false);
        openYt.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String url = "https://www.youtube.com/channel/" + Uri.encode(channelId);
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Throwable ignored) {}
            }
        });
        actions.addView(openYt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(actions);
        content.addView(card);

        // Sort / count row
        LinearLayout sortRow = new LinearLayout(this);
        sortRow.setOrientation(LinearLayout.HORIZONTAL);
        sortRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        srlp.topMargin = Ui.dp(this, 12);
        srlp.bottomMargin = Ui.dp(this, 4);
        sortRow.setLayoutParams(srlp);
        statusView = Ui.text(this, videos.size() + " uploads • sorted " + SORTS[sortMode] + " • Official YouTube Data API v3", 12.5f, Ui.MUTED, false);
        statusView.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sortRow.addView(statusView);
        TextView sortBtn = Ui.button(this, "Sort: " + SORTS[sortMode] + " ▾", false);
        sortBtn.setTextSize(12.5f);
        sortBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 7), Ui.dp(this, 10), Ui.dp(this, 7));
        sortBtn.setMinHeight(Ui.dp(this, 38));
        sortBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSortDialog(); }
        });
        sortRow.addView(sortBtn);
        content.addView(sortRow);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        content.addView(list);

        if (videos.isEmpty()) {
            TextView empty = Ui.text(this, "No uploads found.", 13f, Ui.MUTED, false);
            empty.setPadding(Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20));
            list.addView(empty);
            return;
        }
        sortVideos();
        for (final Video v : videos) {
            Ui.addVideoCard(this, list, v, new View.OnClickListener() {
                @Override public void onClick(View view) {
                    Intent i = new Intent(ChannelActivity.this, DetailActivity.class);
                    i.putExtra("video_id", v.id);
                    i.putExtra("title", v.title);
                    i.putExtra("channel", v.channel);
                    i.putExtra("channel_id", v.channelId);
                    i.putExtra("description", v.description);
                    i.putExtra("views", v.views);
                    i.putExtra("duration", v.durationSeconds);
                    i.putExtra("duration_text", v.durationText);
                    startActivity(i);
                }
            });
        }
    }

    private void showSortDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Sort channel uploads")
                .setSingleChoiceItems(SORTS, sortMode, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        sortMode = which;
                        dialog.dismiss();
                        render();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
