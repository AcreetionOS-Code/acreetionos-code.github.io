package org.acreetionos.photos;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** Acreetion Photos 1.7 -- native Material 3 gallery for device media and Immich. */
public final class MainActivity extends Activity {
    private static final int REQ_PERMISSIONS = 71;
    private static final int REQ_UPLOAD = 44;

    private LinearLayout root;
    private LinearLayout bottomNav;
    private TextView topTitle;
    private TextView topSubtitle;
    private FrameLayout content;
    private TextView fab;

    private PhotosTab photosTab;
    private AlbumsTab albumsTab;
    private CloudTab cloudTab;
    private SettingsTab settingsTab;

    private final LinearLayout[] navItems = new LinearLayout[4];
    private final FrameLayout[] navPills = new FrameLayout[4];
    private final ImageView[] navIcons = new ImageView[4];
    private final TextView[] navLabels = new TextView[4];
    private final int[] navIconRes = {R.drawable.ic_photo, R.drawable.ic_albums,
            R.drawable.ic_cloud, R.drawable.ic_settings};
    private final String[] navLabelText = {"Photos", "Albums", "Cloud", "Settings"};

    private int currentTab = -1;
    private int deviceCount = 0;
    private boolean deviceLoaded = false;
    private boolean deviceLoading = false;
    private int deviceGeneration = 0;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiTheme.apply(this);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiTheme.c.bg);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 8));
        topTitle = Ui.text(this, "Photos", 28, UiTheme.c.onSurface, true);
        topBar.addView(topTitle);
        topSubtitle = Ui.text(this, "", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 2);
        topBar.addView(topSubtitle, stlp);
        root.addView(topBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        photosTab = new PhotosTab(this);
        albumsTab = new AlbumsTab(this);
        cloudTab = new CloudTab(this);
        settingsTab = new SettingsTab(this);
        addContent(photosTab);
        addContent(albumsTab);
        addContent(cloudTab);
        addContent(settingsTab);

        fab = buildFab();
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        flp.gravity = Gravity.BOTTOM | Gravity.END;
        flp.setMargins(0, 0, Ui.dp(this, 16), Ui.dp(this, 16));
        fab.setLayoutParams(flp);
        fab.setVisibility(View.GONE);
        content.addView(fab);

        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setBackgroundColor(UiTheme.c.container);
        bottomNav.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setClickable(true);
            item.setFocusable(true);
            item.setBackground(Ui.ripple(Ui.rounded(Color.TRANSPARENT, 0, this), 0x11000000));
            item.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 2));
            FrameLayout pill = new FrameLayout(this);
            pill.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 32)));
            ImageView icon = Ui.iconView(this, navIconRes[i], UiTheme.c.onSurfaceVariant, 24);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER);
            pill.addView(icon, ilp);
            item.addView(pill);
            TextView label = Ui.text(this, navLabelText[i], 12, UiTheme.c.onSurfaceVariant, false);
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            llp.topMargin = Ui.dp(this, 2);
            item.addView(label, llp);
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTab(idx); }
            });
            bottomNav.addView(item, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            navItems[i] = item;
            navPills[i] = pill;
            navIcons[i] = icon;
            navLabels[i] = label;
        }
        root.addView(bottomNav, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        setContentView(root);
        applyInsets();

        int startTab = 0;
        if (state != null) startTab = state.getInt("tab", 0);
        switchTab(startTab % 4 < 0 ? 0 : startTab % 4);
    }

    private TextView buildFab() {
        TextView b = Ui.text(this, "Upload", 14, UiTheme.c.onPrimaryContainer, true);
        Drawable icon = getResources().getDrawable(R.drawable.ic_upload, getTheme()).mutate();
        icon.setTint(UiTheme.c.onPrimaryContainer);
        int size = Ui.dp(this, 20);
        icon.setBounds(0, 0, size, size);
        b.setCompoundDrawables(icon, null, null, null);
        b.setCompoundDrawablePadding(Ui.dp(this, 8));
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(Ui.dp(this, 56));
        b.setPadding(Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 14));
        b.setBackground(Ui.ripple(Ui.rounded(UiTheme.c.primaryContainer, 16, this), 0x33000000));
        b.setElevation(Ui.dp(this, 3));
        b.setClickable(true);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickFilesForUpload(); }
        });
        return b;
    }

    private void addContent(View v) {
        content.addView(v, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        v.setVisibility(View.GONE);
    }

    @SuppressWarnings("deprecation")
    private void applyInsets() {
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    v.setPadding(0, bars.top, 0, 0);
                    int bottomSafe = Math.max(bars.bottom, Ui.dp(MainActivity.this, 28));
                    bottomNav.setPadding(0, Ui.dp(MainActivity.this, 4), 0, Ui.dp(MainActivity.this, 4) + bottomSafe);
                    return insets;
                }
            });
            root.requestApplyInsets();
        } else {
            getWindow().setStatusBarColor(UiTheme.c.bg);
            getWindow().setNavigationBarColor(UiTheme.c.container);
        }
    }

    private void switchTab(int tab) {
        if (tab < 0 || tab > 3) tab = 0;
        currentTab = tab;
        photosTab.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        albumsTab.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
        cloudTab.setVisibility(tab == 2 ? View.VISIBLE : View.GONE);
        settingsTab.setVisibility(tab == 3 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < 4; i++) {
            boolean sel = i == tab;
            Drawable bg = sel ? Ui.rounded(UiTheme.c.secondaryContainer, 16, this)
                    : Ui.rounded(Color.TRANSPARENT, 16, this);
            navPills[i].setBackground(bg);
            navIcons[i].setColorFilter(sel ? UiTheme.c.onSecondaryContainer : UiTheme.c.onSurfaceVariant);
            navLabels[i].setTextColor(sel ? UiTheme.c.onSurface : UiTheme.c.onSurfaceVariant);
            navLabels[i].setTypeface(android.graphics.Typeface.create(
                    sel ? "sans-serif-medium" : "sans-serif", android.graphics.Typeface.NORMAL));
        }
        if (tab == 0) {
            updatePermissionUi();
            if (deviceLoaded) updateTopBar();
        } else if (tab == 1) {
            updateTopBar();
        } else if (tab == 2) {
            cloudTab.onResumeRefresh();
            updateTopBar();
        } else if (tab == 3) {
            settingsTab.refresh();
            updateTopBar();
        }
        updateFab();
    }

    private void updatePermissionUi() {
        boolean any = MediaStoreLoader.hasAnyPermission(this);
        boolean partial = MediaStoreLoader.isPartial(this);
        photosTab.updatePermissionUi(any, partial);
        if (any && !deviceLoaded && !deviceLoading) refreshDevice();
    }

    private void updateTopBar() {
        if (currentTab < 0) return;
        topTitle.setText(navLabelText[currentTab]);
        switch (currentTab) {
            case 0:
                if (!MediaStoreLoader.hasAnyPermission(this)) {
                    topSubtitle.setText("Your photos, on this device");
                } else if (deviceLoading) {
                    topSubtitle.setText("Loading device library\u2026");
                } else {
                    topSubtitle.setText("On this device \u00B7 " + deviceCount + (deviceCount == 1 ? " item" : " items"));
                }
                break;
            case 1:
                topSubtitle.setText("Folders on this phone");
                break;
            case 2:
                ImmichClient cl = cloudTab.client();
                if (cl != null && cl.isConnected()) {
                    String host = cl.server().replaceFirst("^https?://", "");
                    topSubtitle.setText("Connected \u00B7 " + host);
                } else {
                    topSubtitle.setText("Your own Immich server");
                }
                break;
            case 3:
                topSubtitle.setText("Account, device & appearance");
                break;
        }
    }

    private void updateFab() {
        fab.setVisibility(currentTab == 2 && cloudTab.showFab() ? View.VISIBLE : View.GONE);
    }

    public void onCloudStateChanged() {
        if (currentTab == 2) updateTopBar();
        updateFab();
    }

    public void onCloudCredentialsChanged() {
        cloudTab.onCredentialsChanged();
        updateTopBar();
        updateFab();
    }

    public void requestMediaPermission() {
        try {
            requestPermissions(MediaStoreLoader.permissions(), REQ_PERMISSIONS);
        } catch (Throwable t) {
            Toast.makeText(this, "Could not request permission: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_PERMISSIONS) {
            deviceLoaded = false;
            updatePermissionUi();
            settingsTab.refresh();
            updateTopBar();
        }
    }

    public void refreshDevice() {
        if (!MediaStoreLoader.hasAnyPermission(this)) {
            updatePermissionUi();
            updateTopBar();
            return;
        }
        final int gen = ++deviceGeneration;
        deviceLoading = true;
        photosTab.setLoading(true);
        updateTopBar();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final List<PhotoItem> items = MediaStoreLoader.load(MainActivity.this);
                    final List<MediaStoreLoader.AlbumInfo> albums = MediaStoreLoader.albumsFrom(items);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (gen != deviceGeneration || isFinishing()) return;
                            deviceLoading = false;
                            deviceLoaded = true;
                            deviceCount = items.size();
                            photosTab.setLoading(false);
                            photosTab.setItems(items);
                            albumsTab.setAlbums(albums);
                            updateTopBar();
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (gen != deviceGeneration) return;
                            deviceLoading = false;
                            photosTab.setLoading(false);
                            Toast.makeText(MainActivity.this, "Could not read the device library: " + t.getMessage(), Toast.LENGTH_LONG).show();
                            updateTopBar();
                        }
                    });
                }
            }
        }).start();
    }

    public void openViewer(List<PhotoItem> items, int index) {
        GallerySession.open(items, index);
        startActivity(new Intent(this, ViewerActivity.class));
    }

    public void pickFilesForUpload() {
        if (!cloudTab.isConnected()) {
            Toast.makeText(this, "Connect Immich first", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, REQ_UPLOAD);
        } catch (Throwable t) {
            Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_UPLOAD && resultCode == RESULT_OK && data != null) {
            List<Uri> uris = new ArrayList<Uri>();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                    Uri u = data.getClipData().getItemAt(i).getUri();
                    if (u != null) uris.add(u);
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            if (!uris.isEmpty()) cloudTab.uploadUris(uris);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (currentTab == 0) {
            updatePermissionUi();
            if (deviceLoaded) updateTopBar();
        } else if (currentTab == 2) {
            cloudTab.onResumeRefresh();
            updateTopBar();
        } else if (currentTab == 3) {
            settingsTab.refresh();
        }
        updateFab();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("tab", currentTab < 0 ? 0 : currentTab);
    }

    @Override public void onBackPressed() {
        if (currentTab != 0) {
            switchTab(0);
            return;
        }
        super.onBackPressed();
    }
}
