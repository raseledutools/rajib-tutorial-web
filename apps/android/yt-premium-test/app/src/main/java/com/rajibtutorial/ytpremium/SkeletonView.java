package com.rajibtutorial.ytpremium;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Shimmering placeholder cards shown while YouTube's first page loads (instead of a blank screen). */
final class SkeletonView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final ValueAnimator anim;

    SkeletonView(Context c) {
        super(c);
        setBackgroundColor(0xFF0F0F0F);
        p.setColor(0xFF2A2A2A);
        anim = ValueAnimator.ofFloat(0.35f, 1f);
        anim.setDuration(800);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.addUpdateListener(a -> {
            p.setAlpha((int) (255 * (Float) a.getAnimatedValue()));
            invalidate();
        });
    }

    /** Light look for Facebook mode (white page), dark look for YouTube. */
    void setLook(boolean dark) {
        setBackgroundColor(dark ? 0xFF18191A : 0xFFF0F2F5);
        p.setColor(dark ? 0xFF2F3031 : 0xFFD8DADF);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); anim.start(); }

    @Override protected void onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float w = getWidth();
        float y = 56 * d;                                   // below the status bar area
        for (int i = 0; i < 4 && y < getHeight(); i++) {
            float vh = (w - 24 * d) * 9f / 16f;
            r.set(12 * d, y, w - 12 * d, y + vh);
            c.drawRoundRect(r, 10 * d, 10 * d, p);
            y += vh + 10 * d;
            c.drawCircle(28 * d, y + 18 * d, 16 * d, p);
            r.set(56 * d, y + 4 * d, w - 60 * d, y + 18 * d);
            c.drawRoundRect(r, 6 * d, 6 * d, p);
            r.set(56 * d, y + 24 * d, w * 0.6f, y + 36 * d);
            c.drawRoundRect(r, 6 * d, 6 * d, p);
            y += 52 * d;
        }
    }
}
