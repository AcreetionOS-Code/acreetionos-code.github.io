package org.acreetionos.apps.youtube;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.ContentResolver;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import is.xyz.mpv.MPVLib;

/**
 * Acreetion Player - an mpv-powered video & audio player for AcreetionOS.
 */
public class PlayerActivity extends Activity implements SurfaceHolder.Callback,
        MPVLib.EventObserver, MPVLib.LogObserver {

    private static final String TAG = "AcrPlayer";
    private static final int REQ_OPEN = 4101;

    private static final int BG = 0xFF050807;
    private static final int PANEL = 0xCC0A0F0D;
    private static final int KEY = 0xFF272B33;
    private static final int ACCENT = 0xFF3DDC97;
    private static final int FG = 0xFFF2F3F5;
    private static final int MUTED = 0xFFC4CAD3;
    private static final int FG_DARK = 0xFF062D17;

    private static final int MPV_EVENT_SHUTDOWN = 1;
    private static final int MPV_EVENT_END_FILE = 7;
    private static final int MPV_EVENT_FILE_LOADED = 8;

    private static final int FMT_STRING = 1;
    private static final int FMT_FLAG = 3;
    private static final int FMT_DOUBLE = 5;

    private final Handler mUi = new Handler(Looper.getMainLooper());

    private FrameLayout mRoot;
    private SurfaceView mSurface;
    private LinearLayout mWelcome;
    private FrameLayout mControls;
    private TextView mTitle;
    private TextView mStatus;
    private TextView mTime;
    private TextView mDurationText;
    private TextView mPlayPause;
    private TextView mSpeedBtn;
    private TextView mBtnOpen;
    private TextView mBtnUrl;
    private TextView mMoreBtn;
    private TextView mPipBtn;
    private boolean mInPip = false;
    private TextView mHud;
    private boolean mYouTubeMode = false;
    private SeekBar mSeekBar;

    private boolean mInitialized = false;
    private boolean mSurfaceReady = false;
    private boolean mFileLoaded = false;
    private boolean mPaused = false;
    private boolean mEof = false;
    private boolean mUserSeeking = false;
    private boolean mBuffering = false;
    private double mDuration = 0.0;
    private double mPosition = 0.0;
    private double mPlaybackSpeed = 1.0;
    private int mSpeedIndex = 2;
    private final String[] mSpeeds = {"0.5", "0.75", "1.0", "1.25", "1.5", "2.0"};
    private String mCurrentName = "";
    private String mMediaTitle = "";
    private String mVideoId = "";
    private boolean mResumeChecked = false;
    private int mAspectIndex = 0;

    private GestureDetector mGestureDetector;
    private boolean mGestureMoved = false;
    private int mGestureMode = 0; // 1 horizontal seek, 2 volume, 3 brightness
    private float mGestureStartX = 0f;
    private float mGestureStartY = 0f;
    private double mGestureStartPos = 0;
    private double mGestureStartVolume = 100;
    private double mGestureStartBrightness = 0.5;
    private double mGestureTargetPos = 0;
    private double mVolume = 100;
    private static final String[] ASPECTS = {
            "Auto (fit)", "16:9", "4:3", "1:1", "2.35:1",
            "Zoom 105%", "Zoom 110%", "Zoom 125%", "Zoom 150%", "Fill (crop edges)"
    };

    private String mPendingPath = null;
    private String mPendingName = null;
    private String mPendingAudioUrl = null;
    private boolean mSponsorEnabled = true;
    private final List<long[]> mSponsorSegments = new ArrayList<>();
    private boolean mPendingFromContent = false;
    private ParcelFileDescriptor mPfd = null;
    private Uri mPendingContentUri = null;
    private long mLoadGeneration = 0;

    private final Runnable mHideControls = new Runnable() {
        @Override
        public void run() {
            if (mControls == null) return;
            if (!mFileLoaded || mPaused || mEof) return;
            mControls.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
                @Override
                public void run() {
                    if (mControls != null && mControls.getAlpha() == 0f) {
                        mControls.setVisibility(View.INVISIBLE);
                    }
                }
            }).start();
        }
    };

    private final Runnable mHudHide = new Runnable() {
        @Override
        public void run() {
            if (mHud == null) return;
            mHud.animate().cancel();
            mHud.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
                @Override
                public void run() {
                    if (mHud != null && mHud.getAlpha() == 0f) mHud.setVisibility(View.INVISIBLE);
                }
            }).start();
        }
    };

    private final Runnable mSleepTimerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mInitialized || !mFileLoaded) return;
            try {
                MPVLib.INSTANCE.setPropertyBoolean("pause", true);
            } catch (Throwable ignored) {
            }
            showHud("Sleep timer: paused", 2500);
            showControls(false);
        }
    };

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        buildUi();
        initMpv();
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isInPictureInPictureMode()) {
            hideSystemBars();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        savePositionNow();
    }

    private void savePositionNow() {
        if (!mVideoId.isEmpty() && mDuration > 0 && mPosition > 0) {
            Store.setPosition(this, mVideoId, mPosition, mDuration);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        savePositionNow();
        if (mInitialized && mFileLoaded && !mPaused) {
            try {
                MPVLib.INSTANCE.setPropertyBoolean("pause", true);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (mFileLoaded && !mPaused && !mEof && !isInPictureInPictureMode()) {
            enterPip();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPip, Configuration newConfig) {
        super.onPictureInPictureModeChanged(inPip, newConfig);
        mInPip = inPip;
        if (inPip) {
            mUi.removeCallbacks(mHideControls);
            mUi.removeCallbacks(mHudHide);
            if (mControls != null) mControls.setVisibility(View.GONE);
            if (mHud != null) mHud.setVisibility(View.GONE);
            if (mWelcome != null) mWelcome.setVisibility(View.GONE);
        } else {
            mInPip = false;
            if (mFileLoaded && mControls != null) {
                mControls.setVisibility(View.VISIBLE);
                mControls.setAlpha(1f);
                showControls(true);
            }
            hideSystemBars();
        }
    }

    private void enterPip() {
        if (mInPip || isInPictureInPictureMode()) return;
        if (!mFileLoaded) {
            showHud("Start a video first", 1600);
            return;
        }
        try {
            PictureInPictureParams params = new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(16, 9))
                    .build();
            setPictureInPictureParams(params);
            enterPictureInPictureMode(params);
        } catch (Throwable t) {
            showHud("Picture-in-picture is unavailable here", 1800);
            Log.w(TAG, "PiP failed", t);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && !isInPictureInPictureMode()) hideSystemBars();
    }

    @Override
    protected void onDestroy() {
        if (!mVideoId.isEmpty() && mDuration > 0 && mPosition > 0) {
            Store.setPosition(this, mVideoId, mPosition, mDuration);
        }
        mUi.removeCallbacksAndMessages(null);
        try {
            MPVLib.removeObserver(this);
            MPVLib.removeLogObserver(this);
        } catch (Throwable ignored) {
        }
        if (mInitialized) {
            try {
                MPVLib.INSTANCE.command(new String[]{"quit"});
            } catch (Throwable ignored) {
            }
            try {
                MPVLib.INSTANCE.destroy();
            } catch (Throwable ignored) {
            }
            mInitialized = false;
        }
        closePfd();
        deleteCacheFiles();
        super.onDestroy();
    }

    private void hideSystemBars() {
        try {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars()
                        | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------
    // UI
    // ------------------------------------------------------------------

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView textButton(String label, boolean primary) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextSize(16);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        b.setTextColor(primary ? FG_DARK : FG);
        b.setBackground(rounded(primary ? ACCENT : KEY, 14));
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setClickable(true);
        b.setFocusable(true);
        b.setMinHeight(dp(50));
        b.setIncludeFontPadding(false);
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    view.setAlpha(0.82f);
                    view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(70).start();
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    view.setAlpha(1f);
                    view.animate().scaleX(1f).scaleY(1f).setDuration(110).start();
                }
                return false;
            }
        });
        return b;
    }

    // ------------------------------------------------------------------
    // VLC-style gestures, HUD and player menu
    // ------------------------------------------------------------------

    private void setupSurfaceGestures() {
        mGestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }
        });
        mGestureDetector.setOnDoubleTapListener(new GestureDetector.OnDoubleTapListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                toggleControls();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (!mFileLoaded || !mInitialized) return true;
                float x = e.getX();
                int w = mSurface.getWidth();
                if (w > 0 && x < w * 0.35f) {
                    seekRelative(-10.0);
                    showHud("« 10s", 900);
                } else if (w > 0 && x > w * 0.65f) {
                    seekRelative(10.0);
                    showHud("10s »", 900);
                } else {
                    togglePlayPause();
                    showHud(mPaused ? "Paused" : "Play", 900);
                }
                return true;
            }

            @Override
            public boolean onDoubleTapEvent(MotionEvent e) {
                return false;
            }
        });
        mSurface.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                mGestureDetector.onTouchEvent(ev);
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        mGestureMoved = false;
                        mGestureMode = 0;
                        mGestureStartX = ev.getX();
                        mGestureStartY = ev.getY();
                        mGestureStartPos = mPosition;
                        mGestureStartVolume = getVolume();
                        mGestureStartBrightness = currentBrightness();
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        if (!mInitialized || !mFileLoaded) return true;
                        float dx = ev.getX() - mGestureStartX;
                        float dy = ev.getY() - mGestureStartY;
                        int threshold = dp(24);
                        if (!mGestureMoved && dx * dx + dy * dy < threshold * threshold) return true;
                        if (!mGestureMoved) {
                            mGestureMoved = true;
                            if (Math.abs(dx) > Math.abs(dy)) {
                                mGestureMode = 1;
                            } else if (mGestureStartX > mSurface.getWidth() * 0.5f) {
                                mGestureMode = 2;
                            } else {
                                mGestureMode = 3;
                            }
                        }
                        if (mGestureMode == 1) {
                            int w = Math.max(1, mSurface.getWidth());
                            double delta = dx / (double) w * 120.0;
                            double target = mGestureStartPos + delta;
                            if (target < 0) target = 0;
                            if (mDuration > 0 && target > mDuration) target = mDuration;
                            mGestureTargetPos = target;
                            showHud((delta >= 0 ? "Seek forward  " : "Seek back  ") + formatTime(target), 900);
                        } else if (mGestureMode == 2) {
                            int h = Math.max(1, mSurface.getHeight());
                            double delta = -(dy / (h * 0.6)) * 100.0;
                            double vol = mGestureStartVolume + delta;
                            if (vol < 0) vol = 0;
                            if (vol > 100) vol = 100;
                            setVolume(vol);
                            showHud("Volume " + Math.round(vol) + "%", 900);
                        } else {
                            int h = Math.max(1, mSurface.getHeight());
                            double delta = -(dy / (h * 0.6));
                            double br = mGestureStartBrightness + delta;
                            if (br < 0.02) br = 0.02;
                            if (br > 1.0) br = 1.0;
                            setBrightness(br);
                            showHud("Brightness " + Math.round(br * 100) + "%", 900);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (mGestureMode == 1 && mGestureMoved && mInitialized && mFileLoaded) {
                            seekTo(mGestureTargetPos);
                            showHud("Seek " + formatTime(mGestureTargetPos), 900);
                        }
                        mGestureMode = 0;
                        mGestureMoved = false;
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        mGestureMode = 0;
                        mGestureMoved = false;
                        return true;
                }
                return true;
            }
        });
    }

    private void showHud(String text, int durationMs) {
        if (mHud == null) return;
        mUi.removeCallbacks(mHudHide);
        mHud.animate().cancel();
        mHud.setText(text);
        mHud.setAlpha(1f);
        mHud.setVisibility(View.VISIBLE);
        mUi.postDelayed(mHudHide, Math.max(500, durationMs));
    }

    private double getVolume() {
        try {
            Double v = MPVLib.INSTANCE.getPropertyDouble("volume");
            if (v != null) {
                mVolume = v;
                return v;
            }
        } catch (Throwable ignored) {
        }
        return mVolume;
    }

    private void setVolume(double volume) {
        if (volume < 0) volume = 0;
        if (volume > 100) volume = 100;
        mVolume = volume;
        try {
            MPVLib.INSTANCE.setPropertyDouble("volume", volume);
        } catch (Throwable ignored) {
        }
    }

    private double currentBrightness() {
        try {
            float b = getWindow().getAttributes().screenBrightness;
            if (b >= 0) return b;
            int sys = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
            return Math.max(0.05, Math.min(1.0, sys / 255.0));
        } catch (Throwable ignored) {
            return 0.5;
        }
    }

    private void setBrightness(double value) {
        if (value < 0.02) value = 0.02;
        if (value > 1.0) value = 1.0;
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = (float) value;
            getWindow().setAttributes(lp);
        } catch (Throwable ignored) {
        }
    }

    private static String speedText(double s) {
        if (Math.abs(s - Math.round(s)) < 0.005) {
            return String.format(Locale.US, "%.0f", s) + "x";
        }
        String t = String.format(Locale.US, "%.2f", s);
        while (t.endsWith("0")) t = t.substring(0, t.length() - 1);
        if (t.endsWith(".")) t = t.substring(0, t.length() - 1);
        return t + "x";
    }

    private void showMoreMenu() {
        final List<String> list = new ArrayList<>();
        list.add("Aspect ratio & zoom");
        list.add("Playback speed (" + speedText(mPlaybackSpeed) + ")");
        list.add("Rotate screen");
        list.add("Picture-in-picture");
        list.add("Sleep timer");
        if (!mYouTubeMode) {
            list.add("Open file");
            list.add("Open stream URL");
        }
        list.add("Playback info");
        final String[] items = list.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("Player menu")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String choice = items[which];
                        if (choice.startsWith("Aspect")) {
                            showAspectDialog();
                        } else if (choice.startsWith("Playback speed")) {
                            showSpeedDialog();
                        } else if (choice.startsWith("Rotate")) {
                            toggleOrientation();
                        } else if (choice.startsWith("Picture-in-picture")) {
                            enterPip();
                        } else if (choice.startsWith("Sleep")) {
                            showSleepDialog();
                        } else if (choice.startsWith("Open file")) {
                            pickFile();
                        } else if (choice.startsWith("Open stream")) {
                            promptUrl();
                        } else {
                            showPlaybackInfo();
                        }
                    }
                })
                .show();
    }

    private void showAspectDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Aspect ratio & zoom")
                .setSingleChoiceItems(ASPECTS, mAspectIndex, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        applyAspect(which);
                        dialog.dismiss();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void applyAspect(int index) {
        if (index < 0 || index >= ASPECTS.length) return;
        mAspectIndex = index;
        try {
            MPVLib.INSTANCE.setPropertyString("video-aspect-override", "no");
            MPVLib.INSTANCE.setPropertyDouble("panscan", 0.0);
            MPVLib.INSTANCE.setPropertyDouble("video-zoom", 0.0);
            if (index == 1) {
                MPVLib.INSTANCE.setPropertyString("video-aspect-override", "16:9");
            } else if (index == 2) {
                MPVLib.INSTANCE.setPropertyString("video-aspect-override", "4:3");
            } else if (index == 3) {
                MPVLib.INSTANCE.setPropertyString("video-aspect-override", "1:1");
            } else if (index == 4) {
                MPVLib.INSTANCE.setPropertyString("video-aspect-override", "2.35:1");
            } else if (index == 5) {
                MPVLib.INSTANCE.setPropertyDouble("video-zoom", 0.05);
            } else if (index == 6) {
                MPVLib.INSTANCE.setPropertyDouble("video-zoom", 0.10);
            } else if (index == 7) {
                MPVLib.INSTANCE.setPropertyDouble("video-zoom", 0.25);
            } else if (index == 8) {
                MPVLib.INSTANCE.setPropertyDouble("video-zoom", 0.50);
            } else if (index == 9) {
                MPVLib.INSTANCE.setPropertyDouble("panscan", 0.25);
            }
        } catch (Throwable ignored) {
        }
        showHud("Aspect: " + ASPECTS[index], 1200);
        showControls(true);
    }

    private void showSpeedDialog() {
        final double[] speeds = {0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0};
        final String[] labels = new String[speeds.length];
        int checked = 3;
        for (int i = 0; i < speeds.length; i++) {
            labels[i] = speedText(speeds[i]);
            if (Math.abs(speeds[i] - mPlaybackSpeed) < 0.005) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Playback speed")
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        applySpeed(speeds[which]);
                        dialog.dismiss();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void applySpeed(double speed) {
        mPlaybackSpeed = speed;
        try {
            MPVLib.INSTANCE.setPropertyDouble("speed", speed);
        } catch (Throwable ignored) {
        }
        updateSpeedLabel();
        showHud("Speed " + speedText(speed), 1000);
        showControls(true);
    }

    private void showSleepDialog() {
        final String[] labels = {"Off", "5 minutes", "10 minutes", "15 minutes", "30 minutes", "45 minutes", "60 minutes", "End of video"};
        final long[] mins = {0, 5, 10, 15, 30, 45, 60, 0};
        new AlertDialog.Builder(this)
                .setTitle("Sleep timer")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        mUi.removeCallbacks(mSleepTimerRunnable);
                        if (which == 0) {
                            showHud("Sleep timer off", 1200);
                        } else if (which == 7) {
                            showHud("Sleep timer: pause at end of video", 1800);
                        } else {
                            mUi.postDelayed(mSleepTimerRunnable, mins[which] * 60000L);
                            showHud("Sleep timer: " + labels[which], 1600);
                        }
                        showControls(true);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void toggleOrientation() {
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (landscape) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            showHud("Portrait", 1200);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            showHud("Landscape", 1200);
        }
        showControls(true);
    }

    private void showPlaybackInfo() {
        StringBuilder sb = new StringBuilder();
        sb.append(mCurrentName == null || mCurrentName.isEmpty() ? "(untitled)" : mCurrentName).append("\n\n");
        if (mDuration > 0) {
            sb.append("Time: ").append(formatTime(mPosition)).append(" / ").append(formatTime(mDuration)).append("\n");
        }
        sb.append("Speed: ").append(speedText(mPlaybackSpeed)).append("\n");
        sb.append("Volume: ").append(Math.round(getVolume())).append("%\n");
        sb.append("Aspect: ").append(ASPECTS[mAspectIndex]).append("\n\n");
        sb.append("Double-tap sides: seek ±10s\n");
        sb.append("Swipe sideways: seek\n");
        sb.append("Swipe right side: volume\n");
        sb.append("Swipe left side: brightness");
        new AlertDialog.Builder(this)
                .setTitle("Playback info")
                .setMessage(sb.toString())
                .setPositiveButton("OK", null)
                .show();
    }

    private void maybeResumePosition() {
        if (mResumeChecked || mVideoId.isEmpty() || mDuration <= 0) return;
        mResumeChecked = true;
        final double saved = Store.getPosition(this, mVideoId);
        if (saved > 5 && saved < mDuration - 8) {
            mUi.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!mInitialized || !mFileLoaded || mPaused) return;
                    seekTo(saved);
                    showHud("Resumed at " + formatTime(saved), 1800);
                }
            }, 350);
        }
    }

    private void buildUi() {
        mRoot = new FrameLayout(this);
        mRoot.setBackgroundColor(BG);

        mSurface = new SurfaceView(this);
        mSurface.getHolder().addCallback(this);
        mSurface.setKeepScreenOn(true);
        setupSurfaceGestures();
        mRoot.addView(mSurface, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Welcome / empty state
        mWelcome = new LinearLayout(this);
        mWelcome.setOrientation(LinearLayout.VERTICAL);
        mWelcome.setGravity(Gravity.CENTER_HORIZONTAL);
        mWelcome.setPadding(dp(28), dp(28), dp(28), dp(28));

        TextView logo = new TextView(this);
        logo.setText("▶");
        logo.setTextSize(68);
        logo.setTextColor(ACCENT);
        logo.setGravity(Gravity.CENTER);
        mWelcome.addView(logo);

        TextView appTitle = new TextView(this);
        appTitle.setText("Acreetion Player");
        appTitle.setTextSize(28);
        appTitle.setTextColor(FG);
        appTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        appTitle.setGravity(Gravity.CENTER);
        appTitle.setPadding(0, dp(8), 0, dp(4));
        mWelcome.addView(appTitle);

        TextView sub = new TextView(this);
        sub.setText("Video & audio player powered by mpv");
        sub.setTextSize(14);
        sub.setTextColor(MUTED);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 0, 0, dp(26));
        mWelcome.addView(sub);

        TextView openFile = textButton("Open a video or audio file", true);
        openFile.setTextSize(17);
        openFile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickFile();
            }
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(dp(300), dp(58));
        mWelcome.addView(openFile, olp);

        TextView openUrl = textButton("Open a stream URL", false);
        openUrl.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                promptUrl();
            }
        });
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(dp(300), dp(54));
        ulp.topMargin = dp(12);
        mWelcome.addView(openUrl, ulp);

        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.gravity = Gravity.CENTER;
        mRoot.addView(mWelcome, wlp);

        // Playback controls overlay
        mControls = new FrameLayout(this);
        mControls.setVisibility(View.GONE);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(PANEL);
        topBar.setPadding(dp(10), dp(18), dp(10), dp(10));

        TextView back = textButton("Back", false);
        back.setTextSize(14);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        topBar.addView(back, new LinearLayout.LayoutParams(dp(72), dp(46)));

        mTitle = new TextView(this);
        mTitle.setTextColor(FG);
        mTitle.setTextSize(16);
        mTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mTitle.setSingleLine(true);
        mTitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        mTitle.setPadding(dp(10), 0, dp(10), 0);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        topBar.addView(mTitle, tlp);

        mPipBtn = textButton("PiP", false);
        mPipBtn.setTextSize(12);
        mPipBtn.setContentDescription("Picture in picture");
        mPipBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                enterPip();
            }
        });
        topBar.addView(mPipBtn, new LinearLayout.LayoutParams(dp(48), dp(46)));

        mMoreBtn = textButton("⋮", false);
        mMoreBtn.setTextSize(24);
        mMoreBtn.setPadding(0, 0, 0, dp(6));
        mMoreBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMoreMenu();
            }
        });
        topBar.addView(mMoreBtn, new LinearLayout.LayoutParams(dp(58), dp(46)));

        mControls.addView(topBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(PANEL);
        bottom.setPadding(dp(12), dp(8), dp(12), dp(26));

        mStatus = new TextView(this);
        mStatus.setTextColor(MUTED);
        mStatus.setTextSize(12);
        mStatus.setSingleLine(true);
        mStatus.setEllipsize(TextUtils.TruncateAt.END);
        mStatus.setText("");
        bottom.addView(mStatus, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mSeekBar = new SeekBar(this);
        mSeekBar.setMax(1000);
        mSeekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        mSeekBar.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        mSeekBar.setProgressBackgroundTintList(
                android.content.res.ColorStateList.valueOf(0xFF3A4A44));
        mSeekBar.setPadding(0, dp(6), 0, dp(4));
        mSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && mDuration > 0) {
                    mTime.setText(formatTime(mDuration * progress / 1000.0));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                mUserSeeking = true;
                mUi.removeCallbacks(mHideControls);
                showControls(false);
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                mUserSeeking = false;
                if (mDuration > 0) {
                    seekTo(mDuration * seekBar.getProgress() / 1000.0);
                }
                showControls(true);
            }
        });
        bottom.addView(mSeekBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        mTime = new TextView(this);
        mTime.setText("0:00");
        mTime.setTextColor(MUTED);
        mTime.setTextSize(12);
        timeRow.addView(mTime, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View spacer = new View(this);
        timeRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        mDurationText = new TextView(this);
        mDurationText.setText("0:00");
        mDurationText.setTextColor(MUTED);
        mDurationText.setTextSize(12);
        timeRow.addView(mDurationText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bottom.addView(timeRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(0, dp(8), 0, 0);

        TextView rewind = textButton("-10s", false);
        rewind.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekRelative(-10.0);
            }
        });
        buttons.addView(rewind, buttonLp(1f, 0));

        mPlayPause = textButton("Play", true);
        mPlayPause.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlayPause();
            }
        });
        buttons.addView(mPlayPause, buttonLp(1.2f, 4));

        TextView forward = textButton("+10s", false);
        forward.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekRelative(10.0);
            }
        });
        buttons.addView(forward, buttonLp(1f, 4));

        mSpeedBtn = textButton("1x", false);
        mSpeedBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSpeedDialog();
            }
        });
        buttons.addView(mSpeedBtn, buttonLp(1f, 4));

        bottom.addView(buttons, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mControls.addView(bottom, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        mRoot.addView(mControls, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mHud = new TextView(this);
        mHud.setTextSize(21);
        mHud.setTextColor(FG);
        mHud.setGravity(Gravity.CENTER);
        mHud.setPadding(dp(20), dp(12), dp(20), dp(12));
        mHud.setBackground(rounded(0xCC000000, 16));
        mHud.setVisibility(View.GONE);
        mHud.setClickable(false);
        mHud.setFocusable(false);
        FrameLayout.LayoutParams hudLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hudLp.gravity = Gravity.CENTER;
        mRoot.addView(mHud, hudLp);

        setContentView(mRoot);
    }

    private LinearLayout.LayoutParams buttonLp(float weight, int leftMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(56), weight);
        lp.leftMargin = dp(leftMarginDp);
        return lp;
    }

    private void showControls(boolean autoHide) {
        if (mControls == null) return;
        mUi.removeCallbacks(mHideControls);
        mControls.animate().cancel();
        mControls.setAlpha(1f);
        if (mControls.getVisibility() != View.VISIBLE) {
            mControls.setVisibility(View.VISIBLE);
        }
        if (autoHide && mFileLoaded && !mPaused && !mEof) {
            mUi.postDelayed(mHideControls, 3800);
        }
    }

    private void hideControlsNow() {
        mUi.removeCallbacks(mHideControls);
        if (mControls == null) return;
        mControls.animate().cancel();
        mControls.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
            @Override
            public void run() {
                if (mControls != null && mControls.getAlpha() == 0f) {
                    mControls.setVisibility(View.INVISIBLE);
                }
            }
        }).start();
    }

    private void toggleControls() {
        if (mWelcome != null && mWelcome.getVisibility() == View.VISIBLE) return;
        if (mControls.getVisibility() == View.VISIBLE && mControls.getAlpha() > 0.5f) {
            hideControlsNow();
        } else {
            showControls(true);
        }
    }

    private void setStatus(String text) {
        if (mStatus != null) {
            mStatus.setText(text == null ? "" : text);
        }
    }

    private void toast(String text) {
        try {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------
    // mpv setup
    // ------------------------------------------------------------------

    private void initMpv() {
        try {
            copyAsset("cacert.pem");
            MPVLib.INSTANCE.create(getApplicationContext());
            MPVLib.INSTANCE.setOptionString("config", "no");
            MPVLib.INSTANCE.setOptionString("profile", "fast");
            MPVLib.INSTANCE.setOptionString("vo", "gpu");
            MPVLib.INSTANCE.setOptionString("gpu-context", "android");
            MPVLib.INSTANCE.setOptionString("opengl-es", "yes");
            MPVLib.INSTANCE.setOptionString("hwdec", "mediacodec,mediacodec-copy");
            MPVLib.INSTANCE.setOptionString("hwdec-codecs",
                    "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1");
            MPVLib.INSTANCE.setOptionString("ao", "audiotrack,opensles");
            MPVLib.INSTANCE.setOptionString("audio-set-media-role", "yes");
            MPVLib.INSTANCE.setOptionString("tls-verify", "yes");
            MPVLib.INSTANCE.setOptionString("tls-ca-file",
                    new File(getFilesDir(), "cacert.pem").getAbsolutePath());
            MPVLib.INSTANCE.setOptionString("input-default-bindings", "no");
            MPVLib.INSTANCE.setOptionString("save-position-on-quit", "no");
            MPVLib.INSTANCE.setOptionString("force-window", "no");
            MPVLib.INSTANCE.setOptionString("idle", "once");
            MPVLib.INSTANCE.setOptionString("keep-open", "yes");
            MPVLib.INSTANCE.setOptionString("osc", "no");
            MPVLib.INSTANCE.setOptionString("osd-level", "0");
            MPVLib.INSTANCE.setOptionString("demuxer-max-bytes", "67108864");
            MPVLib.INSTANCE.setOptionString("demuxer-max-back-bytes", "67108864");
            MPVLib.INSTANCE.setOptionString("user-agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36");
            try {
                MPVLib.INSTANCE.setOptionString("referrer", "https://www.youtube.com/");
            } catch (Throwable ignored) {
            }
            MPVLib.INSTANCE.setOptionString("screenshot-directory",
                    getFilesDir().getAbsolutePath());
            MPVLib.INSTANCE.init();
            MPVLib.addObserver(this);
            MPVLib.addLogObserver(this);
            MPVLib.INSTANCE.observeProperty("time-pos", FMT_DOUBLE);
            MPVLib.INSTANCE.observeProperty("duration", FMT_DOUBLE);
            MPVLib.INSTANCE.observeProperty("pause", FMT_FLAG);
            MPVLib.INSTANCE.observeProperty("paused-for-cache", FMT_FLAG);
            MPVLib.INSTANCE.observeProperty("media-title", FMT_STRING);
            MPVLib.INSTANCE.observeProperty("eof-reached", FMT_FLAG);
            mInitialized = true;
        } catch (Throwable t) {
            Log.e(TAG, "mpv init failed", t);
            setStatus("Player engine failed to start: " + t.getMessage());
            toast("Player engine failed to start");
        }
    }

    private void copyAsset(String name) throws Exception {
        File out = new File(getFilesDir(), name);
        if (out.exists() && out.length() > 1000) return;
        InputStream in = null;
        OutputStream os = null;
        try {
            in = getAssets().open(name);
            os = new FileOutputStream(out);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
            }
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
            try {
                if (os != null) os.close();
            } catch (Exception ignored) {
            }
        }
    }

    // ------------------------------------------------------------------
    // Surface callbacks
    // ------------------------------------------------------------------

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        mSurfaceReady = true;
        try {
            MPVLib.INSTANCE.attachSurface(holder.getSurface());
            MPVLib.INSTANCE.setOptionString("force-window", "yes");
            MPVLib.INSTANCE.setPropertyString("vo", "gpu");
        } catch (Throwable t) {
            Log.e(TAG, "attach surface failed", t);
        }
        if (mPendingPath != null) {
            String path = mPendingPath;
            String name = mPendingName;
            boolean fc = mPendingFromContent;
            mPendingPath = null;
            playPath(path, name, fc);
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        try {
            MPVLib.INSTANCE.setPropertyString("android-surface-size", width + "x" + height);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        mSurfaceReady = false;
        try {
            MPVLib.INSTANCE.setPropertyString("vo", "null");
            MPVLib.INSTANCE.setPropertyString("force-window", "no");
            MPVLib.INSTANCE.detachSurface();
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------
    // Opening media
    // ------------------------------------------------------------------

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        if (intent.hasExtra("video_url")) {
            handleYouTubeIntent(intent);
            return;
        }
        mYouTubeMode = false;
        mVideoId = "";
        String action = intent.getAction();
        Uri uri = null;
        if (Intent.ACTION_VIEW.equals(action)) {
            uri = intent.getData();
        } else if (Intent.ACTION_SEND.equals(action)) {
            Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri) uri = (Uri) extra;
        }
        if (uri != null) {
            openUri(uri);
        }
    }

    private void handleYouTubeIntent(Intent intent) {
        String videoUrl = intent.getStringExtra("video_url");
        if (videoUrl == null || videoUrl.isEmpty()) {
            toast("No stream URL");
            return;
        }
        String audioUrl = intent.getStringExtra("audio_url");
        if (audioUrl != null && audioUrl.trim().isEmpty()) audioUrl = null;
        String title = intent.getStringExtra("title");
        String vid = intent.getStringExtra("video_id");
        mPendingAudioUrl = audioUrl;
        mVideoId = vid == null ? "" : vid;
        mResumeChecked = false;
        mYouTubeMode = true;
        mMediaTitle = "";
        if (mBtnOpen != null) mBtnOpen.setVisibility(View.GONE);
        if (mBtnUrl != null) mBtnUrl.setVisibility(View.GONE);
        mSponsorEnabled = intent.getBooleanExtra("sponsorblock", true);
        if (mSponsorEnabled && vid != null && !vid.isEmpty()) fetchSponsorSegments(vid);
        if (mWelcome != null) mWelcome.setVisibility(View.GONE);
        playPath(videoUrl, title == null || title.isEmpty() ? "Acreetion YouTube" : title, false);
    }

    private void fetchSponsorSegments(final String videoId) {
        new Thread(new Runnable() {
            @Override public void run() {
                HttpURLConnection conn = null;
                try {
                    String cats = URLEncoder.encode("[\"sponsor\",\"selfpromo\",\"interaction\",\"intro\",\"outro\",\"music_offtopic\",\"preview\",\"filler\"]", "UTF-8");
                    URL url = new URL("https://sponsor.ajay.app/api/skipSegments?videoID=" + URLEncoder.encode(videoId, "UTF-8") + "&categories=" + cats);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(12000);
                    conn.setReadTimeout(15000);
                    conn.setRequestProperty("User-Agent", "AcreetionYouTube/2.0");
                    int code = conn.getResponseCode();
                    if (code < 200 || code >= 300) return;
                    InputStream in = conn.getInputStream();
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                    in.close();
                    JSONArray arr = new JSONArray(bos.toString("UTF-8"));
                    final List<long[]> segs = new ArrayList<>();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        JSONArray sg = o.optJSONArray("segments");
                        if (sg == null) continue;
                        for (int j = 0; j < sg.length(); j++) {
                            JSONObject sObj = sg.optJSONObject(j);
                            if (sObj == null) continue;
                            JSONArray seg = sObj.optJSONArray("segment");
                            if (seg == null || seg.length() < 2) continue;
                            double a = seg.optDouble(0, -1);
                            double b = seg.optDouble(1, -1);
                            if (a >= 0 && b > a) segs.add(new long[]{Math.round(a * 1000.0), Math.round(b * 1000.0)});
                        }
                    }
                    if (!segs.isEmpty()) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                mSponsorSegments.clear();
                                mSponsorSegments.addAll(segs);
                            }
                        });
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        }).start();
    }

    private void pickFile() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                    "video/*", "audio/*", "application/octet-stream"
            });
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_OPEN);
        } catch (Throwable t) {
            toast("No file picker available");
        }
    }

    private void promptUrl() {
        final EditText input = new EditText(this);
        input.setHint("https://... or rtsp://...");
        input.setTextSize(16);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine(true);
        int pad = dp(16);
        input.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this)
                .setTitle("Open stream URL")
                .setView(input)
                .setPositiveButton("Open", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        String url = input.getText() == null ? "" : input.getText().toString().trim();
                        if (!url.isEmpty()) {
                            openUri(Uri.parse(url));
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OPEN && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) openUri(uri);
        }
    }

    private void openUri(Uri uri) {
        if (uri == null) return;
        String scheme = uri.getScheme() == null ? "" : uri.getScheme();
        if ("content".equals(scheme)) {
            try {
                String name = queryDisplayName(uri);
                ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(uri, "r");
                if (pfd == null) {
                    toast("Could not open file");
                    return;
                }
                closePfd();
                mPfd = pfd;
                mPendingContentUri = uri;
                String display = (name == null || name.isEmpty()) ? "Media" : name;
                playPath("fd://" + pfd.getFd(), display, true);
            } catch (Throwable t) {
                Log.e(TAG, "open content uri failed", t);
                toast("Could not open file");
            }
        } else if ("file".equals(scheme)) {
            String path = uri.getPath();
            if (path != null) {
                playPath(path, new File(path).getName(), false);
            }
        } else {
            String last = uri.getLastPathSegment();
            playPath(uri.toString(), (last == null || last.isEmpty()) ? uri.toString() : last, false);
        }
    }

    private String queryDisplayName(Uri uri) {
        Cursor c = null;
        try {
            ContentResolver cr = getContentResolver();
            c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String s = c.getString(idx);
                    if (s != null && !s.isEmpty()) return s;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                if (c != null) c.close();
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private void playPath(String path, String displayName, boolean fromContent) {
        if (!mInitialized) {
            toast("Player not ready");
            return;
        }
        if (path == null || path.isEmpty()) return;
        mCurrentName = displayName == null ? "" : displayName;
        mMediaTitle = "";
        mFileLoaded = false;
        mEof = false;
        mPaused = false;
        mBuffering = false;
        mDuration = 0.0;
        mPosition = 0.0;
        mUserSeeking = false;
        final long gen = ++mLoadGeneration;
        if (!fromContent) {
            mPendingContentUri = null;
            closePfd();
        }
        mTitle.setText(mCurrentName);
        mSeekBar.setProgress(0);
        mTime.setText("0:00");
        mDurationText.setText("0:00");
        mStatus.setText("Loading...");
        mPlayPause.setText("Play");
        mWelcome.setVisibility(View.GONE);
        updateSpeedLabel();
        if (!mSurfaceReady) {
            mPendingPath = path;
            mPendingName = mCurrentName;
            mPendingFromContent = fromContent;
            return;
        }
        mPendingPath = null;
        try {
            MPVLib.INSTANCE.command(new String[]{"loadfile", path, "replace"});
        } catch (Throwable t) {
            setStatus("Could not load file");
            return;
        }
        showControls(true);
        if (fromContent && mPendingContentUri != null) {
            final Uri copyUri = mPendingContentUri;
            final String copyName = mCurrentName;
            mUi.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (gen == mLoadGeneration && !mFileLoaded) {
                        startFallbackCopy(copyUri, copyName, gen);
                    }
                }
            }, 4200);
        } else {
            mUi.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (gen == mLoadGeneration && !mFileLoaded) {
                        setStatus("Could not play this file");
                        showControls(false);
                    }
                }
            }, 15000);
        }
    }

    private void startFallbackCopy(final Uri uri, final String name, final long gen) {
        if (gen != mLoadGeneration || mFileLoaded) return;
        setStatus("Preparing file...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                File out = new File(getCacheDir(), "play_" + gen + "_" + extensionOf(name));
                boolean ok = false;
                InputStream in = null;
                OutputStream os = null;
                try {
                    in = getContentResolver().openInputStream(uri);
                    if (in != null) {
                        os = new FileOutputStream(out);
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            os.write(buf, 0, n);
                        }
                        ok = true;
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "copy fallback failed", t);
                } finally {
                    try {
                        if (in != null) in.close();
                    } catch (Exception ignored) {
                    }
                    try {
                        if (os != null) os.close();
                    } catch (Exception ignored) {
                    }
                }
                final boolean fOk = ok;
                final File fOut = out;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != mLoadGeneration) {
                            //noinspection ResultOfMethodCallIgnored
                            fOut.delete();
                            return;
                        }
                        if (!fOk) {
                            setStatus("Could not read this file");
                            showControls(false);
                            return;
                        }
                        mPendingContentUri = null;
                        closePfd();
                        mFileLoaded = false;
                        mEof = false;
                        mStatus.setText("Loading...");
                        try {
                            MPVLib.INSTANCE.command(new String[]{
                                    "loadfile", fOut.getAbsolutePath(), "replace"
                            });
                        } catch (Throwable t) {
                            setStatus("Could not load file");
                            return;
                        }
                        mUi.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (gen == mLoadGeneration && !mFileLoaded) {
                                    setStatus("Could not play this file");
                                    showControls(false);
                                }
                            }
                        }, 15000);
                    }
                });
            }
        }, "AcrPlayerCopy").start();
    }

    private static String extensionOf(String name) {
        if (name == null) return "bin";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot >= name.length() - 1) return "bin";
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ext.length() && sb.length() < 8; i++) {
            char c = ext.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) sb.append(c);
        }
        return sb.length() == 0 ? "bin" : sb.toString();
    }

    private void deleteCacheFiles() {
        try {
            File[] files = getCacheDir().listFiles();
            if (files == null) return;
            for (File f : files) {
                if (f.getName().startsWith("play_")) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void closePfd() {
        if (mPfd != null) {
            try {
                mPfd.close();
            } catch (Throwable ignored) {
            }
            mPfd = null;
        }
    }

    // ------------------------------------------------------------------
    // Playback actions
    // ------------------------------------------------------------------

    private void togglePlayPause() {
        if (!mInitialized || !mFileLoaded) return;
        try {
            if (mEof) {
                MPVLib.INSTANCE.command(new String[]{"seek", "0", "absolute"});
                MPVLib.INSTANCE.setPropertyBoolean("pause", false);
            } else {
                MPVLib.INSTANCE.command(new String[]{"cycle", "pause"});
            }
        } catch (Throwable ignored) {
        }
        showControls(true);
    }

    private void seekRelative(double delta) {
        if (!mInitialized || !mFileLoaded) return;
        try {
            MPVLib.INSTANCE.command(new String[]{
                    "seek", String.format(Locale.US, "%.2f", delta)
            });
            if (mEof && delta < 0) {
                MPVLib.INSTANCE.setPropertyBoolean("pause", false);
            }
        } catch (Throwable ignored) {
        }
        showControls(true);
    }

    private void seekTo(double seconds) {
        if (!mInitialized || !mFileLoaded) return;
        if (seconds < 0) seconds = 0;
        try {
            MPVLib.INSTANCE.command(new String[]{
                    "seek", String.format(Locale.US, "%.3f", seconds), "absolute"
            });
            if (mEof) {
                MPVLib.INSTANCE.setPropertyBoolean("pause", false);
            }
        } catch (Throwable ignored) {
        }
        mPosition = seconds;
        mTime.setText(formatTime(seconds));
    }

    private void cycleSpeed() {
        if (!mInitialized) return;
        mSpeedIndex = (mSpeedIndex + 1) % mSpeeds.length;
        try {
            mPlaybackSpeed = Double.parseDouble(mSpeeds[mSpeedIndex]);
            MPVLib.INSTANCE.setPropertyDouble("speed", mPlaybackSpeed);
        } catch (Throwable ignored) {
        }
        updateSpeedLabel();
        showControls(true);
    }

    private void updateSpeedLabel() {
        if (mSpeedBtn != null) {
            mSpeedBtn.setText(speedText(mPlaybackSpeed));
        }
    }

    private void updatePlayButton() {
        if (mPlayPause != null) {
            mPlayPause.setText(mPaused || mEof ? "Play" : "Pause");
        }
    }

    private void updateTitle() {
        if (mTitle == null) return;
        if (!mYouTubeMode && mMediaTitle != null && !mMediaTitle.isEmpty()) {
            mTitle.setText(mMediaTitle);
        } else if (mCurrentName != null && !mCurrentName.isEmpty()) {
            mTitle.setText(mCurrentName);
        } else {
            mTitle.setText("Acreetion YouTube");
        }
    }

    private static String formatTime(double seconds) {
        if (seconds < 0 || Double.isNaN(seconds) || Double.isInfinite(seconds)) {
            return "0:00";
        }
        long total = Math.round(seconds);
        long h = total / 3600;
        long m = (total % 3600) / 60;
        long s = total % 60;
        if (h > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        }
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    // ------------------------------------------------------------------
    // mpv observers (called from mpv threads -> marshal to UI)
    // ------------------------------------------------------------------

    @Override
    public void event(final int eventId) {
        mUi.post(new Runnable() {
            @Override
            public void run() {
                if (eventId == MPV_EVENT_FILE_LOADED) {
                    mFileLoaded = true;
                    mEof = false;
                    try {
                        Double d = MPVLib.INSTANCE.getPropertyDouble("duration");
                        if (d != null && d > 0) {
                            mDuration = d;
                            mDurationText.setText(formatTime(mDuration));
                        }
                        Boolean p = MPVLib.INSTANCE.getPropertyBoolean("pause");
                        if (p != null) mPaused = p;
                    } catch (Throwable ignored) {
                    }
                    if (mPendingAudioUrl != null) {
                        final String au = mPendingAudioUrl;
                        mPendingAudioUrl = null;
                        try {
                            MPVLib.INSTANCE.command(new String[]{"audio-add", au, "select"});
                        } catch (Throwable ignored) {
                        }
                    }
                    maybeResumePosition();
                    updatePlayButton();
                    setStatus(mPaused ? "Paused" : "Playing");
                    showControls(true);
                } else if (eventId == MPV_EVENT_END_FILE) {
                    if (!mVideoId.isEmpty() && mDuration > 0) {
                        Store.setPosition(PlayerActivity.this, mVideoId, mDuration, mDuration);
                    }
                    if (!mEof) {
                        setStatus("Playback ended");
                    }
                    showControls(false);
                } else if (eventId == MPV_EVENT_SHUTDOWN) {
                    mFileLoaded = false;
                }
            }
        });
    }

    @Override
    public void eventProperty(final String property) {
        // no-value notification, not used
    }

    @Override
    public void eventProperty(final String property, final boolean value) {
        mUi.post(new Runnable() {
            @Override
            public void run() {
                if ("pause".equals(property)) {
                    mPaused = value;
                    updatePlayButton();
                    if (!mEof) {
                        setStatus(mBuffering ? "Buffering..." : (mPaused ? "Paused" : "Playing"));
                    }
                    if (mPaused) {
                        showControls(false);
                    } else {
                        showControls(true);
                    }
                } else if ("paused-for-cache".equals(property)) {
                    mBuffering = value;
                    if (value) {
                        setStatus("Buffering...");
                    } else if (mFileLoaded && !mEof) {
                        setStatus(mPaused ? "Paused" : "Playing");
                    }
                } else if ("eof-reached".equals(property)) {
                    mEof = value;
                    updatePlayButton();
                    if (value) {
                        setStatus("Ended");
                        showControls(false);
                    } else if (mFileLoaded) {
                        setStatus(mPaused ? "Paused" : "Playing");
                    }
                }
            }
        });
    }

    @Override
    public void eventProperty(final String property, final long value) {
        // not used
    }

    @Override
    public void eventProperty(final String property, final double value) {
        mUi.post(new Runnable() {
            @Override
            public void run() {
                if ("time-pos".equals(property)) {
                    mPosition = value;
                    if (mSponsorEnabled && !mUserSeeking && !mSponsorSegments.isEmpty()) {
                        for (int i = 0; i < mSponsorSegments.size(); i++) {
                            long[] seg = mSponsorSegments.get(i);
                            double start = seg[0] / 1000.0;
                            double end = seg[1] / 1000.0;
                            if (value >= start && value < end - 0.4) {
                                mSponsorSegments.remove(i);
                                seekTo(end);
                                toast("Skipped sponsor segment");
                                break;
                            }
                        }
                    }
                    if (!mUserSeeking && mDuration > 0) {
                        int prog = (int) Math.max(0, Math.min(1000,
                                Math.round(mPosition / mDuration * 1000.0)));
                        if (mSeekBar.getProgress() != prog) {
                            mSeekBar.setProgress(prog);
                        }
                        mTime.setText(formatTime(mPosition));
                    }
                } else if ("duration".equals(property)) {
                    if (value > 0) {
                        mDuration = value;
                        mDurationText.setText(formatTime(mDuration));
                    }
                }
            }
        });
    }

    @Override
    public void eventProperty(final String property, final String value) {
        mUi.post(new Runnable() {
            @Override
            public void run() {
                if ("media-title".equals(property) && value != null && !value.isEmpty()) {
                    if (!mYouTubeMode) mMediaTitle = value;
                    updateTitle();
                }
            }
        });
    }

    @Override
    public void logMessage(String prefix, int level, String text) {
        Log.d(TAG, (prefix == null ? "" : prefix) + ": " + (text == null ? "" : text));
    }
}
