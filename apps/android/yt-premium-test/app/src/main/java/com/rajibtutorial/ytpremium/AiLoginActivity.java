package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;

/** Full screen AI page for the keyboard: sign-in, and voice chat. The keyboard shares these cookies. */
public class AiLoginActivity extends Activity {
    private ChatGptWeb ai;
    private String id;
    private boolean voice;
    private final android.os.Handler h = new android.os.Handler();
    private int tries;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this), web = new FrameLayout(this), popup = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        popup.setVisibility(android.view.View.GONE);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        root.addView(popup, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        ai = new ChatGptWeb(this, web, popup);
        String want = getIntent().getStringExtra("id");
        id = "claude";
        for (String[] a : AiProvider.ALL) if (a[0].equals(want)) id = want;      // also the second accounts
        voice = getIntent().getBooleanExtra("voice", false);
        if (voice && android.os.Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 1);    // ask first, then open the page
        else open();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) { open(); }

    private void open() {
        ai.show(id);
        if (voice) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            h.postDelayed(this::pressVoice, 1500);
        }
    }

    /** finds the site's own voice button and touches it like a finger would (sites can ignore a script click) */
    private void pressVoice() {
        ChatGptWeb.Site s = ai == null ? null : ai.site(id);
        if (s == null || s.web == null || isFinishing()) return;
        final android.webkit.WebView w = s.web;
        String want = "gemini".equals(id) ? "microphone" : "voice mode|start voice|use voice|voice-mode|speech-button";
        w.evaluateJavascript("(function(){var b=document.querySelectorAll('button,[role=button]'),seen=[];"
                + "for(var i=0;i<b.length;i++){var r=b[i].getBoundingClientRect();if(!r.width||!r.height||b[i].disabled)continue;"
                + "var l=(b[i].getAttribute('aria-label')||'')+' '+(b[i].getAttribute('data-testid')||'');"
                + "if(/" + want + "/i.test(l)&&!/dictat|stop|end /i.test(l))"
                + "return 'xy:'+(r.left+r.width/2)/window.innerWidth+':'+(r.top+r.height/2)/window.innerHeight;"
                + "if(l.trim())seen.push(l.trim());}return 'no:'+seen.slice(-12).join(', ');})()",
                out -> {
                    String v = out == null ? "" : out.replace("\"", "");
                    if (v.startsWith("xy:")) {
                        String[] p = v.split(":");
                        touch(w, Float.parseFloat(p[1]) * w.getWidth(), Float.parseFloat(p[2]) * w.getHeight());
                    } else if (++tries < 25) h.postDelayed(this::pressVoice, 1000);
                    else if (!isFinishing()) new android.app.AlertDialog.Builder(this)        // says what the page has, to fix the name
                            .setTitle("Voice বাটন পাইনি")
                            .setMessage("এই স্ক্রিনের ছবি পাঠান:\n\n" + (v.startsWith("no:") ? v.substring(3) : v))
                            .setPositiveButton("OK", null).show();
                });
    }

    private void touch(android.view.View w, float x, float y) {
        long t = android.os.SystemClock.uptimeMillis();
        for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
            android.view.MotionEvent e = android.view.MotionEvent.obtain(t, action == android.view.MotionEvent.ACTION_UP ? t + 60 : t, action, x, y, 0);
            w.dispatchTouchEvent(e);
            e.recycle();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (voice) finish();                                   // the microphone never stays on behind other apps
    }

    @Override
    public void onBackPressed() {
        if (ai == null || !ai.onBack(id)) super.onBackPressed();
    }

    @Override
    protected void onPause() {
        if (ai != null) ai.flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (ai != null) ai.destroy();
        super.onDestroy();
    }
}
