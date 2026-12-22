package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import java.util.Random;

/**
 * Light snowfall drawn over a card while a holiday gadget is active (Mobile 1 #78).
 * Purely visual: it takes no touches and never changes rewards. With animations turned
 * off in system settings (reduce motion) the flakes are drawn once and stay still.
 * The seed is fixed, so a still frame (and the shared card image) always looks the same.
 */
public class SnowfallView extends View {

    private static final int FLAKES = 28;
    private static final long SEED = 1225L;
    private static final long FRAME_MS = 33;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    // per flake: x and y as fractions of the view, radius in px, fall speed in fractions/s, drift
    // phase, rotation and spin (radians, radians/s)
    private final float[] fx = new float[FLAKES], fy = new float[FLAKES], fr = new float[FLAKES],
            fv = new float[FLAKES], fp = new float[FLAKES], fo = new float[FLAKES], fs = new float[FLAKES];
    // six arms, each with a small V near its tip: 3 segments of 4 coordinates per arm
    private final float[] lines = new float[6 * 3 * 4];
    private final float minStroke;
    private final int[] fa = new int[FLAKES];
    private long lastFrameMs = 0;
    private boolean animate;
    private int baseAlpha = 255;
    private final android.graphics.Rect visibleRect = new android.graphics.Rect();
    private final Runnable tick = this::invalidate;
    private final android.view.ViewTreeObserver.OnScrollChangedListener onScroll = this::resume;

    public SnowfallView(Context ctx) { this(ctx, null); }

    public SnowfallView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        float dp = getResources().getDisplayMetrics().density;
        minStroke = dp;
        Random r = new Random(SEED);
        for (int i = 0; i < FLAKES; i++) {
            // one flake per column slice, so the whole width gets snow (pure random left gaps)
            fx[i] = (i + r.nextFloat()) / FLAKES;
            fy[i] = r.nextFloat();
            float size = r.nextFloat();
            fr[i] = (3.5f + size * 4.5f) * dp;
            // smaller flakes are fainter, so the snow reads as depth rather than noise
            fa[i] = 120 + (int) (size * 100);
            fv[i] = 0.04f + r.nextFloat() * 0.06f;
            fp[i] = r.nextFloat() * 6.28f;
            fo[i] = r.nextFloat() * 1.05f;
            fs[i] = (r.nextFloat() - 0.5f) * 0.8f;
        }
        paint.setColor(0xFFFFFFFF);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Flake colour: white on dark art (share card), a soft blue-grey on light surfaces. */
    public void setFlakeColor(int color) {
        baseAlpha = android.graphics.Color.alpha(color);
        paint.setColor(color);
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        animate = !ArenaMoveArt.reduceMotion(getContext());
        lastFrameMs = 0;
        // the frame loop stops while scrolled out of sight; a scroll brings it back
        getViewTreeObserver().addOnScrollChangedListener(onScroll);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnScrollChangedListener(onScroll);
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            // pick up a reduce-motion change made while the screen was in the background
            animate = !ArenaMoveArt.reduceMotion(getContext());
            resume();
        } else {
            removeCallbacks(tick);
        }
    }

    /**
     * The window loses focus when the screen is paused but still visible: a dialog over it,
     * split screen, the notification shade. Snow nobody is looking at stops; focus resumes it.
     */
    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) resume(); else removeCallbacks(tick);
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) resume(); else removeCallbacks(tick);
    }

    private boolean onScreen() {
        // visibleRect is null if a visibility callback arrives from the super constructor
        return visibleRect != null && isShown() && hasWindowFocus() && getGlobalVisibleRect(visibleRect);
    }

    private void resume() {
        if (animate && onScreen()) invalidate();
    }

    /** A six-armed crystal: arms of length r, each with a V-shaped branch 60% of the way out. */
    private void drawFlake(Canvas canvas, float cx, float cy, float r, float rotation) {
        int k = 0;
        for (int arm = 0; arm < 6; arm++) {
            double a = rotation + arm * Math.PI / 3;
            float ax = (float) Math.cos(a), ay = (float) Math.sin(a);
            lines[k++] = cx; lines[k++] = cy; lines[k++] = cx + ax * r; lines[k++] = cy + ay * r;
            float bx = cx + ax * r * 0.6f, by = cy + ay * r * 0.6f;
            for (int side = -1; side <= 1; side += 2) {
                double b = a + side * Math.PI / 4;
                lines[k++] = bx; lines[k++] = by;
                lines[k++] = bx + (float) Math.cos(b) * r * 0.35f;
                lines[k++] = by + (float) Math.sin(b) * r * 0.35f;
            }
        }
        canvas.drawLines(lines, paint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long now = android.os.SystemClock.uptimeMillis();
        float dt = (animate && lastFrameMs != 0) ? Math.min(0.05f, (now - lastFrameMs) / 1000f) : 0f;
        lastFrameMs = now;
        for (int i = 0; i < FLAKES; i++) {
            if (dt > 0) {
                fy[i] += fv[i] * dt;
                if (fy[i] > 1.05f) { fy[i] = -0.05f; }
                fp[i] += dt;
                fo[i] += fs[i] * dt;
            }
            float x = fx[i] * w + (float) Math.sin(fp[i]) * fr[i];
            paint.setAlpha(fa[i] * baseAlpha / 255);
            paint.setStrokeWidth(Math.max(minStroke, fr[i] * 0.16f));
            drawFlake(canvas, x, fy[i] * h, fr[i], fo[i]);
        }
        // one pending frame at most, ~30 fps (plenty for snow), and only while on screen and focused
        removeCallbacks(tick);
        if (animate && onScreen()) postDelayed(tick, FRAME_MS);
    }
}
