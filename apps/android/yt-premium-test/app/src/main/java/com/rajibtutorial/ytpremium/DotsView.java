package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** Three orange dots; they pulse one after another while the AI is working. */
final class DotsView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean running;

    DotsView(Context c, boolean running) {
        super(c);
        this.running = running;
        p.setColor(0xFFD97757);
    }

    @Override protected void onDraw(Canvas c) {
        float step = getWidth() / 3f, r = step * 0.28f;
        long t = SystemClock.uptimeMillis();
        for (int i = 0; i < 3; i++) {
            double wave = running ? Math.sin((t / 160.0) - i * 1.3) : 0;
            p.setAlpha((int) (185 + 70 * wave));
            c.drawCircle(step * i + step / 2f, getHeight() / 2f, (float) (r * (1 + 0.3 * wave)), p);
        }
        if (running && isShown()) postInvalidateDelayed(33);
    }
}
