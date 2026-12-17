package com.rajibtutorial;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** White line icon on a coloured rounded square (sidebar and More rows). */
final class MenuIcon {
    static View box(Context c, int res, int color) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.grad(c, color, (color & 0x00FFFFFF) | 0xCC000000, 11));
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setColorFilter(Ui.WHITE, android.graphics.PorterDuff.Mode.SRC_IN);
        f.addView(v, new FrameLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22), Gravity.CENTER));
        return f;
    }
}
