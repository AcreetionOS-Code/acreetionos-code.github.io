package org.acreetionos.apps.youtube;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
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

/** Native Acreetion YouTube home: official Data API v3 discovery, YouTube account subscriptions, local history. */
public class MainActivity extends Activity {
    private EditText searchBox;
    private TextView statusView;
    private LinearLayout listContainer;
    private TextView tabPopular, tabSubs, tabHistory;
    private TextView loadMoreBtn;
    private String section = "";
    private String nextToken = null;
    private String lastQuery = null;
    private int loadGen = 0;
    private boolean lastOAuthConnected = false;
    private List<YouTubeApi.Channel> allSubscriptions = new ArrayList<>();
    private int subsShown = 0;
    private int subSortMode = 0;
    private TextView subsMoreBtn = null;
    private final String[] SUB_SORTS = {"A–Z", "Z–A", "Newest subscribed", "Oldest subscribed"};
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        buildUi();
        lastOAuthConnected = OAuth.isConnected(this);
        if (!hasApiAccess()) {
            showMessage("Add your official YouTube Data API v3 key or connect your YouTube account in Settings to browse YouTube. You can also paste a YouTube link or 11-character video ID in the search box.");
            List<Video> hist = Store.history(this);
            if (!hist.isEmpty()) {
                statusView.setText("Recent history (add an API key or connect YouTube in Settings)");
                for (Video v : hist) addCard(v);
            }
        } else {
            loadSection("popular");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean connected = OAuth.isConnected(this);
        // If the user just added an API key or connected their YouTube account, leave the welcome state.
        if (section.isEmpty() && hasApiAccess()) {
            loadSection("popular");
        } else if ("subs".equals(section) && connected != lastOAuthConnected) {
            // Reconnects/disconnects in Settings should refresh the subscription list source.
            loadSection("subs");
        }
        lastOAuthConnected = connected;
    }

    private boolean hasApiAccess() {
        return !Store.apiKey(this).isEmpty() || OAuth.isConnected(this);
    }

    @Override
    protected void onDestroy() {
        pool.shutdownNow();
        super.onDestroy();
    }

    private LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 4));
        TextView logo = Ui.text(this, "▶  Acreetion YouTube", 19f, Ui.FG, true);
        logo.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        header.addView(logo, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView settings = Ui.button(this, "Settings", false);
        settings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        header.addView(settings);
        root.addView(header);

        // Search row
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        searchBox = new EditText(this);
        searchBox.setHint("Search YouTube or paste a video link / ID");
        searchBox.setTextSize(15f);
        searchBox.setTextColor(Ui.FG);
        searchBox.setHintTextColor(Ui.MUTED);
        searchBox.setSingleLine(true);
        searchBox.setInputType(InputType.TYPE_CLASS_TEXT);
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchBox.setBackground(Ui.roundStroke(this, Ui.CARD, Ui.CARD2, 10));
        searchBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        searchBox.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                doSearch();
                return true;
            }
        });
        searchRow.addView(searchBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        View gap = new View(this);
        searchRow.addView(gap, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        TextView searchBtn = Ui.button(this, "Search", true);
        searchBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doSearch(); }
        });
        searchRow.addView(searchBtn);
        root.addView(searchRow);

        // Tabs
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        tabPopular = makeTab("Popular", "popular");
        tabSubs = makeTab("Subscriptions", "subs");
        tabHistory = makeTab("History", "history");
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.rightMargin = Ui.dp(this, 6);
        tabs.addView(tabPopular, tlp);
        LinearLayout.LayoutParams tlp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp2.rightMargin = Ui.dp(this, 6);
        tabs.addView(tabSubs, tlp2);
        tabs.addView(tabHistory, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(tabs);

        statusView = Ui.text(this, "", 13f, Ui.MUTED, false);
        statusView.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 4));
        root.addView(statusView);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 24));
        scroll.addView(listContainer);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        updateTabs();
    }

    private TextView makeTab(String label, final String sec) {
        TextView t = Ui.button(this, label, false);
        t.setTextSize(13.5f);
        t.setPadding(Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10));
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (sec.equals("popular") && !hasApiAccess()) {
                    toast("Add your YouTube Data API key or connect your YouTube account in Settings");
                    return;
                }
                loadSection(sec);
            }
        });
        return t;
    }

    private void updateTabs() {
        TextView[] tabs = new TextView[]{tabPopular, tabSubs, tabHistory};
        String[] secs = new String[]{"popular", "subs", "history"};
        for (int i = 0; i < tabs.length; i++) {
            boolean sel = secs[i].equals(section);
            tabs[i].setTextColor(sel ? Ui.ACCENT_DARK : Ui.FG);
            tabs[i].setBackground(Ui.round(this, sel ? Ui.ACCENT : Ui.CARD2, 10));
        }
    }

    private void doSearch() {
        String q = searchBox.getText() == null ? "" : searchBox.getText().toString().trim();
        if (q.isEmpty()) return;
        String vid = YouTubeApi.parseVideoId(q);
        if (vid != null && (q.contains("youtu") || q.matches("[A-Za-z0-9_-]{11}"))) {
            hideKeyboard();
            openVideo(new Video(vid, ""));
            return;
        }
        if (!hasApiAccess()) {
            toast("Add your YouTube Data API key or connect your YouTube account in Settings to search");
            return;
        }
        hideKeyboard();
        lastQuery = q;
        nextToken = null;
        section = "search";
        updateTabs();
        loadSearch(q, null, false);
    }

    private void hideKeyboard() {
        try {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                    getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && getCurrentFocus() != null) imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        } catch (Throwable ignored) {}
    }

    private void clearList() {
        listContainer.removeAllViews();
        loadMoreBtn = null;
        subsMoreBtn = null;
    }

    private void showMessage(String msg) {
        clearList();
        statusView.setText("");
        TextView t = Ui.text(this, msg, 15f, Ui.MUTED, false);
        t.setPadding(Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20));
        listContainer.addView(t);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void loadSection(String sec) {
        section = sec;
        nextToken = null;
        lastQuery = null;
        updateTabs();
        clearList();
        if ("history".equals(sec)) {
            List<Video> hist = Store.history(this);
            if (hist.isEmpty()) {
                showMessage("No watch history yet.");
            } else {
                statusView.setText("Recent history • " + hist.size());
                for (Video v : hist) addCard(v);
            }
            return;
        }
        if ("subs".equals(sec)) {
            loadSubsSection();
            return;
        }
        // popular
        loadPopular(null, false);
    }

    private void loadPopular(final String token, final boolean append) {
        final int gen = ++loadGen;
        if (!append) {
            clearList();
            statusView.setText("Loading Popular…");
        }
        pool.execute(new Runnable() {
            @Override public void run() {
                try {
                    final YouTubeApi.Page page = YouTubeApi.popular(MainActivity.this, token);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (gen != loadGen || isFinishing()) return;
                            statusView.setText("Popular • Official YouTube Data API v3");
                            if (!append) clearList(); else removeLoadMore();
                            for (Video v : page.videos) addCard(v);
                            nextToken = page.nextToken;
                            addLoadMoreIfNeeded("popular");
                            if (page.videos.isEmpty()) showMessage("No videos returned.");
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (gen != loadGen || isFinishing()) return;
                            statusView.setText("Error: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                        }
                    });
                }
            }
        });
    }

    private void loadSearch(final String query, final String token, final boolean append) {
        final int gen = ++loadGen;
        if (!append) {
            clearList();
            statusView.setText("Searching…");
        }
        pool.execute(new Runnable() {
            @Override public void run() {
                try {
                    final YouTubeApi.Page page = YouTubeApi.search(MainActivity.this, query, token);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (gen != loadGen || isFinishing()) return;
                            statusView.setText("Results for “" + query + "” • Official YouTube Data API v3");
                            if (!append) clearList(); else removeLoadMore();
                            for (Video v : page.videos) addCard(v);
                            nextToken = page.nextToken;
                            addLoadMoreIfNeeded("search");
                            if (page.videos.isEmpty()) showMessage("No results.");
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (gen != loadGen || isFinishing()) return;
                            statusView.setText("Error: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                        }
                    });
                }
            }
        });
    }

    private void loadSubsSection() {
        if (OAuth.isConnected(this)) {
            loadYouTubeSubscriptions();
            return;
        }
        List<Store.Channel> channels = Store.channels(this);
        if (channels.isEmpty()) {
            showMessage("No subscriptions yet.\n\nConnect your YouTube account in Settings to load your real YouTube subscription list here, or tap “Subscribe” on a channel inside the app to save local subscriptions. Local subscriptions update the newest uploads via the official Data API key.");
            return;
        }
        statusView.setText("Local subscriptions • connect YouTube in Settings to use your YouTube account list");
        loadSubscriptions(channels);
    }

    /** Loads the signed-in user's real subscription list from YouTube (OAuth read-only, official Data API v3). */
    private void loadYouTubeSubscriptions() {
        final int gen = ++loadGen;
        statusView.setText("Loading your YouTube subscriptions…");
        pool.execute(new Runnable() {
            @Override public void run() {
                try {
                    final List<YouTubeApi.Channel> channels = YouTubeApi.subscriptions(MainActivity.this);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (gen != loadGen || isFinishing() || isDestroyed()) return;
                            clearList();
                            if (channels.isEmpty()) {
                                statusView.setText("YouTube subscriptions");
                                showMessage("No subscriptions returned from this YouTube account.");
                                return;
                            }
                            allSubscriptions = channels;
                            subsShown = 0;
                            renderYouTubeSubscriptions();
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (gen != loadGen || isFinishing() || isDestroyed()) return;
                            showMessage("Could not load your YouTube subscriptions:\n\n"
                                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())
                                    + "\n\nOpen Settings to connect or reconnect your YouTube account.");
                        }
                    });
                }
            }
        });
    }

    /** Sort and render the signed-in user's subscription channels with a sort control. */
    private void renderYouTubeSubscriptions() {
        if (allSubscriptions.isEmpty()) {
            statusView.setText("YouTube subscriptions");
            showMessage("No subscriptions returned from this YouTube account.");
            return;
        }
        Collections.sort(allSubscriptions, new Comparator<YouTubeApi.Channel>() {
            @Override public int compare(YouTubeApi.Channel a, YouTubeApi.Channel b) {
                String na = a.name == null ? "" : a.name;
                String nb = b.name == null ? "" : b.name;
                if (subSortMode == 0) return na.compareToIgnoreCase(nb);
                if (subSortMode == 1) return nb.compareToIgnoreCase(na);
                String da = a.publishedAt == null ? "" : a.publishedAt;
                String db = b.publishedAt == null ? "" : b.publishedAt;
                if (subSortMode == 2) {
                    int c = db.compareTo(da);
                    return c != 0 ? c : na.compareToIgnoreCase(nb);
                }
                int c = da.compareTo(db);
                return c != 0 ? c : na.compareToIgnoreCase(nb);
            }
        });
        statusView.setText("Your YouTube subscriptions • " + allSubscriptions.size()
                + " channels • sorted " + SUB_SORTS[subSortMode] + " • Official YouTube Data API v3 (read-only)");
        clearList();
        subsShown = 0;
        LinearLayout sortRow = new LinearLayout(this);
        sortRow.setOrientation(LinearLayout.HORIZONTAL);
        sortRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        srlp.bottomMargin = Ui.dp(this, 6);
        sortRow.setLayoutParams(srlp);
        TextView count = Ui.text(this, allSubscriptions.size() + " subscribed channels", 12.5f, Ui.MUTED, false);
        sortRow.addView(count, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView sortBtn = Ui.button(this, "Sort: " + SUB_SORTS[subSortMode] + " ▾", false);
        sortBtn.setTextSize(12.5f);
        sortBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 7), Ui.dp(this, 10), Ui.dp(this, 7));
        sortBtn.setMinHeight(Ui.dp(this, 38));
        sortBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSubSortDialog(); }
        });
        sortRow.addView(sortBtn);
        listContainer.addView(sortRow);
        appendSubscriptionChunk();
    }

    private void showSubSortDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Sort subscriptions")
                .setSingleChoiceItems(SUB_SORTS, subSortMode, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        subSortMode = which;
                        dialog.dismiss();
                        if (!allSubscriptions.isEmpty()) renderYouTubeSubscriptions();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Render subscribed channels in chunks so huge subscription lists stay fast and light. */
    private void appendSubscriptionChunk() {
        if (subsMoreBtn != null) {
            listContainer.removeView(subsMoreBtn);
            subsMoreBtn = null;
        }
        int end = Math.min(allSubscriptions.size(), subsShown + 60);
        for (int i = subsShown; i < end; i++) {
            final YouTubeApi.Channel ch = allSubscriptions.get(i);
            Ui.addChannelCard(this, listContainer, ch, new View.OnClickListener() {
                @Override public void onClick(View view) {
                    Intent i = new Intent(MainActivity.this, ChannelActivity.class);
                    i.putExtra("channel_id", ch.id);
                    i.putExtra("channel_name", ch.name);
                    startActivity(i);
                }
            });
        }
        subsShown = end;
        int remaining = allSubscriptions.size() - subsShown;
        if (remaining > 0) {
            TextView b = Ui.button(this, "Show more subscriptions (" + remaining + " remaining)", false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 4);
            lp.bottomMargin = Ui.dp(this, 12);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { appendSubscriptionChunk(); }
            });
            subsMoreBtn = b;
            listContainer.addView(b);
        }
    }

    private void loadSubscriptions(final List<Store.Channel> channels) {
        final int gen = ++loadGen;
        statusView.setText("Loading subscriptions…");
        pool.execute(new Runnable() {
            @Override public void run() {
                final List<Video> all = new ArrayList<>();
                String lastErr = null;
                int count = 0;
                for (Store.Channel ch : channels) {
                    if (count++ >= 12) break;
                    try {
                        List<Video> vids = YouTubeApi.channelVideos(MainActivity.this, ch.id, 6);
                        all.addAll(vids);
                    } catch (Exception e) {
                        lastErr = e.getMessage();
                    }
                }
                Collections.sort(all, new Comparator<Video>() {
                    @Override public int compare(Video a, Video b) {
                        String x = a.publishedAt == null ? "" : a.publishedAt;
                        String y = b.publishedAt == null ? "" : b.publishedAt;
                        return y.compareTo(x);
                    }
                });
                final String err = lastErr;
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (gen != loadGen || isFinishing()) return;
                        clearList();
                        if (all.isEmpty()) {
                            showMessage(err == null ? "No uploads found." : "Error: " + err);
                            return;
                        }
                        statusView.setText("Subscriptions • " + all.size() + " recent uploads • Official YouTube Data API v3");
                        for (int i = 0; i < all.size() && i < 60; i++) addCard(all.get(i));
                    }
                });
            }
        });
    }

    private void removeLoadMore() {
        if (loadMoreBtn != null) {
            listContainer.removeView(loadMoreBtn);
            loadMoreBtn = null;
        }
    }

    private void addLoadMoreIfNeeded(final String kind) {
        if (nextToken == null || nextToken.isEmpty()) return;
        final String token = nextToken;
        nextToken = null;
        TextView b = Ui.button(this, "Load more", false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 6);
        lp.bottomMargin = Ui.dp(this, 12);
        b.setLayoutParams(lp);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if ("search".equals(kind) && lastQuery != null) loadSearch(lastQuery, token, true);
                else loadPopular(token, true);
            }
        });
        loadMoreBtn = b;
        listContainer.addView(b);
    }

    private void addCard(final Video v) {
        Ui.addVideoCard(this, listContainer, v, new View.OnClickListener() {
            @Override public void onClick(View view) { openVideo(v); }
        });
    }

    private void openVideo(Video v) {
        Intent i = new Intent(this, DetailActivity.class);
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
}
