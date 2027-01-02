package org.acreetionos.apps.youtube;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A subscribed channel's latest uploads, loaded through the official YouTube Data API v3. */
public class ChannelActivity extends Activity {
    private String channelId;
    private String channelName;
    private TextView statusView;
    private LinearLayout list;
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
        buildUi();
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
        TextView title = Ui.text(this, channelName.isEmpty() ? "Channel" : channelName, 17f, Ui.FG, true);
        title.setPadding(Ui.dp(this, 12), 0, 0, 0);
        title.setMaxLines(1);
        header.addView(title);
        root.addView(header);

        statusView = Ui.text(this, "Loading uploads…", 13f, Ui.MUTED, false);
        statusView.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 6));
        root.addView(statusView);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 24));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private void load() {
        pool.execute(new Runnable() {
            @Override public void run() {
                try {
                    final List<Video> vids = YouTubeApi.channelVideos(ChannelActivity.this, channelId, 25);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            if (vids.isEmpty()) {
                                statusView.setText("No uploads found.");
                                return;
                            }
                            statusView.setText(vids.size() + " latest uploads • Official YouTube Data API v3");
                            for (final Video v : vids) {
                                Ui.addVideoCard(ChannelActivity.this, list, v, new View.OnClickListener() {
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
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            statusView.setText("Error: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                        }
                    });
                }
            }
        });
    }
}
