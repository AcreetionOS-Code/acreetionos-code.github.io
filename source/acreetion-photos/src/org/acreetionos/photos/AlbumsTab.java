package org.acreetionos.photos;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Native album list for photos stored on the device. */
public final class AlbumsTab extends FrameLayout {
    private final MainActivity act;
    private final ListView list;
    private final List<MediaStoreLoader.AlbumInfo> albums = new ArrayList<MediaStoreLoader.AlbumInfo>();
    private final LinearLayout empty;
    private final Adapter adapter;

    public AlbumsTab(MainActivity a) {
        super(a);
        this.act = a;
        setBackgroundColor(UiTheme.c.bg);
        adapter = new Adapter();
        list = new ListView(a);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 20));
        list.setVerticalScrollBarEnabled(false);
        list.setAdapter(adapter);
        addView(list, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        empty = new LinearLayout(a);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Ui.dp(a, 28), Ui.dp(a, 28), Ui.dp(a, 28), Ui.dp(a, 28));
        empty.addView(Ui.iconView(a, R.drawable.ic_folder, UiTheme.c.primary, 56));
        TextView t = Ui.text(a, "No albums yet", 20, UiTheme.c.onSurface, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(a, 14);
        empty.addView(t, tlp);
        TextView b = Ui.text(a, "Albums are created from the folders that hold photos and videos on this phone.", 14, UiTheme.c.onSurfaceVariant, false);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(a, 8);
        empty.addView(b, blp);
        addView(empty, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        updateEmpty();
    }

    public void setAlbums(List<MediaStoreLoader.AlbumInfo> listAlbums) {
        albums.clear();
        albums.addAll(listAlbums);
        adapter.notifyDataSetChanged();
        updateEmpty();
    }

    private void updateEmpty() {
        boolean has = !albums.isEmpty();
        list.setVisibility(has ? VISIBLE : GONE);
        empty.setVisibility(has ? GONE : VISIBLE);
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return albums.size(); }
        @Override public Object getItem(int position) { return albums.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            Context c = parent.getContext();
            final MediaStoreLoader.AlbumInfo album = albums.get(position);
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
            if (!album.items.isEmpty()) {
                ImageView iv = new ImageView(c);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setLayoutParams(new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
                thumbWrap.addView(iv);
                final PhotoItem first = album.items.get(0);
                int px = Math.max(128, thumb);
                ThumbCache.load(iv, "local:" + first.mediaId + ":" + px, px, new ThumbCache.Loader() {
                    @Override public Bitmap load() throws Exception {
                        return ThumbCache.loadDeviceBlocking(c, first, px);
                    }
                });
            }
            LinearLayout words = new LinearLayout(c);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView name = Ui.text(c, album.name, 16, UiTheme.c.onSurface, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(name);
            TextView count = Ui.text(c, album.items.size() + (album.items.size() == 1 ? " item" : " items"), 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            clp.topMargin = Ui.dp(c, 3);
            words.addView(count, clp);
            card.addView(words, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            ImageView chev = Ui.iconView(c, R.drawable.ic_chevron, UiTheme.c.onSurfaceVariant, 24);
            card.addView(chev);
            card.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) {
                    AlbumActivity.start(act, album.name, album.items);
                }
            });
            outer.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            return outer;
        }
    }
}
