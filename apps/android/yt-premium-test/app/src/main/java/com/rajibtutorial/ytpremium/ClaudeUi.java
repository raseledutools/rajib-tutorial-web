package com.rajibtutorial.ytpremium;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Line icons and the dark bottom sheet of the chat screen. */
final class ClaudeUi {
    private ClaudeUi() { }

    static boolean light;   // the chat screen's theme, used by the bottom sheets

    /** strokes on a 24x24 grid: strokes split by ';', points by space */
    static final String MENU = "4,9 19,9;4,15 14,15",
            EDIT = "12,4 6,4 4,6 4,18 6,20 18,20 20,18 20,12;9,15 10,11 18,3 21,6 13,14 9,15",
            COPY = "9,9 20,9 20,20 9,20 9,9;5,15 4,15 4,4 15,4 15,5",
            RETRY = "19,8 17,5.5 13,4 9,5 6,8 5,12 6,16 9,19 13,20 17,18.5 19,16;19,3 19,8 14,8",
            SHARE = "12,15 12,4;7,8 12,3 17,8;5,13 5,20 19,20 19,13",
            BACK = "19,12 5,12;11,6 5,12 11,18",
            PLUS = "12,5 12,19;5,12 19,12",
            EYE = "3,12 7,7 12,6 17,7 21,12 17,17 12,18 7,17 3,12;11,11 13,11 13,13 11,13 11,11",
            MORE = "12,5 12,5.1;12,12 12,12.1;12,19 12,19.1",
            MIC = "10,4 14,4 15,6 15,11 13,13 11,13 9,11 9,6 10,4;6,11 7,14 10,16.5 14,16.5 17,14 18,11;12,17 12,21",
            UP = "12,19 12,5;6,11 12,5 18,11",
            STOP = "8,8 16,8 16,16 8,16 8,8",
            CHAT = "12,4 16,5 19,8 20,12 19,16 16,19 12,20 9,19.4 4.5,20 5,15.5 4,12 5,8 8,5 12,4",
            FILTER = "5,8 19,8;8,12 16,12;10.5,16 13.5,16",
            FOLDER = "4,7 9,7 11,9 20,9 20,19 4,19 4,7",
            SHAPES = "12,3 16,10 8,10 12,3;5,14 10,14 10,19 5,19 5,14;14,14 19,14 19,19 14,19 14,14";

    static Drawable icon(final String strokes, final int color) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                Rect b = getBounds();
                float s = Math.min(b.width(), b.height()) / 24f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f * s);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(color);
                Path path = new Path();
                for (String line : strokes.split(";")) {
                    String[] pts = line.split(" ");
                    for (int i = 0; i < pts.length; i++) {
                        String[] xy = pts[i].split(",");
                        float x = b.left + Float.parseFloat(xy[0]) * s, y = b.top + Float.parseFloat(xy[1]) * s;
                        if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                    }
                }
                c.drawPath(path, p);
            }
            @Override public void setAlpha(int a) { p.setAlpha(a); }
            @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    static ImageView button(Context c, String strokes, int color, View.OnClickListener l) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(icon(strokes, color));
        int pad = Ui.dp(c, 10);
        v.setPadding(pad, pad, pad, pad);
        v.setOnClickListener(l);
        return v;
    }

    static void sheet(Context c, String title, String[] items, DialogInterface.OnClickListener l) {
        final Dialog d = new Dialog(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 16));
        if (title != null) col.addView(row(c, title, light ? 0xFF73726C : 0xFF9C9A92, 14));
        for (int i = 0; i < items.length; i++) {
            final int w = i;
            TextView t = row(c, items[i], light ? 0xFF1F1E1D : 0xFFF0EEE6, 16);
            t.setOnClickListener(v -> { d.dismiss(); l.onClick(d, w); });
            col.addView(t);
        }
        ScrollView s = new ScrollView(c);
        s.addView(col);
        s.setBackground(Ui.round(c, light ? 0xFFFFFFFF : 0xFF30302E, 24));
        d.setContentView(s);
        d.show();
        Window w = d.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.BOTTOM);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);        // slides up from the bottom
        w.setLayout(-1, -2);
    }

    static TextView row(Context c, String text, int color, float size) {
        TextView t = new TextView(c);
        ChatFonts.load(c);
        t.setTypeface(ChatFonts.sans);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setPadding(Ui.dp(c, 16), Ui.dp(c, 13), Ui.dp(c, 16), Ui.dp(c, 13));
        return t;
    }
}
