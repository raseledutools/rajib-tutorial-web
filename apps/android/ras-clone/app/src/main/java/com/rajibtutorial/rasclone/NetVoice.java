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

    static final String NONE = "none", AZURE = "azure", ELEVEN = "eleven";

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
            default: return bn ? "bn-BD-NabanitaNeural" : "en-US-AriaNeural";   // chatgpt + anyone else
        }
    }

    // ElevenLabs premade voices
    private static String elevenVoice(String aiId) {
        switch (aiId) {
            case "gemini": return "EXAVITQu4vr4xnSDxMaL";   // Bella
            case "claude": return "pNInz6obpgDQGcFmaJgB";   // Adam
            case "deepseek": return "ErXwobaYiN019PkySvjV"; // Antoni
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
            if (key == null || key.trim().isEmpty()) {
                lastError = "key দেওয়া নেই";
                return null;
            }
            if (text == null || text.trim().isEmpty()) return null;
            if (AZURE.equals(provider)) return azure(key.trim(), region, aiId, text, bn, speed, pitch, question);
            if (ELEVEN.equals(provider)) return eleven(key.trim(), aiId, text, bn, speed);
            return null;
        } catch (Throwable e) {
            lastError = "নেট বা সার্ভার সমস্যা";
            return null;
        }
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
