package org.acreetionos.photos;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** The Photos tab: device timeline, filters, and the permission empty state. */
public final class PhotosTab extends LinearLayout {
    private final MainActivity act;
    private final TimelineView timeline;
    private final LinearLayout topArea;
    private final LinearLayout partialBanner;
    private final ScrollView permissionView;
    private final TextView permissionTitle;
    private final TextView permissionBody;
    private final TextView permissionButton;
    private final TextView chipAll, chipPhotos, chipVideos;
    private final List<PhotoItem> source = new ArrayList<PhotoItem>();
    private boolean showImages = true;
    private boolean showVideos = true;
    private boolean hasPermission;

    public PhotosTab(MainActivity a) {
        super(a);
        this.act = a;
        setOrientation(VERTICAL);
        setBackgroundColor(UiTheme.c.bg);

        topArea = new LinearLayout(a);
        topArea.setOrientation(VERTICAL);
        topArea.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 4));

        HorizontalScrollView chipsScroll = new HorizontalScrollView(a);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(a);
        chips.setOrientation(HORIZONTAL);
        chips.setPadding(Ui.dp(a, 16), Ui.dp(a, 4), Ui.dp(a, 16), Ui.dp(a, 4));
        chipAll = Ui.chip(a, "All", true);
        chipPhotos = Ui.chip(a, "Photos", true);
        chipVideos = Ui.chip(a, "Videos", true);
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        chipLp.rightMargin = Ui.dp(a, 8);
        chips.addView(chipAll, chipLp);
        LinearLayout.LayoutParams chipLp2 = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        chipLp2.rightMargin = Ui.dp(a, 8);
        chips.addView(chipPhotos, chipLp2);
        chips.addView(chipVideos, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        chipAll.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                showImages = true; showVideos = true; updateChips(); applyFilter();
            }
        });
        chipPhotos.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                showImages = true; showVideos = false; updateChips(); applyFilter();
            }
        });
        chipVideos.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                showImages = false; showVideos = true; updateChips(); applyFilter();
            }
        });
        chipsScroll.addView(chips);
        topArea.addView(chipsScroll);

        partialBanner = new LinearLayout(a);
        partialBanner.setOrientation(HORIZONTAL);
        partialBanner.setGravity(Gravity.CENTER_VERTICAL);
        partialBanner.setBackground(Ui.rounded(UiTheme.c.secondaryContainer, 16, a));
        partialBanner.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.setMargins(Ui.dp(a, 16), Ui.dp(a, 4), Ui.dp(a, 16), Ui.dp(a, 6));
        partialBanner.setLayoutParams(blp);
        TextView bt = Ui.text(a, "Only selected photos are visible", 13, UiTheme.c.onSecondaryContainer, false);
        partialBanner.addView(bt, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        TextView manage = Ui.textButton(a, "Manage", UiTheme.c.onSecondaryContainer);
        manage.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { act.requestMediaPermission(); }
        });
        partialBanner.addView(manage);
        partialBanner.setVisibility(GONE);
        topArea.addView(partialBanner);

        addView(topArea, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        FrameLayout content = new FrameLayout(a);
        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        timeline = new TimelineView(a);
        timeline.setEmptyState("No photos yet", "Photos and videos saved on this phone will appear here.", "Refresh");
        timeline.setListener(new TimelineView.Listener() {
            @Override public void onOpen(List<PhotoItem> items, int index) {
                act.openViewer(items, index);
            }
            @Override public void onEndReached() {}
            @Override public void onEmptyAction() { act.refreshDevice(); }
        });
        content.addView(timeline, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        permissionView = new ScrollView(a);
        permissionView.setFillViewport(true);
        permissionView.setBackgroundColor(UiTheme.c.bg);
        FrameLayout permWrap = new FrameLayout(a);
        LinearLayout card = Ui.card(a);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(Ui.dp(a, 20), Ui.dp(a, 24), Ui.dp(a, 20), Ui.dp(a, 24));
        card.setLayoutParams(cardLp);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(a, 24), Ui.dp(a, 28), Ui.dp(a, 24), Ui.dp(a, 28));
        card.addView(Ui.iconView(a, R.drawable.ic_photo, UiTheme.c.primary, 64));
        permissionTitle = Ui.text(a, "Your photos, on this device", 22, UiTheme.c.onSurface, true);
        permissionTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ptlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ptlp.topMargin = Ui.dp(a, 16);
        card.addView(permissionTitle, ptlp);
        permissionBody = Ui.text(a, "Acreetion Photos needs access to show the photos and videos saved on this phone. They stay on the device unless you choose to upload them to your own Immich server.", 14, UiTheme.c.onSurfaceVariant, false);
        permissionBody.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        pblp.topMargin = Ui.dp(a, 10);
        card.addView(permissionBody, pblp);
        permissionButton = Ui.filledButton(a, "Allow access");
        LinearLayout.LayoutParams pbtnlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        pbtnlp.topMargin = Ui.dp(a, 22);
        card.addView(permissionButton, pbtnlp);
        permissionButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { act.requestMediaPermission(); }
        });
        TextView privacy = Ui.text(a, "No Google services, no web view, no analytics. No ads.", 12, UiTheme.c.onSurfaceVariant, false);
        privacy.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        prlp.topMargin = Ui.dp(a, 16);
        card.addView(privacy, prlp);
        permWrap.addView(card);
        permissionView.addView(permWrap, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        content.addView(permissionView, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        updatePermissionUi(false, false);
    }

    private void updateChips() {
        Ui.setChipStyle(chipAll, getContext(), showImages && showVideos);
        Ui.setChipStyle(chipPhotos, getContext(), showImages && !showVideos);
        Ui.setChipStyle(chipVideos, getContext(), !showImages && showVideos);
    }

    private void applyFilter() {
        timeline.setFilter(showImages, showVideos);
    }

    public void updatePermissionUi(boolean any, boolean partial) {
        hasPermission = any;
        if (!any) {
            topArea.setVisibility(GONE);
            timeline.setVisibility(GONE);
            permissionView.setVisibility(VISIBLE);
        } else {
            topArea.setVisibility(VISIBLE);
            timeline.setVisibility(VISIBLE);
            permissionView.setVisibility(GONE);
            partialBanner.setVisibility(partial ? VISIBLE : GONE);
        }
    }

    public void setLoading(boolean loading) {
        timeline.setLoading(loading);
    }

    public void setItems(List<PhotoItem> items) {
        source.clear();
        source.addAll(items);
        timeline.setItems(source);
        applyFilter();
    }
}
