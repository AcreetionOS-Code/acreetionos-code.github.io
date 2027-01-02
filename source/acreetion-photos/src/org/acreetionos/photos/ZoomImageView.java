package org.acreetionos.photos;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

/** Pinch-to-zoom, pan, double-tap zoom, and swipe navigation for the full-screen viewer. */
public final class ZoomImageView extends ImageView {
    public interface Listener {
        void onSingleTap();
        void onSwipeLeft();
        void onSwipeRight();
    }

    private final Matrix matrix = new Matrix();
    private final float[] vals = new float[9];
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private Listener listener;
    private float baseScale = 1f;
    private float maxZoom = 5f;
    private int viewW, viewH;
    private int drawW, drawH;

    public ZoomImageView(Context c) {
        super(c);
        setScaleType(ScaleType.MATRIX);
        setBackgroundColor(0xFF000000);
        setClickable(true);
        scaleDetector = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float cur = currentZoom();
                if (cur <= 0f) return false;
                float target = Math.max(1f, Math.min(maxZoom, cur * d.getScaleFactor()));
                float factor = target / cur;
                matrix.postScale(factor, factor, d.getFocusX(), d.getFocusY());
                constrain();
                setImageMatrix(matrix);
                return true;
            }
            @Override public void onScaleEnd(ScaleGestureDetector d) {
                if (currentZoom() <= 1.01f) resetMatrix();
            }
        });
        gestureDetector = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (listener != null) listener.onSingleTap();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (currentZoom() > 1.5f) {
                    resetMatrix();
                } else {
                    float cur = currentZoom();
                    if (cur > 0f) {
                        float factor = 2.5f / cur;
                        matrix.postScale(factor, factor, e.getX(), e.getY());
                        constrain();
                        setImageMatrix(matrix);
                    }
                }
                return true;
            }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (currentZoom() > 1.02f) {
                    matrix.postTranslate(-dx, -dy);
                    constrain();
                    setImageMatrix(matrix);
                    return true;
                }
                return false;
            }
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (currentZoom() <= 1.05f && Math.abs(vx) > 550 && Math.abs(vx) > Math.abs(vy)) {
                    if (listener != null) {
                        if (vx < 0) listener.onSwipeLeft();
                        else listener.onSwipeRight();
                    }
                    return true;
                }
                return false;
            }
        });
    }

    public void setListener(Listener l) {
        listener = l;
    }

    private float currentZoom() {
        Drawable d = getDrawable();
        if (d == null || baseScale == 0f) return 0f;
        matrix.getValues(vals);
        return vals[Matrix.MSCALE_X] / baseScale;
    }

    @Override public void setImageDrawable(Drawable drawable) {
        super.setImageDrawable(drawable);
        if (drawable != null) {
            drawW = drawable.getIntrinsicWidth();
            drawH = drawable.getIntrinsicHeight();
        }
        if (viewW > 0 && viewH > 0) resetMatrix();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        viewW = w;
        viewH = h;
        resetMatrix();
    }

    public void resetMatrix() {
        Drawable d = getDrawable();
        if (d == null || viewW <= 0 || viewH <= 0 || drawW <= 0 || drawH <= 0) {
            matrix.reset();
            setImageMatrix(matrix);
            return;
        }
        baseScale = Math.min((float) viewW / (float) drawW, (float) viewH / (float) drawH);
        matrix.reset();
        matrix.setScale(baseScale, baseScale);
        float dx = (viewW - drawW * baseScale) / 2f;
        float dy = (viewH - drawH * baseScale) / 2f;
        matrix.postTranslate(dx, dy);
        setImageMatrix(matrix);
    }

    private void constrain() {
        Drawable d = getDrawable();
        if (d == null) return;
        float zoom = currentZoom();
        if (zoom <= 1.001f) {
            resetMatrix();
            return;
        }
        if (zoom > maxZoom) {
            float factor = maxZoom / zoom;
            matrix.postScale(factor, factor, viewW / 2f, viewH / 2f);
        }
        RectF r = new RectF(0, 0, drawW, drawH);
        matrix.mapRect(r);
        float dx = 0f, dy = 0f;
        if (r.width() <= viewW) dx = (viewW - r.width()) / 2f - r.left;
        else if (r.left > 0) dx = -r.left;
        else if (r.right < viewW) dx = viewW - r.right;
        if (r.height() <= viewH) dy = (viewH - r.height()) / 2f - r.top;
        else if (r.top > 0) dy = -r.top;
        else if (r.bottom < viewH) dy = viewH - r.bottom;
        if (dx != 0f || dy != 0f) matrix.postTranslate(dx, dy);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        return true;
    }
}
