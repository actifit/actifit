package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

/**
 * The Snow Globe on the shared card (iOS HolidaySnowView.card with globe): a glass globe on a
 * red stand, centred on the step count. Drawn inside the card, so it is part of the shared image.
 * Static decoration: no touches, hidden from accessibility.
 */
public class SnowGlobeCardView extends View {

    /** iOS proportions: a 600 px globe on a 1080 px card, a stand 0.7 of the globe wide. */
    static final float WIDTH_SHARE = 600f / 1080f, HEIGHT_SHARE = 0.62f;
    static final float RIM = 10f / 600f, STAND_W = 0.7f, STAND_H = 70f / 600f,
            STAND_OVERLAP = 20f / 600f, STAND_RADIUS = 18f / 600f;

    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stand = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect target = new Rect();
    private final RectF globe = new RectF(), base = new RectF();
    private View centreOn;

    public SnowGlobeCardView(Context ctx) { this(ctx, null); }

    public SnowGlobeCardView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        glass.setColor(0x2ED9F0FF);
        rim.setStyle(Paint.Style.STROKE);
        rim.setColor(0xFFB3DEFF);
        stand.setColor(0xFF8C2121);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The view the globe is centred on; it shares this view's parent (directly or deeper). */
    public void centreOn(View v) {
        centreOn = v;
        invalidate();
    }

    /** Globe diameter for a card: iOS's share of the width, kept inside the card's height. */
    static float diameter(int w, int h) {
        return Math.min(w * WIDTH_SHARE, h * HEIGHT_SHARE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float cx = w / 2f, cy = h / 2f;
        if (centreOn != null && getParent() instanceof ViewGroup && centreOn.getWidth() > 0) {
            target.set(0, 0, centreOn.getWidth(), centreOn.getHeight());
            ((ViewGroup) getParent()).offsetDescendantRectToMyCoords(centreOn, target);
            cx = target.exactCenterX() - getLeft();
            cy = target.exactCenterY() - getTop();
        }
        float d = diameter(w, h);
        globe.set(cx - d / 2, cy - d / 2, cx + d / 2, cy + d / 2);
        float sw = d * STAND_W, top = globe.bottom - d * STAND_OVERLAP;
        base.set(cx - sw / 2, top, cx + sw / 2, top + d * STAND_H);
        float corner = d * STAND_RADIUS;
        // iOS order: glass, rim, then the stand over the rim's foot
        canvas.drawOval(globe, glass);
        rim.setStrokeWidth(d * RIM);
        canvas.drawOval(globe, rim);
        canvas.drawRoundRect(base, corner, corner, stand);
    }
}
