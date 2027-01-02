package org.acreetionos.photos;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

public final class AlbumActivity extends Activity {
    private static String pendingTitle = "";
    private static List<PhotoItem> pendingItems = new ArrayList<PhotoItem>();

    public static void start(Context c, String title, List<PhotoItem> items) {
        pendingTitle = title;
        pendingItems = new ArrayList<PhotoItem>(items);
        c.startActivity(new Intent(c, AlbumActivity.class));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiTheme.apply(this);
        final List<PhotoItem> items = new ArrayList<PhotoItem>(pendingItems);
        String title = pendingTitle;
        boolean hasRemote = false;
        for (PhotoItem it : items) if (!it.local) { hasRemote = true; break; }
        final ImmichClient client = hasRemote ? new ImmichClient(this) : null;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiTheme.c.bg);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        bar.addView(Ui.iconButton(this, R.drawable.ic_back, UiTheme.c.onSurface, 48, "Back",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { finish(); }
                }));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, title, 20, UiTheme.c.onSurface, true);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(t);
        TextView sub = Ui.text(this, items.size() + (items.size() == 1 ? " item" : " items"), 12, UiTheme.c.onSurfaceVariant, false);
        words.addView(sub);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        wlp.leftMargin = Ui.dp(this, 4);
        bar.addView(words, wlp);
        root.addView(bar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        final int cols = 3;
        final int spacing = Ui.dp(this, 4);
        final int cell = (getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 24) - spacing * (cols - 1)) / cols;
        GridView grid = new GridView(this);
        grid.setNumColumns(cols);
        grid.setHorizontalSpacing(spacing);
        grid.setVerticalSpacing(spacing);
        grid.setStretchMode(GridView.NO_STRETCH);
        grid.setColumnWidth(cell);
        grid.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 16));
        grid.setClipToPadding(false);
        grid.setSelector(android.R.color.transparent);
        grid.setVerticalScrollBarEnabled(false);
        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int position) { return items.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                Context c = parent.getContext();
                final PhotoItem item = items.get(position);
                FrameLayout cellView = new FrameLayout(c);
                cellView.setLayoutParams(new GridView.LayoutParams(cell, cell));
                cellView.setBackground(Ui.rounded(UiTheme.c.containerHigh, 10, c));
                cellView.setClipToOutline(true);
                ImageView iv = new ImageView(c);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cellView.addView(iv, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
                int px = Math.max(128, cell);
                if (item.local) {
                    ThumbCache.load(iv, "local:" + item.mediaId + ":" + px, px, new ThumbCache.Loader() {
                        @Override public Bitmap load() throws Exception {
                            return ThumbCache.loadDeviceBlocking(c, item, px);
                        }
                    });
                } else if (client != null) {
                    ThumbCache.load(iv, item.key + ":thumb:" + px, px, new ThumbCache.Loader() {
                        @Override public Bitmap load() throws Exception {
                            return ThumbCache.decodeDownsampled(client.fetch(item.remoteThumbUrl), px);
                        }
                    });
                }
                if (item.video) {
                    TextView badge = Ui.text(c, "\u25B6 " + item.durationLabel(), 10, UiTheme.c.white, true);
                    badge.setBackground(Ui.rounded(0xAA000000, 6, c));
                    badge.setPadding(Ui.dp(c, 4), Ui.dp(c, 2), Ui.dp(c, 4), Ui.dp(c, 2));
                    FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                    blp.gravity = Gravity.BOTTOM | Gravity.END;
                    blp.setMargins(0, 0, Ui.dp(c, 5), Ui.dp(c, 5));
                    cellView.addView(badge, blp);
                }
                cellView.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GallerySession.open(items, position);
                        startActivity(new Intent(AlbumActivity.this, ViewerActivity.class));
                    }
                });
                return cellView;
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        UiTheme.edgeToEdge(this, root, !UiTheme.isNight(this));
    }
}
