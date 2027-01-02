package org.acreetionos.photos;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Matrix;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Full-screen native viewer for device and Immich photos and videos. */
public final class ViewerActivity extends Activity {
    private final List<PhotoItem> items = new ArrayList<PhotoItem>();
    private int index = 0;
    private int generation = 0;

    private FrameLayout root;
    private ZoomImageView image;
    private VideoView video;
    private ProgressBar progress;
    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private TextView title;
    private TextView subtitle;
    private ImageButton editBtn;
    private ImageButton uploadBtn;

    private ImmichClient client;
    private boolean videoWasPlaying = false;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiTheme.apply(this);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        UiTheme.setLightSystemBars(this, false);

        items.addAll(GallerySession.items);
        index = Math.max(0, Math.min(GallerySession.index, Math.max(0, items.size() - 1)));
        client = new ImmichClient(this);
        if (items.isEmpty()) {
            finish();
            return;
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        image = new ZoomImageView(this);
        image.setVisibility(View.GONE);
        image.setListener(new ZoomImageView.Listener() {
            @Override public void onSingleTap() { toggleChrome(); }
            @Override public void onSwipeLeft() { step(1); }
            @Override public void onSwipeRight() { step(-1); }
        });
        root.addView(image, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        video = new VideoView(this);
        video.setVisibility(View.GONE);
        root.addView(video, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(ColorStateList.valueOf(0xFFFFFFFF));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        plp.gravity = Gravity.CENTER;
        root.addView(progress, plp);

        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xCC000000, 0x00000000}));
        topBar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 16));
        topBar.addView(Ui.iconButton(this, R.drawable.ic_back, Color.WHITE, 48, "Back",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { finish(); }
                }));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        title = Ui.text(this, "", 15, Color.WHITE, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(title);
        subtitle = Ui.text(this, "", 12, 0xCCCCCCCC, false);
        subtitle.setSingleLine(true);
        words.addView(subtitle);
        LinearLayout.LayoutParams wslp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        wslp.leftMargin = Ui.dp(this, 4);
        topBar.addView(words, wslp);
        FrameLayout.LayoutParams tblp = new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tblp.gravity = Gravity.TOP;
        root.addView(topBar, tblp);

        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xCC000000, 0x00000000}));
        bottomBar.setPadding(Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 10));
        bottomBar.addView(Ui.iconButton(this, R.drawable.ic_share, Color.WHITE, 52, "Share",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { shareCurrent(); }
                }));
        editBtn = Ui.iconButton(this, R.drawable.ic_edit, Color.WHITE, 52, "Edit",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { editCurrent(); }
                });
        bottomBar.addView(editBtn);
        uploadBtn = Ui.iconButton(this, R.drawable.ic_upload, Color.WHITE, 52, "Upload to Immich",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { uploadCurrent(); }
                });
        bottomBar.addView(uploadBtn);
        bottomBar.addView(Ui.iconButton(this, R.drawable.ic_info, Color.WHITE, 52, "Info",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { showInfo(); }
                }));
        FrameLayout.LayoutParams bblp = new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bblp.gravity = Gravity.BOTTOM;
        root.addView(bottomBar, bblp);

        setContentView(root);
        applyInsets();
        loadCurrent();
    }

    private void applyInsets() {
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    topBar.setPadding(Ui.dp(ViewerActivity.this, 8), Ui.dp(ViewerActivity.this, 8) + bars.top,
                            Ui.dp(ViewerActivity.this, 12), Ui.dp(ViewerActivity.this, 16));
                    bottomBar.setPadding(Ui.dp(ViewerActivity.this, 8), Ui.dp(ViewerActivity.this, 20),
                            Ui.dp(ViewerActivity.this, 8), Ui.dp(ViewerActivity.this, 10)
                            + Math.max(bars.bottom, Ui.dp(ViewerActivity.this, 28)));
                    return insets;
                }
            });
            root.requestApplyInsets();
        } else {
            getWindow().setStatusBarColor(Color.BLACK);
            getWindow().setNavigationBarColor(Color.BLACK);
        }
    }

    private PhotoItem current() {
        return items.get(index);
    }

    private void updateHeader(PhotoItem it) {
        title.setText(it.displayName());
        String place = it.local ? (Ui.empty(it.bucket) ? "On this device" : it.bucket) : "Immich";
        subtitle.setText(it.dateLine() + " \u00B7 " + place);
        editBtn.setVisibility(it.local ? View.VISIBLE : View.GONE);
        uploadBtn.setVisibility(it.local && client.isConnected() ? View.VISIBLE : View.GONE);
    }

    private void toggleChrome() {
        boolean show = topBar.getVisibility() != View.VISIBLE;
        topBar.setVisibility(show ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void step(int delta) {
        int next = index + delta;
        if (next < 0 || next >= items.size()) return;
        index = next;
        GallerySession.index = index;
        loadCurrent();
    }

    private void loadCurrent() {
        final int gen = ++generation;
        final PhotoItem it = current();
        updateHeader(it);
        progress.setVisibility(View.VISIBLE);
        image.setVisibility(View.GONE);
        video.setVisibility(View.GONE);
        try { video.stopPlayback(); } catch (Throwable ignored) {}
        if (it.video) {
            playVideo(it, gen);
        } else {
            loadImage(it, gen);
        }
    }

    private void loadImage(final PhotoItem it, final int gen) {
        new Thread(new Runnable() {
            @Override public void run() {
                Bitmap bmp = null;
                String error = null;
                try {
                    if (it.local) {
                        bmp = loadLocalBitmap(it.localUri, 2400);
                    } else {
                        byte[] data = client.fetch(it.remotePreviewUrl);
                        bmp = ThumbCache.decodeDownsampled(data, 2400);
                    }
                } catch (Throwable t) {
                    error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                }
                final Bitmap result = bmp;
                final String err = error;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (gen != generation || isFinishing()) return;
                        progress.setVisibility(View.GONE);
                        if (result == null) {
                            Toast.makeText(ViewerActivity.this, "Could not load photo" + (err == null ? "" : ": " + err), Toast.LENGTH_LONG).show();
                            return;
                        }
                        image.setImageBitmap(result);
                        image.setVisibility(View.VISIBLE);
                    }
                });
            }
        }).start();
    }

    private Bitmap loadLocalBitmap(Uri uri, int maxPx) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("Could not open file");
        BitmapFactory.decodeStream(in, null, bounds);
        in.close();
        int sample = 1;
        while (bounds.outWidth / sample > maxPx * 2 || bounds.outHeight / sample > maxPx * 2) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        in = getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("Could not open file");
        Bitmap bmp = BitmapFactory.decodeStream(in, null, opts);
        in.close();
        if (bmp == null) return null;
        try {
            InputStream exifIn = getContentResolver().openInputStream(uri);
            if (exifIn != null) {
                ExifInterface exif = new ExifInterface(exifIn);
                exifIn.close();
                int ori = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                Matrix m = new Matrix();
                if (ori == ExifInterface.ORIENTATION_ROTATE_90) m.postRotate(90);
                else if (ori == ExifInterface.ORIENTATION_ROTATE_180) m.postRotate(180);
                else if (ori == ExifInterface.ORIENTATION_ROTATE_270) m.postRotate(270);
                else if (ori == ExifInterface.ORIENTATION_FLIP_HORIZONTAL) m.postScale(-1, 1);
                else if (ori == ExifInterface.ORIENTATION_FLIP_VERTICAL) m.postScale(1, -1);
                if (!m.isIdentity()) {
                    Bitmap oriented = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                    if (oriented != bmp) bmp.recycle();
                    bmp = oriented;
                }
            }
        } catch (Throwable ignored) {}
        return bmp;
    }

    private void playVideo(final PhotoItem it, final int gen) {
        progress.setVisibility(View.VISIBLE);
        video.setVisibility(View.VISIBLE);
        MediaController controller = new MediaController(this);
        controller.setAnchorView(video);
        video.setMediaController(controller);
        video.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() {
            @Override public void onPrepared(android.media.MediaPlayer mp) {
                if (gen != generation || isFinishing()) return;
                progress.setVisibility(View.GONE);
                mp.setLooping(false);
                video.start();
            }
        });
        video.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
            @Override public boolean onError(android.media.MediaPlayer mp, int what, int extra) {
                if (gen != generation) return true;
                progress.setVisibility(View.GONE);
                Toast.makeText(ViewerActivity.this, "Could not play this video", Toast.LENGTH_LONG).show();
                return true;
            }
        });
        try {
            if (it.local) {
                video.setVideoURI(it.localUri);
            } else {
                video.setVideoURI(Uri.parse(it.remoteOriginalUrl), client.authHeaders());
            }
            video.requestFocus();
            video.start();
        } catch (Throwable t) {
            progress.setVisibility(View.GONE);
            Toast.makeText(this, "Could not play this video", Toast.LENGTH_LONG).show();
        }
    }

    private void shareCurrent() {
        final PhotoItem it = current();
        if (it.local) {
            shareUri(it.localUri, it.mime);
            return;
        }
        Toast.makeText(this, "Preparing photo to share\u2026", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    byte[] data = client.fetch(it.remoteOriginalUrl);
                    String name = it.displayName().replaceAll("[^A-Za-z0-9._-]", "_");
                    if (!name.contains(".")) name = name + (it.video ? ".mp4" : ".jpg");
                    File f = new File(CacheFileProvider.sharedDir(ViewerActivity.this), name);
                    FileOutputStream out = new FileOutputStream(f);
                    out.write(data);
                    out.close();
                    final Uri uri = CacheFileProvider.uriFor(ViewerActivity.this, f);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            shareUri(uri, it.mime);
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            Toast.makeText(ViewerActivity.this, "Could not prepare share: " + t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }

    private void shareUri(Uri uri, String mime) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(Ui.empty(mime) ? "*/*" : mime);
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(send, "Share"));
        } catch (Throwable t) {
            Toast.makeText(this, "No app available to share with", Toast.LENGTH_SHORT).show();
        }
    }

    private void editCurrent() {
        final PhotoItem it = current();
        if (!it.local) return;
        Intent edit = new Intent(Intent.ACTION_EDIT);
        edit.setDataAndType(it.localUri, Ui.empty(it.mime) ? (it.video ? "video/*" : "image/*") : it.mime);
        edit.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if (edit.resolveActivity(getPackageManager()) == null) {
            Toast.makeText(this, "No editor app installed", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(edit);
        } catch (Throwable t) {
            Toast.makeText(this, "Could not open an editor", Toast.LENGTH_SHORT).show();
        }
    }

    private void uploadCurrent() {
        final PhotoItem it = current();
        if (!it.local) return;
        if (!client.isConnected()) {
            Toast.makeText(this, "Connect Immich in the Cloud tab first", Toast.LENGTH_SHORT).show();
            return;
        }
        final Dialog dialog = busyDialog("Uploading to Immich\u2026");
        Uploader.upload(this, client, it.localUri, it.dateMs, new Uploader.Callback() {
            @Override public void onDone(String id) {
                try { dialog.dismiss(); } catch (Throwable ignored) {}
                CloudTab.needsRefresh = true;
                Toast.makeText(ViewerActivity.this, "Uploaded to Immich", Toast.LENGTH_SHORT).show();
            }
            @Override public void onError(String message) {
                try { dialog.dismiss(); } catch (Throwable ignored) {}
                Toast.makeText(ViewerActivity.this, "Upload failed: " + message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private Dialog busyDialog(String message) {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = Ui.card(this);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));
        ProgressBar pb = new ProgressBar(this);
        card.addView(pb);
        TextView tv = Ui.text(this, message, 14, UiTheme.c.onSurface, true);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 14);
        card.addView(tv, lp);
        d.setContentView(card);
        Window w = d.getWindow();
        if (w != null) w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        d.setCancelable(false);
        d.show();
        return d;
    }

    private void showInfo() {
        PhotoItem it = current();
        StringBuilder sb = new StringBuilder();
        sb.append("Type: ").append(it.video ? "Video" : "Photo").append("\n");
        sb.append("Date: ").append(it.dateLine()).append("\n");
        if (it.width > 0 && it.height > 0) sb.append("Dimensions: ").append(it.width).append(" \u00D7 ").append(it.height).append("\n");
        if (it.video && it.durationMs > 0) sb.append("Duration: ").append(it.durationLabel()).append("\n");
        sb.append("Source: ").append(it.local ? "On this device" : "Immich").append("\n");
        if (it.local && !Ui.empty(it.bucket)) sb.append("Album: ").append(it.bucket).append("\n");
        if (it.local && !Ui.empty(it.mime)) sb.append("Format: ").append(it.mime).append("\n");
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        b.setTitle(it.displayName());
        b.setMessage(sb.toString().trim());
        b.setPositiveButton("Close", null);
        b.show();
    }

    @Override protected void onPause() {
        super.onPause();
        if (video != null && video.getVisibility() == View.VISIBLE && video.isPlaying()) {
            videoWasPlaying = true;
            video.pause();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (videoWasPlaying && video != null && video.getVisibility() == View.VISIBLE) {
            videoWasPlaying = false;
            try { video.start(); } catch (Throwable ignored) {}
        }
        if (client != null) client.reload();
        if (!items.isEmpty()) updateHeader(current());
    }

    @Override protected void onDestroy() {
        generation++;
        try { if (video != null) video.stopPlayback(); } catch (Throwable ignored) {}
        super.onDestroy();
    }
}
