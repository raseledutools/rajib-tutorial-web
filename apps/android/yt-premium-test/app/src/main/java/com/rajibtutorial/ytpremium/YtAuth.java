package com.rajibtutorial.ytpremium;

import android.accounts.Account;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.CancellationSignal;

import androidx.core.content.ContextCompat;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.credentials.exceptions.GetCredentialException;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;

import java.util.Collections;

/**
 * Native "Sign in with Google" (Credential Manager) + YouTube Data API access token.
 * This is the official way (same as other apps): Google blocks sign-in inside a WebView, so the web page itself is not logged in;
 * the app reads the signed-in account's subscriptions / playlists through the YouTube Data API instead.
 * Works for the developer's own account while the OAuth consent screen is in "Testing" (add the account under Test users).
 */
final class YtAuth {
    private YtAuth() {}

    static final String SCOPE_YT = "https://www.googleapis.com/auth/youtube";   // read + subscribe / like / dislike
    static final int REQ_AUTH = 7411;

    interface Cb<T> { void ok(T value); void fail(String message); }

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("ytp", Context.MODE_PRIVATE); }

    static String webClientId(Context c) { return c.getString(R.string.google_web_client_id).trim(); }
    static boolean configured(Context c) { String s = webClientId(c); return !s.isEmpty() && !s.startsWith("PASTE"); }
    static boolean signedIn(Context c) { return !sp(c).getString("gEmail", "").isEmpty(); }
    static String email(Context c) { return sp(c).getString("gEmail", ""); }
    static String name(Context c) { return sp(c).getString("gName", ""); }
    static String photo(Context c) { return sp(c).getString("gPhoto", ""); }
    static void setPhoto(Context c, String url) { sp(c).edit().putString("gPhoto", url == null ? "" : url).apply(); }

    /** shows Google's account sheet and stores the chosen account */
    static void signIn(final Activity a, final Cb<String> cb) {
        if (!configured(a)) { cb.fail("Google client ID is not set (see strings.xml → google_web_client_id)"); return; }
        try {
            GetSignInWithGoogleOption opt = new GetSignInWithGoogleOption.Builder(webClientId(a)).build();
            GetCredentialRequest req = new GetCredentialRequest.Builder().addCredentialOption(opt).build();
            CredentialManager.create(a).getCredentialAsync(a, req, new CancellationSignal(), ContextCompat.getMainExecutor(a),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override public void onResult(GetCredentialResponse r) {
                        Credential c = r.getCredential();
                        if (c instanceof CustomCredential
                            && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(c.getType())) {
                            GoogleIdTokenCredential g = GoogleIdTokenCredential.createFrom(c.getData());
                            android.net.Uri pic = g.getProfilePictureUri();
                            sp(a).edit().putString("gEmail", g.getId())
                                .putString("gName", g.getDisplayName() == null ? "" : g.getDisplayName())
                                .putString("gPhoto", pic == null ? "" : pic.toString()).apply();
                            cb.ok(g.getId());
                        } else cb.fail("Unexpected account type");
                    }
                    @Override public void onError(GetCredentialException e) { cb.fail(String.valueOf(e.getMessage())); }
                });
        } catch (Exception e) { cb.fail(String.valueOf(e.getMessage())); }
    }

    /** forget the account on this device */
    static void signOut(Activity a) {
        sp(a).edit().remove("gEmail").remove("gName").remove("gPhoto").apply();
        try {
            CredentialManager.create(a).clearCredentialStateAsync(new ClearCredentialStateRequest(), new CancellationSignal(), ContextCompat.getMainExecutor(a),
                new CredentialManagerCallback<Void, ClearCredentialException>() {
                    @Override public void onResult(Void r) { }
                    @Override public void onError(ClearCredentialException e) { }
                });
        } catch (Exception ignored) { }
    }

    /** asks for (or silently refreshes) the YouTube access token; may show a one-time consent screen */
    static void accessToken(final Activity a, final Cb<String> cb) { accessToken(a, cb, true); }

    /** interactive=false: never opens a consent screen (fails with "consent" instead) */
    static void accessToken(final Activity a, final Cb<String> cb, final boolean interactive) {
        try {
            AuthorizationRequest.Builder b = AuthorizationRequest.builder()
                .setRequestedScopes(Collections.singletonList(new Scope(SCOPE_YT)));
            String mail = email(a);
            if (!mail.isEmpty()) b.setAccount(new Account(mail, "com.google"));
            Identity.getAuthorizationClient(a).authorize(b.build())
                .addOnSuccessListener(res -> {
                    if (res.hasResolution()) {
                        if (!interactive) { cb.fail("consent"); return; }
                        try {
                            PendingIntent pi = res.getPendingIntent();
                            a.startIntentSenderForResult(pi.getIntentSender(), REQ_AUTH, null, 0, 0, 0);
                        } catch (Exception e) { cb.fail(String.valueOf(e.getMessage())); }
                    } else cb.ok(res.getAccessToken());
                })
                .addOnFailureListener(e -> cb.fail(String.valueOf(e.getMessage())));
        } catch (Exception e) { cb.fail(String.valueOf(e.getMessage())); }
    }

    /** call from onActivityResult when requestCode == REQ_AUTH */
    static String tokenFromResult(Activity a, Intent data) throws Exception {
        AuthorizationResult res = Identity.getAuthorizationClient(a).getAuthorizationResultFromIntent(data);
        return res.getAccessToken();
    }
}
