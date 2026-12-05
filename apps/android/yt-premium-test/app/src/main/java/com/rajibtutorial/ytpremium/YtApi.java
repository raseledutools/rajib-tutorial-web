package com.rajibtutorial.ytpremium;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Tiny YouTube Data API v3 caller (Bearer token from YtAuth). Subscribe / unsubscribe, like / dislike. */
final class YtApi {
    private YtApi() {}

    static final class Err extends IOException {
        final int code;
        Err(int code, String m) { super(m); this.code = code; }
    }

    /** returns the response body ("" for 204); throws Err on http >= 400 */
    static String call(String method, String path, String token, String json) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("https://www.googleapis.com/youtube/v3/" + path).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestMethod(method);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", "application/json");
            if (json != null) {
                byte[] d = json.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setFixedLengthStreamingMode(d.length);
                try (OutputStream o = c.getOutputStream()) { o.write(d); }
            } else if ("POST".equals(method)) {
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(0);
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = "";
            if (in != null) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) != -1) bo.write(b, 0, n);
                in.close();
                body = new String(bo.toByteArray(), StandardCharsets.UTF_8);
            }
            if (code >= 400) throw new Err(code, body.length() > 200 ? body.substring(0, 200) : body);
            return body;
        } finally {
            c.disconnect();
        }
    }
}
