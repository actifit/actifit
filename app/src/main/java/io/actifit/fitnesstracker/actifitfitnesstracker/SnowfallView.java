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

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    // per flake: x and y as fractions of the view, radius in px, fall speed in fractions/s, drift phase
    private final float[] fx = new float[FLAKES], fy = new float[FLAKES], fr = new float[FLAKES],
            fv = new float[FLAKES], fp = new float[FLAKES];
    private final int[] fa = new int[FLAKES];
    private long lastFrameMs = 0;
    private boolean animate;
    private int baseAlpha = 255;

    public SnowfallView(Context ctx) { this(ctx, null); }

    public SnowfallView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        float dp = getResources().getDisplayMetrics().density;
        Random r = new Random(SEED);
        for (int i = 0; i < FLAKES; i++) {
            fx[i] = r.nextFloat();
            fy[i] = r.nextFloat();
            float size = r.nextFloat();
            fr[i] = (1.5f + size * 2f) * dp;
            // smaller flakes are fainter, so the snow reads as depth rather than noise
            fa[i] = 120 + (int) (size * 100);
            fv[i] = 0.04f + r.nextFloat() * 0.06f;
            fp[i] = r.nextFloat() * 6.28f;
        }
        paint.setColor(0xFFFFFFFF);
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
            }
            float x = fx[i] * w + (float) Math.sin(fp[i]) * fr[i] * 2f;
            paint.setAlpha(fa[i] * baseAlpha / 255);
            canvas.drawCircle(x, fy[i] * h, fr[i], paint);
        }
        // only keep the frame loop going while visible on screen
        if (animate && isShown()) postInvalidateOnAnimation();
    }
}
