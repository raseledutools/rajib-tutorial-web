package com.rajibtutorial.ytpremium;

/** Avro-style roman to Bangla: ami -> আমি, bhalo -> ভালো. "rr" before a consonant makes reph. */
final class Phonetic {
    private static final String[][] C = {
        {"kkh","ক্ষ"},{"NG","ঞ"},{"Ng","ঙ"},{"ng","ং"},{"kh","খ"},{"gh","ঘ"},{"ch","ছ"},{"jh","ঝ"},{"Th","ঠ"},{"Dh","ঢ"},{"th","থ"},{"dh","ধ"},
        {"ph","ফ"},{"bh","ভ"},{"sh","শ"},{"Sh","ষ"},{"Rh","ঢ়"},{"k","ক"},{"g","গ"},{"c","চ"},{"j","জ"},{"T","ট"},{"D","ড"},{"N","ণ"},{"t","ত"},
        {"d","দ"},{"n","ন"},{"p","প"},{"f","ফ"},{"b","ব"},{"v","ভ"},{"m","ম"},{"z","য"},{"r","র"},{"l","ল"},{"S","শ"},{"s","স"},{"h","হ"},
        {"R","ড়"},{"y","য়"},{"Y","য়"},{"q","ক"},{"x","ক্স"},{"w","ও"}};
    // roman, standalone vowel, sign after a consonant
    private static final String[][] V = {
        {"rri","ঋ","ৃ"},{"OI","ঐ","ৈ"},{"OU","ঔ","ৌ"},{"oo","উ","ু"},{"ee","ঈ","ী"},{"a","আ","া"},{"i","ই","ি"},{"I","ঈ","ী"},
        {"u","উ","ু"},{"U","ঊ","ূ"},{"e","এ","ে"},{"O","ও","ো"},{"o","অ",""}};
    private static final String JOIN = " k|k k|T k|t k|r k|l k|s g|n g|r g|l Ng|k Ng|g c|c c|ch j|j j|r NG|c NG|j T|T T|r D|D D|r N|T N|D N|N t|t t|th t|n t|m t|r "
        + "d|d d|dh d|r n|t n|th n|d n|dh n|n n|m p|t p|p p|r p|l b|j b|d b|b b|r b|l m|p m|b m|m m|l l|l l|k l|p sh|c sh|r sh|l Sh|T Sh|Th Sh|N "
        + "s|k s|T s|t s|th s|p s|ph s|m s|r s|l s|n h|n h|m h|r h|l ph|r kh|r gh|r bh|r th|r dh|r f|r f|l ";

    static String convert(String s) {
        StringBuilder out = new StringBuilder();
        String prev = null;                 // roman of the consonant just written
        int i = 0;
        outer:
        while (i < s.length()) {
            if (s.startsWith("rr", i) && !s.startsWith("rri", i) && i + 2 < s.length() && "aeiouIOU".indexOf(s.charAt(i + 2)) < 0) {
                out.append("র্"); prev = null; i += 2; continue;
            }
            for (String[] v : V) if (s.startsWith(v[0], i)) { out.append(prev == null ? v[1] : v[0].equals("o") && i + 1 == s.length() ? "ো" : v[2]); prev = null; i += v[0].length(); continue outer; }
            for (String[] c : C) if (s.startsWith(c[0], i)) {
                String k = c[0];
                if (prev != null && k.equals("y")) { out.append("্য"); prev = "y"; }
                else if (prev != null && k.equals("w")) { out.append("্ব"); prev = "w"; }
                else {
                    if (prev != null && JOIN.contains(" " + prev + "|" + k + " ")) out.append('্');
                    out.append(c[1]);
                    prev = k.equals("ng") || k.equals("w") ? null : k;
                }
                i += k.length();
                continue outer;
            }
            char ch = s.charAt(i++);
            out.append(ch == '^' ? "ঁ" : ch == ':' ? "ঃ" : String.valueOf(ch));
            prev = null;
        }
        return out.toString();
    }
}
