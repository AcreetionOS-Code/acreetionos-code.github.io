package org.acreetionos.photos;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Native timeline: day headers and a three-column grid, built on ListView. */
public final class TimelineView extends FrameLayout {
    public interface Listener {
        void onOpen(List<PhotoItem> items, int index);
        void onEndReached();
        void onEmptyAction();
    }

    private static final class Section {
        String title;
        int startIndex;
        int endIndex;
    }

    private final List<PhotoItem> allItems = new ArrayList<PhotoItem>();
    private final List<PhotoItem> items = new ArrayList<PhotoItem>();
    private final List<Section> sections = new ArrayList<Section>();
    private ListView list;
    private final LinearLayout empty;
    private final TextView emptyTitle;
    private final TextView emptyBody;
    private final TextView emptyAction;
    private final ProgressBar progress;
    private final Adapter adapter;
    private Listener listener;
    private ImmichClient client;
    private boolean loading;
    private boolean filterImages = true;
    private boolean filterVideos = true;
    private int cellPx;

    public TimelineView(Context c) {
        super(c);
        setBackgroundColor(UiTheme.c.bg);
        cellPx = (c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 24) - Ui.dp(c, 12)) / 3;
        list = new ListView(c);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 16));
        list.setVerticalScrollBarEnabled(false);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) {}
            @Override public void onScroll(AbsListView view, int first, int visible, int total) {
                if (listener != null && total > 0 && first + visible >= total - 8) {
                    listener.onEndReached();
                }
            }
        });
        adapter = new Adapter();
        list.setAdapter(adapter);
        addView(list, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        empty = new LinearLayout(c);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Ui.dp(c, 28), Ui.dp(c, 28), Ui.dp(c, 28), Ui.dp(c, 28));
        ImageView glyph = Ui.iconView(c, R.drawable.ic_photo, UiTheme.c.primary, 56);
        empty.addView(glyph);
        emptyTitle = Ui.text(c, "", 20, UiTheme.c.onSurface, true);
        emptyTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 14);
        empty.addView(emptyTitle, tlp);
        emptyBody = Ui.text(c, "", 14, UiTheme.c.onSurfaceVariant, false);
        emptyBody.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 8);
        empty.addView(emptyBody, blp);
        emptyAction = Ui.filledButton(c, "");
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(c, 18);
        alp.gravity = Gravity.CENTER;
        empty.addView(emptyAction, alp);
        emptyAction.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                if (listener != null) listener.onEmptyAction();
            }
        });
        addView(empty, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        progress = new ProgressBar(c);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 36));
        plp.gravity = Gravity.CENTER;
        addView(progress, plp);
    }

    public void setListener(Listener l) { listener = l; }
    public void setImmichClient(ImmichClient client) { this.client = client; }

    public void setEmptyState(String title, String body, String action) {
        emptyTitle.setText(title);
        emptyBody.setText(body);
        emptyAction.setText(action);
        emptyAction.setVisibility(Ui.empty(action) ? GONE : VISIBLE);
        updateVisibility();
    }

    public void setLoading(boolean value) {
        loading = value;
        updateVisibility();
    }

    public boolean isLoading() { return loading; }

    public void setItems(List<PhotoItem> source) {
        allItems.clear();
        allItems.addAll(source);
        applyFilterInternal();
    }

    public void setFilter(boolean images, boolean videos) {
        filterImages = images;
        filterVideos = videos;
        applyFilterInternal();
    }

    private void applyFilterInternal() {
        items.clear();
        for (PhotoItem it : allItems) {
            if (it.video && filterVideos) items.add(it);
            else if (!it.video && filterImages) items.add(it);
        }
        rebuildSections();
    }

    private void rebuildSections() {
        sections.clear();
        int i = 0;
        while (i < items.size()) {
            String key = items.get(i).sectionKey();
            int j = i + 1;
            while (j < items.size() && key.equals(items.get(j).sectionKey())) j++;
            Section s = new Section();
            s.title = items.get(i).sectionTitle();
            s.startIndex = i;
            s.endIndex = j;
            sections.add(s);
            i = j;
        }
        adapter.notifyDataSetChanged();
        updateVisibility();
    }

    private void updateVisibility() {
        boolean has = !items.isEmpty();
        if (loading && !has) {
            list.setVisibility(GONE);
            empty.setVisibility(GONE);
            progress.setVisibility(VISIBLE);
        } else if (has) {
            list.setVisibility(VISIBLE);
            empty.setVisibility(GONE);
            progress.setVisibility(loading ? VISIBLE : GONE);
        } else {
            list.setVisibility(GONE);
            empty.setVisibility(VISIBLE);
            progress.setVisibility(loading ? VISIBLE : GONE);
        }
    }

    public void scrollToTop() {
        if (list != null) list.setSelection(0);
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return sections.size(); }
        @Override public Object getItem(int position) { return sections.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            Context c = parent.getContext();
            Section s = sections.get(position);
            LinearLayout root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), Ui.dp(c, 14));

            TextView header = Ui.text(c, s.title, 16, UiTheme.c.onSurface, true);
            header.setPadding(Ui.dp(c, 2), Ui.dp(c, 14), Ui.dp(c, 2), Ui.dp(c, 8));
            root.addView(header);

            int idx = s.startIndex;
            while (idx < s.endIndex) {
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                int count = Math.min(3, s.endIndex - idx);
                for (int k = 0; k < 3; k++) {
                    final int itemIndex = idx + k;
                    FrameLayout cell = new FrameLayout(c);
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, cellPx, 1f);
                    clp.setMargins(Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2));
                    cell.setLayoutParams(clp);
                    cell.setBackground(Ui.rounded(UiTheme.c.containerHigh, 12, c));
                    cell.setClipToOutline(true);
                    if (k < count) {
                        final PhotoItem item = items.get(itemIndex);
                        ImageView iv = new ImageView(c);
                        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        iv.setLayoutParams(new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
                        cell.addView(iv);
                        loadThumb(c, iv, item);
                        if (item.video) {
                            TextView badge = Ui.text(c, "\u25B6 " + item.durationLabel(), 10, UiTheme.c.white, true);
                            badge.setBackground(Ui.rounded(0xAA000000, 6, c));
                            badge.setPadding(Ui.dp(c, 5), Ui.dp(c, 2), Ui.dp(c, 5), Ui.dp(c, 2));
                            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                            blp.gravity = Gravity.BOTTOM | Gravity.END;
                            blp.setMargins(0, 0, Ui.dp(c, 6), Ui.dp(c, 6));
                            cell.addView(badge, blp);
                        }
                        cell.setOnClickListener(new OnClickListener() {
                            @Override public void onClick(View v) {
                                if (listener != null) listener.onOpen(items, itemIndex);
                            }
                        });
                    }
                    row.addView(cell);
                }
                root.addView(row);
                idx += 3;
            }
            return root;
        }
    }

    private void loadThumb(Context c, ImageView iv, PhotoItem item) {
        int px = Math.max(128, cellPx);
        if (item.local) {
            final String key = "local:" + item.mediaId + ":" + px;
            ThumbCache.load(iv, key, px, new ThumbCache.Loader() {
                @Override public Bitmap load() throws Exception {
                    return ThumbCache.loadDeviceBlocking(c, item, px);
                }
            });
        } else {
            final ImmichClient cl = client;
            if (cl == null) return;
            final String key = item.key + ":thumb:" + px;
            ThumbCache.load(iv, key, px, new ThumbCache.Loader() {
                @Override public Bitmap load() throws Exception {
                    byte[] data = cl.fetch(item.remoteThumbUrl);
                    return ThumbCache.decodeDownsampled(data, px);
                }
            });
        }
    }
}
