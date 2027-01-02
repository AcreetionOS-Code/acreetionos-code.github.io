package org.acreetionos.photos;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Cloud tab: native Immich connection, timeline, albums and uploads. */
public final class CloudTab extends FrameLayout {
    public static boolean needsRefresh = false;

    private final MainActivity host;
    private final ImmichClient client;

    private final ScrollView loginScroll;
    private Ui.MaterialField loginServer;
    private Ui.MaterialField loginKey;
    private TextView loginStatus;
    private TextView connectButton;
    private boolean connecting = false;

    private final LinearLayout libraryRoot;
    private TextView headerServer;
    private TextView headerSource;
    private TextView chipTimeline;
    private TextView chipAlbums;
    private final TimelineView timeline;
    private boolean timelineAttachedToContent = false;
    private FrameLayout contentArea;
    private LinearLayout albumsContainer;
    private ListView albumsList;
    private LinearLayout albumsEmpty;
    private AlbumsAdapter albumsAdapter;
    private final List<ImmichClient.Album> albums = new ArrayList<ImmichClient.Album>();

    private final LinearLayout busyOverlay;
    private final ProgressBar busyBar;
    private final TextView busyText;
    private Runnable busyCancel;
    private boolean busyVisible;

    private final List<PhotoItem> cloudItems = new ArrayList<PhotoItem>();
    private final HashSet<String> seenIds = new HashSet<String>();
    private int nextPage = 1;
    private boolean timelineLoading = false;
    private boolean timelineHasMore = true;
    private boolean timelineLoadedOnce = false;
    private boolean timelineMode = true;

    private boolean albumsLoaded = false;
    private boolean albumsLoading = false;
    private boolean uploading = false;

    public CloudTab(MainActivity a) {
        super(a);
        this.host = a;
        this.client = new ImmichClient(a);
        setBackgroundColor(UiTheme.c.bg);

        timeline = new TimelineView(a);
        timeline.setImmichClient(client);

        loginScroll = new ScrollView(a);
        loginScroll.setFillViewport(true);
        loginScroll.setBackgroundColor(UiTheme.c.bg);
        buildLogin();
        addView(loginScroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        libraryRoot = new LinearLayout(a);
        libraryRoot.setOrientation(LinearLayout.VERTICAL);
        buildLibrary();
        libraryRoot.setVisibility(GONE);
        addView(libraryRoot, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        busyOverlay = new LinearLayout(a);
        busyOverlay.setOrientation(LinearLayout.VERTICAL);
        busyOverlay.setGravity(Gravity.CENTER);
        busyOverlay.setBackgroundColor(0x99000000);
        busyOverlay.setClickable(true);
        LinearLayout busyCard = Ui.card(a);
        busyCard.setGravity(Gravity.CENTER_HORIZONTAL);
        busyCard.setPadding(Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 24));
        busyBar = new ProgressBar(a);
        busyCard.addView(busyBar);
        busyText = Ui.text(a, "", 14, UiTheme.c.onSurface, true);
        busyText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams btlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        btlp.topMargin = Ui.dp(a, 14);
        busyCard.addView(busyText, btlp);
        busyOverlay.addView(busyCard, new LinearLayout.LayoutParams(Ui.dp(a, 240), LayoutParams.WRAP_CONTENT));
        addView(busyOverlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        busyOverlay.setVisibility(GONE);
    }

    private void buildLogin() {
        Context c = getContext();
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(Ui.dp(c, 20), Ui.dp(c, 16), Ui.dp(c, 20), Ui.dp(c, 28));

        LinearLayout card = Ui.card(c);
        card.setPadding(Ui.dp(c, 22), Ui.dp(c, 24), Ui.dp(c, 22), Ui.dp(c, 24));
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.addView(Ui.iconView(c, R.drawable.ic_cloud, UiTheme.c.primary, 56));
        TextView title = Ui.text(c, "Connect your Immich library", 22, UiTheme.c.onSurface, true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        card.addView(title, tlp);
        TextView body = Ui.text(c, "Your photos stay on your own Immich server. Acreetion Photos talks to it directly and natively -- no browser, no web wrapper, no Google account.", 14, UiTheme.c.onSurfaceVariant, false);
        body.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 8);
        blp.bottomMargin = Ui.dp(c, 8);
        card.addView(body, blp);

        loginServer = Ui.field(c, "Server address", "https://photos.example.com", "", false);
        card.addView(loginServer);
        loginKey = Ui.field(c, "Immich API key", "Paste an API key from Immich", "", true);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        klp.topMargin = Ui.dp(c, 12);
        card.addView(loginKey, klp);

        loginStatus = Ui.text(c, "", 13, UiTheme.c.error, false);
        loginStatus.setVisibility(GONE);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(c, 10);
        card.addView(loginStatus, slp);

        connectButton = Ui.filledButton(c, "Connect");
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cblp.topMargin = Ui.dp(c, 12);
        card.addView(connectButton, cblp);
        connectButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { connect(); }
        });

        TextView keyHelp = Ui.textButton(c, "Open account settings on my server", UiTheme.c.primary);
        LinearLayout.LayoutParams khlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        khlp.topMargin = Ui.dp(c, 4);
        khlp.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(keyHelp, khlp);
        keyHelp.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { openAccountSettings(); }
        });

        TextView how = Ui.text(c, "In Immich: Account Settings \u2192 API Keys \u2192 New API Key. The key is encrypted on this phone with Android Keystore. If Immich is already set up in AcreetionServices, Photos picks it up automatically.", 12, UiTheme.c.onSurfaceVariant, false);
        how.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(c, 14);
        card.addView(how, hlp);
        wrap.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        loginScroll.addView(wrap, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void buildLibrary() {
        Context c = getContext();
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackground(Ui.rounded(UiTheme.c.container, 20, c));
        header.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hlp.setMargins(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 4));
        header.setLayoutParams(hlp);
        header.addView(Ui.iconView(c, R.drawable.ic_cloud, UiTheme.c.primary, 28));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        headerServer = Ui.text(c, "", 15, UiTheme.c.onSurface, true);
        headerServer.setSingleLine(true);
        headerServer.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(headerServer);
        headerSource = Ui.text(c, "", 12, UiTheme.c.onSurfaceVariant, false);
        words.addView(headerSource);
        LinearLayout.LayoutParams wslp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        wslp.leftMargin = Ui.dp(c, 12);
        header.addView(words, wslp);
        header.addView(Ui.iconButton(c, R.drawable.ic_refresh, UiTheme.c.onSurfaceVariant, 44, "Refresh",
                new OnClickListener() {
                    @Override public void onClick(View v) { reloadLibrary(); }
                }));
        header.addView(Ui.iconButton(c, R.drawable.ic_more, UiTheme.c.onSurfaceVariant, 44, "More",
                new OnClickListener() {
                    @Override public void onClick(View v) { showMenu(v); }
                }));
        libraryRoot.addView(header);

        LinearLayout tabsRow = new LinearLayout(c);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setPadding(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 2));
        chipTimeline = Ui.chip(c, "Timeline", true);
        chipAlbums = Ui.chip(c, "Albums", false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        clp.rightMargin = Ui.dp(c, 8);
        tabsRow.addView(chipTimeline, clp);
        tabsRow.addView(chipAlbums, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        chipTimeline.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { setTimelineMode(true); }
        });
        chipAlbums.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { setTimelineMode(false); }
        });
        libraryRoot.addView(tabsRow);

        contentArea = new FrameLayout(c);
        libraryRoot.addView(contentArea, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        timeline.setEmptyState("No photos on this server", "Photos and videos in your Immich library will appear here.", "Refresh");
        timeline.setListener(new TimelineView.Listener() {
            @Override public void onOpen(List<PhotoItem> items, int index) { host.openViewer(items, index); }
            @Override public void onEndReached() { loadMore(); }
            @Override public void onEmptyAction() { loadTimelineReset(); }
        });
        contentArea.addView(timeline, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        albumsContainer = new LinearLayout(c);
        albumsContainer.setOrientation(LinearLayout.VERTICAL);
        albumsList = new ListView(c);
        albumsList.setDivider(null);
        albumsList.setDividerHeight(0);
        albumsList.setSelector(android.R.color.transparent);
        albumsList.setClipToPadding(false);
        albumsList.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 20));
        albumsList.setVerticalScrollBarEnabled(false);
        albumsAdapter = new AlbumsAdapter();
        albumsList.setAdapter(albumsAdapter);
        albumsContainer.addView(albumsList, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        albumsEmpty = new LinearLayout(c);
        albumsEmpty.setOrientation(LinearLayout.VERTICAL);
        albumsEmpty.setGravity(Gravity.CENTER);
        albumsEmpty.setPadding(Ui.dp(c, 28), Ui.dp(c, 28), Ui.dp(c, 28), Ui.dp(c, 28));
        albumsEmpty.addView(Ui.iconView(c, R.drawable.ic_albums, UiTheme.c.primary, 56));
        TextView et = Ui.text(c, "No albums on this server", 20, UiTheme.c.onSurface, true);
        et.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams etlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        etlp.topMargin = Ui.dp(c, 12);
        albumsEmpty.addView(et, etlp);
        TextView eb = Ui.text(c, "Albums you create in Immich will appear here.", 14, UiTheme.c.onSurfaceVariant, false);
        eb.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams eblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        eblp.topMargin = Ui.dp(c, 6);
        albumsEmpty.addView(eb, eblp);
        albumsContainer.addView(albumsEmpty, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        albumsContainer.setVisibility(GONE);
        contentArea.addView(albumsContainer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    private void connect() {
        if (connecting) return;
        final String server = loginServer.value();
        final String key = loginKey.value();
        if (server.isEmpty()) {
            showLoginError("Enter your Immich server address");
            return;
        }
        if (key.isEmpty()) {
            showLoginError("Paste your Immich API key");
            return;
        }
        connecting = true;
        connectButton.setEnabled(false);
        connectButton.setText("Connecting\u2026");
        loginStatus.setVisibility(GONE);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    ImmichClient.verify(server, key);
                    client.save(server, key);
                    post(new Runnable() {
                        @Override public void run() {
                            if (!isAttachedToWindow()) return;
                            connecting = false;
                            connectButton.setEnabled(true);
                            connectButton.setText("Connect");
                            loginKey.input.setText("");
                            Toast.makeText(getContext(), "Connected to Immich", Toast.LENGTH_SHORT).show();
                            onCredentialsChanged();
                        }
                    });
                } catch (final Throwable t) {
                    post(new Runnable() {
                        @Override public void run() {
                            if (!isAttachedToWindow()) return;
                            connecting = false;
                            connectButton.setEnabled(true);
                            connectButton.setText("Connect");
                            showLoginError(t.getMessage() == null ? "Could not connect" : t.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private void showLoginError(String message) {
        loginStatus.setText(message);
        loginStatus.setVisibility(VISIBLE);
    }

    private void openAccountSettings() {
        String raw = loginServer.value();
        String s = ImmichClient.normalizeServer(raw);
        if (s.isEmpty() || !s.startsWith("https://")) {
            showLoginError("Enter your https:// server address first");
            return;
        }
        try {
            getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(s + "/user-settings")));
        } catch (Throwable t) {
            Toast.makeText(getContext(), "No browser available", Toast.LENGTH_SHORT).show();
        }
    }

    private String hostLabel(String server) {
        String s = server;
        if (s.startsWith("https://")) s = s.substring(8);
        else if (s.startsWith("http://")) s = s.substring(7);
        return s;
    }

    private void updateHeader() {
        if (!client.isConnected()) return;
        headerServer.setText(hostLabel(client.server()));
        headerSource.setText("Connected \u00B7 " + client.source());
    }

    /** Called when returning to the tab or after Settings changes credentials. */
    public void onResumeRefresh() {
        client.reload();
        if (!client.isConnected()) {
            showLogin();
            return;
        }
        boolean showLibrary = libraryRoot.getVisibility() != VISIBLE;
        updateHeader();
        if (showLibrary) {
            showLibrary();
            loadTimelineReset();
        } else if (needsRefresh || !timelineLoadedOnce) {
            loadTimelineReset();
        } else if (!timelineMode && !albumsLoaded) {
            loadAlbums();
        }
        needsRefresh = false;
    }

    public void onCredentialsChanged() {
        client.reload();
        if (client.isConnected()) {
            updateHeader();
            showLibrary();
            loadTimelineReset();
            host.onCloudStateChanged();
        } else {
            showLogin();
            host.onCloudStateChanged();
        }
    }

    private void showLogin() {
        loginScroll.setVisibility(VISIBLE);
        libraryRoot.setVisibility(GONE);
        if (loginServer != null && loginServer.value().isEmpty() && !client.server().isEmpty()) {
            loginServer.input.setText(client.server());
        }
        host.onCloudStateChanged();
    }

    private void showLibrary() {
        loginScroll.setVisibility(GONE);
        libraryRoot.setVisibility(VISIBLE);
        host.onCloudStateChanged();
    }

    private void reloadLibrary() {
        if (!client.isConnected()) {
            showLogin();
            return;
        }
        updateHeader();
        if (timelineMode) loadTimelineReset();
        else {
            albumsLoaded = false;
            loadAlbums();
        }
    }

    public void disconnect() {
        client.disconnect();
        if (loginKey != null) loginKey.input.setText("");
        if (loginStatus != null) loginStatus.setVisibility(GONE);
        timelineLoadedOnce = false;
        albumsLoaded = false;
        timelineHasMore = true;
        cloudItems.clear();
        seenIds.clear();
        albums.clear();
        albumsAdapter.notifyDataSetChanged();
        timeline.setItems(new ArrayList<PhotoItem>());
        showLogin();
        host.onCloudStateChanged();
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(getContext(), anchor);
        menu.getMenu().add("Refresh");
        menu.getMenu().add("Upload from device");
        menu.getMenu().add("Open Immich website");
        menu.getMenu().add("Disconnect");
        menu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override public boolean onMenuItemClick(MenuItem item) {
                String title = String.valueOf(item.getTitle());
                if ("Refresh".equals(title)) reloadLibrary();
                else if ("Upload from device".equals(title)) host.pickFilesForUpload();
                else if ("Open Immich website".equals(title)) {
                    try {
                        getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(client.server())));
                    } catch (Throwable t) {
                        Toast.makeText(getContext(), "No browser available", Toast.LENGTH_SHORT).show();
                    }
                } else if ("Disconnect".equals(title)) disconnect();
                return true;
            }
        });
        menu.show();
    }

    private void setTimelineMode(boolean timelineMode) {
        this.timelineMode = timelineMode;
        Ui.setChipStyle(chipTimeline, getContext(), timelineMode);
        Ui.setChipStyle(chipAlbums, getContext(), !timelineMode);
        timeline.setVisibility(timelineMode ? VISIBLE : GONE);
        albumsContainer.setVisibility(timelineMode ? GONE : VISIBLE);
        if (!timelineMode && !albumsLoaded) loadAlbums();
        host.onCloudStateChanged();
    }

    public boolean isConnected() {
        return client != null && client.isConnected();
    }

    public boolean showFab() {
        return client.isConnected() && timelineMode && libraryRoot.getVisibility() == VISIBLE;
    }

    public boolean isTimelineMode() {
        return timelineMode;
    }

    public ImmichClient client() {
        return client;
    }

    private void loadTimelineReset() {
        if (!client.isConnected() || timelineLoading) return;
        cloudItems.clear();
        seenIds.clear();
        nextPage = 1;
        timelineHasMore = true;
        timelineLoadedOnce = true;
        timeline.setEmptyState("No photos on this server", "Photos and videos in your Immich library will appear here.", "Refresh");
        timeline.setItems(cloudItems);
        timeline.setLoading(true);
        timelineLoading = true;
        requestTimelinePage(1);
    }

    private void loadMore() {
        if (!timelineMode || timelineLoading || !timelineHasMore || !client.isConnected()) return;
        timelineLoading = true;
        timeline.setLoading(true);
        requestTimelinePage(nextPage);
    }

    private void requestTimelinePage(final int page) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final ImmichClient.Page p = client.searchPage(page);
                    post(new Runnable() {
                        @Override public void run() {
                            if (!isAttachedToWindow()) return;
                            timelineLoading = false;
                            for (PhotoItem it : p.items) {
                                if (seenIds.add(it.remoteId)) cloudItems.add(it);
                            }
                            if (p.nextPage > page && p.nextPage != page) {
                                nextPage = p.nextPage;
                                timelineHasMore = true;
                            } else {
                                timelineHasMore = false;
                            }
                            if (page == 1) timeline.setEmptyState("No photos on this server", "Photos and videos in your Immich library will appear here.", "Refresh");
                            timeline.setItems(cloudItems);
                            timeline.setLoading(false);
                            host.onCloudStateChanged();
                        }
                    });
                } catch (final Throwable t) {
                    post(new Runnable() {
                        @Override public void run() {
                            if (!isAttachedToWindow()) return;
                            timelineLoading = false;
                            timeline.setLoading(false);
                            if (cloudItems.isEmpty()) {
                                String msg = t.getMessage() == null ? "Could not reach the server" : t.getMessage();
                                timeline.setEmptyState("Couldn't reach Immich", msg, "Retry");
                            }
                            Toast.makeText(getContext(), "Immich: " + (t.getMessage() == null ? "request failed" : t.getMessage()), Toast.LENGTH_LONG).show();
                            host.onCloudStateChanged();
                        }
                    });
                }
            }
        }).start();
    }

    private void loadAlbums() {
        if (albumsLoading || !client.isConnected()) return;
        albumsLoading = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final List<ImmichClient.Album> list = client.albums();
                    post(new Runnable() {
                        @Override public void run() {
                            if (!isAttachedToWindow()) return;
                            albumsLoading = false;
                            albumsLoaded = true;
                            albums.clear();
                            albums.addAll(list);
                            albumsAdapter.notifyDataSetChanged();
                            updateAlbumsEmpty();
                        }
                    });
                } catch (final Throwable t) {
                    post(new Runnable() {
                        @Override public void run() {
                            if (!isAttachedToWindow()) return;
                            albumsLoading = false;
                            albumsLoaded = true;
                            updateAlbumsEmpty();
                            Toast.makeText(getContext(), "Immich albums: " + (t.getMessage() == null ? "failed" : t.getMessage()), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }

    private void updateAlbumsEmpty() {
        boolean has = !albums.isEmpty();
        albumsList.setVisibility(has ? VISIBLE : GONE);
        albumsEmpty.setVisibility(has ? GONE : VISIBLE);
    }

    private void openAlbum(final ImmichClient.Album album) {
        showBusy("Loading album\u2026", null);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final List<PhotoItem> items = client.albumAssets(album.id);
                    post(new Runnable() {
                        @Override public void run() {
                            hideBusy();
                            if (!isAttachedToWindow()) return;
                            if (items.isEmpty()) {
                                Toast.makeText(getContext(), "This album is empty", Toast.LENGTH_SHORT).show();
                            } else {
                                AlbumActivity.start(getContext(), album.name, items);
                            }
                        }
                    });
                } catch (final Throwable t) {
                    post(new Runnable() {
                        @Override public void run() {
                            hideBusy();
                            if (!isAttachedToWindow()) return;
                            Toast.makeText(getContext(), "Album: " + (t.getMessage() == null ? "failed" : t.getMessage()), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }

    public void uploadUris(final List<Uri> uris) {
        if (uris == null || uris.isEmpty() || uploading) return;
        if (!client.isConnected()) {
            Toast.makeText(getContext(), "Connect Immich first", Toast.LENGTH_SHORT).show();
            return;
        }
        uploading = true;
        uploadNext(new ArrayList<Uri>(uris), 0);
    }

    private void uploadNext(final List<Uri> uris, final int index) {
        if (index >= uris.size()) {
            uploading = false;
            hideBusy();
            Toast.makeText(getContext(), "Uploaded to Immich", Toast.LENGTH_SHORT).show();
            if (timelineMode) loadTimelineReset();
            else { albumsLoaded = false; loadAlbums(); }
            host.onCloudStateChanged();
            return;
        }
        showBusy("Uploading " + (index + 1) + " of " + uris.size() + "\u2026", null);
        Uploader.upload(getContext(), client, uris.get(index), 0L, new Uploader.Callback() {
            @Override public void onDone(String id) {
                uploadNext(uris, index + 1);
            }
            @Override public void onError(String message) {
                uploading = false;
                hideBusy();
                Toast.makeText(getContext(), "Upload failed: " + message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showBusy(String message, Runnable cancel) {
        busyText.setText(message);
        busyCancel = cancel;
        busyVisible = true;
        busyOverlay.setVisibility(VISIBLE);
    }

    private void hideBusy() {
        busyVisible = false;
        busyCancel = null;
        busyOverlay.setVisibility(GONE);
    }

    private final class AlbumsAdapter extends BaseAdapter {
        @Override public int getCount() { return albums.size(); }
        @Override public Object getItem(int position) { return albums.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            Context c = parent.getContext();
            final ImmichClient.Album album = albums.get(position);
            LinearLayout outer = new LinearLayout(c);
            outer.setPadding(Ui.dp(c, 16), Ui.dp(c, 5), Ui.dp(c, 16), Ui.dp(c, 5));
            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(Ui.ripple(Ui.rounded(UiTheme.c.container, 20, c), 0x22000000));
            card.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10));
            int thumb = Ui.dp(c, 64);
            FrameLayout thumbWrap = new FrameLayout(c);
            thumbWrap.setBackground(Ui.rounded(UiTheme.c.containerHigh, 12, c));
            thumbWrap.setClipToOutline(true);
            LinearLayout.LayoutParams twlp = new LinearLayout.LayoutParams(thumb, thumb);
            twlp.rightMargin = Ui.dp(c, 14);
            card.addView(thumbWrap, twlp);
            if (!Ui.empty(album.thumbAssetId)) {
                ImageView iv = new ImageView(c);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setLayoutParams(new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
                thumbWrap.addView(iv);
                int px = Math.max(128, thumb);
                final String url = client.thumbUrl(album.thumbAssetId);
                final String key = client.server() + ":album:" + album.id + ":" + px;
                ThumbCache.load(iv, key, px, new ThumbCache.Loader() {
                    @Override public Bitmap load() throws Exception {
                        return ThumbCache.decodeDownsampled(client.fetch(url), px);
                    }
                });
            } else {
                thumbWrap.addView(Ui.iconView(c, R.drawable.ic_albums, UiTheme.c.onSurfaceVariant, 28),
                        new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            }
            LinearLayout words = new LinearLayout(c);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView name = Ui.text(c, album.name, 16, UiTheme.c.onSurface, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(name);
            TextView count = Ui.text(c, album.assetCount + (album.assetCount == 1 ? " item" : " items"), 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            clp.topMargin = Ui.dp(c, 3);
            words.addView(count, clp);
            card.addView(words, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            card.addView(Ui.iconView(c, R.drawable.ic_chevron, UiTheme.c.onSurfaceVariant, 24));
            card.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) { openAlbum(album); }
            });
            outer.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            return outer;
        }
    }
}
