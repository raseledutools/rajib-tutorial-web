package com.rajibtutorial.rasclone;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Human-sounding neural voices over the internet, through the OFFICIAL REST APIs (needs the person's own key):
 * Microsoft Azure Neural TTS (Nabanita / Pradeep / Tanishaa / Bashkar for Bengali, many for English) and ElevenLabs.
 * No Android classes here, so it can be compiled and tested on its own. Call from a worker thread only.
 */
final class NetVoice {

    static final String NONE = "none", AZURE = "azure", ELEVEN = "eleven", GOOGLE = "google", LOCAL = "local";

    /** Last error text (for a short note in the arena); empty when the last call worked. */
    static volatile String lastError = "";

    private static final Pattern REGION = Pattern.compile("[a-z0-9]{3,30}");
    private static final Pattern SENT = Pattern.compile("(?<=[.!?\u0964\u2026])\\s+");

    private NetVoice() {
    }

    // one voice per AI, so the four debaters do not sound the same
    private static String azureVoice(String aiId, boolean bn) {
        switch (aiId) {
            case "gemini": return bn ? "bn-IN-TanishaaNeural" : "en-US-JennyNeural";
            case "claude": return bn ? "bn-BD-PradeepNeural" : "en-US-GuyNeural";
            case "deepseek": return bn ? "bn-IN-BashkarNeural" : "en-US-DavisNeural";
            case "grok": return bn ? "bn-BD-PradeepNeural" : "en-US-AndrewNeural";
            case "perplexity": return bn ? "bn-BD-NabanitaNeural" : "en-US-EmmaNeural";
            case "copilot": return bn ? "bn-IN-TanishaaNeural" : "en-US-AvaNeural";
            default: return bn ? "bn-BD-NabanitaNeural" : "en-US-AriaNeural";   // chatgpt + anyone else
        }
    }

    // ElevenLabs premade voices
    private static String elevenVoice(String aiId) {
        switch (aiId) {
            case "gemini": return "EXAVITQu4vr4xnSDxMaL";   // Bella
            case "claude": return "pNInz6obpgDQGcFmaJgB";   // Adam
            case "deepseek": return "ErXwobaYiN019PkySvjV"; // Antoni
            case "grok": return "TxGEqnHWrfWFTfGW9XjX";      // Josh
            case "perplexity": return "AZnzlk1XvdvUeBnXmlld"; // Domi
            case "copilot": return "MF3mGyEYCl7XYWbV9V6O";   // Elli
            default: return "21m00Tcm4TlvDq8ikWAM";         // Rachel
        }
    }

    /**
     * @param speed   talking speed, 1 = normal (already includes the AI's own tempo)
     * @param pitch   1 = normal, around 0.85 .. 1.15
     * @return MP3 bytes, or null when it failed (see lastError)
     */
    static byte[] synth(String provider, String key, String region, String aiId, String text,
                        boolean bn, float speed, float pitch, boolean question) {
        lastError = "";
        try {
            if (text == null || text.trim().isEmpty()) return null;
            if (GOOGLE.equals(provider)) return google(text, bn);   // no key
            if (key == null || key.trim().isEmpty()) {
                lastError = "key দেওয়া নেই";
                return null;
            }
            if (AZURE.equals(provider)) return azure(key.trim(), region, aiId, text, bn, speed, pitch, question);
            if (ELEVEN.equals(provider)) return eleven(key.trim(), aiId, text, bn, speed);
            return null;
        } catch (Throwable e) {
            lastError = "নেট বা সার্ভার সমস্যা";
            return null;
        }
    }


    // ---------- Google Translate voice (no key, unofficial public endpoint) ----------

    /** One voice per language only; the player changes pitch/speed per AI so the debaters still differ. */
    private static byte[] google(String text, boolean bn) throws Exception {
        String t = text.trim();
        if (t.length() > 1200) t = t.substring(0, 1200);
        final java.util.List<String> parts = new java.util.ArrayList<>();
        for (String sent : SENT.split(t)) {
            String s = sent.trim();
            while (s.length() > 170) {                       // the endpoint takes about 200 characters per call
                int cut = s.lastIndexOf(' ', 170);
                if (cut < 60) cut = 170;
                parts.add(s.substring(0, cut).trim());
                s = s.substring(cut).trim();
            }
            if (!s.isEmpty()) parts.add(s);
        }
        if (parts.isEmpty()) return null;
        final String tl = bn ? "bn" : "en";
        final byte[][] got = new byte[parts.size()][];
        final String[] err = {""};
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(Math.min(4, parts.size()));
        try {
            java.util.List<java.util.concurrent.Future<?>> fs = new java.util.ArrayList<>();
            for (int i = 0; i < parts.size(); i++) {
                final int k = i;
                fs.add(ex.submit(() -> {
                    try {
                        String u = "https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl=" + tl
                                + "&q=" + java.net.URLEncoder.encode(parts.get(k), "UTF-8");
                        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                        c.setConnectTimeout(8000);
                        c.setReadTimeout(15000);
                        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
                        int code = c.getResponseCode();
                        if (code == 200) got[k] = readAll(c.getInputStream());
                        else err[0] = code == 429 ? "Google এর সীমা (429)" : "Google ত্রুটি " + code;
                        c.disconnect();
                    } catch (Throwable e) {
                        err[0] = "নেট সমস্যা";
                    }
                }));
            }
            for (java.util.concurrent.Future<?> f : fs) f.get(25, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            ex.shutdownNow();
        }
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        for (byte[] b : got) {
            if (b == null || b.length < 100) {
                lastError = err[0].isEmpty() ? "Google অডিও আসেনি" : err[0];
                return null;
            }
            bo.write(b);
        }
        return bo.toByteArray();
    }

    // ---------- Azure ----------

    private static byte[] azure(String key, String region, String aiId, String text, boolean bn,
                                float speed, float pitch, boolean question) throws Exception {
        String reg = region == null ? "" : region.trim().toLowerCase();
        if (!REGION.matcher(reg).matches()) reg = "eastus";
        String voice = azureVoice(aiId, bn);
        String lang = voice.substring(0, 5);
        int ratePct = Math.max(-40, Math.min(100, Math.round((speed - 1f) * 100f)));
        int pitchPct = Math.max(-20, Math.min(20, Math.round((pitch - 1f) * 60f + (question ? 3f : 0f))));

        // short pauses between sentences, a longer breath between paragraphs: sounds like a person, not a reader
        StringBuilder body = new StringBuilder();
        String[] sentences = SENT.split(text.trim());
        for (int i = 0; i < sentences.length; i++) {
            String s = sentences[i].trim();
            if (s.isEmpty()) continue;
            if (body.length() > 0) body.append("<break time=\"").append(i % 4 == 3 ? 420 : 240).append("ms\"/>");
            body.append(esc(s));
        }
        String ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='" + lang + "'>"
                + "<voice name='" + voice + "'><prosody rate='" + (ratePct >= 0 ? "+" : "") + ratePct + "%' pitch='"
                + (pitchPct >= 0 ? "+" : "") + pitchPct + "%'>" + body + "</prosody></voice></speak>";

        HttpURLConnection c = open("https://" + reg + ".tts.speech.microsoft.com/cognitiveservices/v1");
        c.setRequestProperty("Ocp-Apim-Subscription-Key", key);
        c.setRequestProperty("Content-Type", "application/ssml+xml");
        c.setRequestProperty("X-Microsoft-OutputFormat", "audio-24khz-48kbitrate-mono-mp3");
        c.setRequestProperty("User-Agent", "rasclone-arena");
        return post(c, ssml.getBytes(StandardCharsets.UTF_8), "Azure");
    }

    // ---------- ElevenLabs ----------

    private static byte[] eleven(String key, String aiId, String text, boolean bn, float speed) throws Exception {
        String[] models = bn ? new String[]{"eleven_v3", "eleven_multilingual_v2"} : new String[]{"eleven_multilingual_v2"};
        byte[] out = null;
        for (String model : models) {
            String json = "{\"text\":" + jsonStr(text) + ",\"model_id\":\"" + model + "\"}";
            HttpURLConnection c = open("https://api.elevenlabs.io/v1/text-to-speech/" + elevenVoice(aiId)
                    + "?output_format=mp3_44100_64");
            c.setRequestProperty("xi-api-key", key);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "audio/mpeg");
            out = post(c, json.getBytes(StandardCharsets.UTF_8), "ElevenLabs");
            if (out != null) return out;
            if (lastError.startsWith("key")) break;   // wrong key: another model will not help
        }
        return out;
    }

    // ---------- plumbing ----------

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(20000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        return c;
    }

    private static byte[] post(HttpURLConnection c, byte[] data, String who) throws Exception {
        try {
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.close();
            int code = c.getResponseCode();
            if (code == 200) {
                byte[] mp3 = readAll(c.getInputStream());
                if (mp3.length < 200) {
                    lastError = who + ": খালি অডিও এসেছে";
                    return null;
                }
                return mp3;
            }
            if (code == 401 || code == 403) lastError = "key ভুল বা মেয়াদ শেষ (" + who + " " + code + ")";
            else if (code == 429) lastError = who + " এর সীমা শেষ (429)";
            else lastError = who + " ত্রুটি " + code;
            return null;
        } finally {
            c.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&apos;").replace("\"", "&quot;");
    }

    private static String jsonStr(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (ch < 0x20) b.append(String.format("\\u%04x", (int) ch));
                    else b.append(ch);
            }
        }
        return b.append('"').toString();
    }
}
