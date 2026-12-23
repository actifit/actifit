package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import java.util.Random;

/**
 * Light snowfall drawn over a card while a holiday gadget is active (Mobile 1 #78). With
 * {@link #setGlobe} (the Snow Globe cosmetic) the snow falls inside a glass globe instead.
 * Matches iOS HolidaySnowView: six-armed crystals with a V branch on each arm, one per column
 * slice across the width, falling at a steady speed in dp/s with a gentle drift and a slow turn.
 * Purely visual: it takes no touches and never changes rewards. With animations turned off in
 * system settings (reduce motion) the flakes are drawn once and stay still. The seed is fixed,
 * so a still frame (and the shared card image) always looks the same.
 */
public class SnowfallView extends View {

    static final int FLAKES = 28, GLOBE_FLAKES = 14;
    private static final long SEED = 1225L;
    private static final long FRAME_MS = 33;
    /** The globe sits this far inside the view, like iOS's 8pt inset. */
    static final float GLOBE_INSET_DP = 8f;

    /** Fall speed in dp/s for a flake's random r in [0,1): iOS's 22–42 on screens, 10–18 in a globe. */
    static float fallSpeedDp(boolean globe, float r) {
        return globe ? 10f + 8f * r : 22f + 20f * r;
    }

    /** Sideways drift amplitude in dp: iOS's 12 (screens) or 5 (globe), times 0.5–1.5. */
    static float driftDp(boolean globe, float r) {
        return (globe ? 5f : 12f) * (0.5f + r);
    }

    /** Globe flakes: white over this opaque blue outline (holiday_snow_on_surface without its alpha), as on iOS. */
    static final int GLOBE_OUTLINE = 0xFF7FA8D1;

    /** The globe outline is 1 dp wider than the white stroke on each side. */
    static float outlineWidth(float stroke, float dp) {
        return stroke + 2 * dp;
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    // per flake: column jitter, y as a fraction of the fall range, radius in px, speed and drift
    // randoms, drift phase and its rate, rotation and spin (radians, radians/s), opacity
    private final float[] fj = new float[FLAKES], fy = new float[FLAKES], fr = new float[FLAKES],
            fsr = new float[FLAKES], fdr = new float[FLAKES], fp = new float[FLAKES], fpr = new float[FLAKES],
            fo = new float[FLAKES], fs = new float[FLAKES], fa = new float[FLAKES];
    // six arms, each with a small V near its tip: 3 segments of 4 coordinates per arm
    private final float[] lines = new float[6 * 3 * 4];
    private final float dp;
    private final RectF area = new RectF(), shineArc = new RectF();
    private final Path globePath = new Path();
    private long lastFrameMs = 0;
    private boolean animate;
    private boolean globe;
    private int flakeColor = 0xFFFFFFFF;
    private final android.graphics.Rect visibleRect = new android.graphics.Rect();
    private final Runnable tick = this::invalidate;
    private final android.view.ViewTreeObserver.OnScrollChangedListener onScroll = this::resume;

    public SnowfallView(Context ctx) { this(ctx, null); }

    public SnowfallView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        dp = getResources().getDisplayMetrics().density;
        Random r = new Random(SEED);
        for (int i = 0; i < FLAKES; i++) {
            fj[i] = r.nextFloat();
            fy[i] = r.nextFloat();
            fr[i] = (3.5f + r.nextFloat() * 4.5f) * dp;
            fsr[i] = r.nextFloat();
            fdr[i] = r.nextFloat();
            fp[i] = r.nextFloat() * 6.28f;
            fpr[i] = 6.28f / (4f + 3f * r.nextFloat()); // one drift cycle every 4–7 s
            fo[i] = r.nextFloat() * 3.14f;
            fs[i] = (0.2f + 0.2f * r.nextFloat()) * (r.nextBoolean() ? 1 : -1);
            fa[i] = 0.7f + 0.3f * r.nextFloat();
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        glassFill.setColor(0x29CCEBFF);
        glassRim.setStyle(Paint.Style.STROKE);
        glassRim.setColor(0xF28CC7FA);
        glassRim.setStrokeWidth(4 * dp);
        shine.setStyle(Paint.Style.STROKE);
        shine.setColor(0xBFFFFFFF);
        shine.setStrokeWidth(3 * dp);
        shine.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Flake colour: white on dark art (share card), a soft blue-grey on light surfaces. */
    public void setFlakeColor(int color) {
        flakeColor = color;
        invalidate();
    }

    /** Snow Globe: fewer, white, slower flakes inside a glass globe drawn over the view. */
    public void setGlobe(boolean on) {
        if (globe == on) return;
        globe = on;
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

    /** The glass globe for a view: the largest centred circle, inset like iOS. */
    private void globeBounds(int w, int h, RectF out) {
        float d = Math.min(w, h) - 2 * GLOBE_INSET_DP * dp;
        float left = (w - d) / 2f, top = (h - d) / 2f;
        out.set(left, top, left + d, top + d);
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

        int n = globe ? GLOBE_FLAKES : FLAKES;
        if (globe) {
            globeBounds(w, h, area);
            globePath.rewind();
            globePath.addOval(area, Path.Direction.CW);
            canvas.drawOval(area, glassFill);
            canvas.save();
            canvas.clipPath(globePath);
        } else {
            area.set(0, 0, w, h);
        }
        int color = globe ? 0xFFFFFFFF : flakeColor;
        int baseAlpha = android.graphics.Color.alpha(color);
        paint.setColor(color);
        for (int i = 0; i < n; i++) {
            float pad = 2 * fr[i];
            float range = area.height() + 2 * pad;
            if (dt > 0) {
                fy[i] += fallSpeedDp(globe, fsr[i]) * dp * dt / range;
                if (fy[i] > 1f) fy[i] -= 1f;
                fp[i] += fpr[i] * dt;
                fo[i] += fs[i] * dt;
            }
            float x = area.left + (i + fj[i]) / n * area.width()
                    + (float) Math.sin(fp[i]) * driftDp(globe, fdr[i]) * dp;
            float y = area.top - pad + fy[i] * range;
            float stroke = Math.max(dp, fr[i] * 0.16f);
            if (globe) {
                // Both passes opaque inside one faded layer, like iOS's layer opacity: fading each
                // pass would let the blue show through the white and tint the flake.
                float e = fr[i] + stroke + dp;
                canvas.saveLayerAlpha(x - e, y - e, x + e, y + e, Math.round(fa[i] * 255));
                paint.setColor(GLOBE_OUTLINE);
                paint.setStrokeWidth(outlineWidth(stroke, dp));
                drawFlake(canvas, x, y, fr[i], fo[i]);
                paint.setColor(0xFFFFFFFF);
                paint.setStrokeWidth(stroke);
                drawFlake(canvas, x, y, fr[i], fo[i]);
                canvas.restore();
            } else {
                paint.setAlpha(Math.round(fa[i] * baseAlpha));
                paint.setStrokeWidth(stroke);
                drawFlake(canvas, x, y, fr[i], fo[i]);
            }
        }
        if (globe) {
            canvas.restore();
            canvas.drawOval(area, glassRim);
            // the shine: a short arc on the upper left, inside the rim
            shineArc.set(area);
            shineArc.inset(9 * dp, 9 * dp);
            canvas.drawArc(shineArc, 198f, 54f, false, shine);
        }
        // one pending frame at most, ~30 fps (plenty for snow), and only while on screen and focused
        removeCallbacks(tick);
        if (animate && onScreen()) postDelayed(tick, FRAME_MS);
    }
}
