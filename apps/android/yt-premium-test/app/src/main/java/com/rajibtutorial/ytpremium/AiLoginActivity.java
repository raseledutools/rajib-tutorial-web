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
        id = "chatgpt".equals(want) || "gemini".equals(want) ? want : "claude";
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

    /** taps the site's own voice button as soon as it appears */
    private void pressVoice() {
        ChatGptWeb.Site s = ai == null ? null : ai.site(id);
        if (s == null || s.web == null) return;
        s.web.evaluateJavascript("(function(){var b=document.querySelectorAll('button,[role=button]');for(var i=0;i<b.length;i++){"
                + "var l=(b[i].getAttribute('aria-label')||'')+' '+(b[i].getAttribute('data-testid')||'');"
                + "if(/" + ("gemini".equals(id) ? "microphone" : "voice mode|start voice|use voice|voice-mode|speech-button") + "/i.test(l)&&b[i].offsetWidth&&!b[i].disabled){b[i].click();return 1;}}return 0;})()",
                r -> {
                    if ("1".equals(r)) return;
                    if (++tries < 20) h.postDelayed(this::pressVoice, 1000);
                    else android.widget.Toast.makeText(this, "Voice বাটন খুঁজে পাইনি, পেজে থাকলে নিজে চাপুন", android.widget.Toast.LENGTH_LONG).show();
                });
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
