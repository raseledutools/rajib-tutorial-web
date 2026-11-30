package com.rajibtutorial.ytpremium;

import android.content.Context;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/** Prayer times without internet or location permission (University of Islamic Sciences, Karachi: Fajr 18°, Isha 18°, Asr Hanafi). */
final class Prayer {
    private Prayer() {}

    static final String[] CITY = {"Dhaka", "Chattogram", "Sylhet", "Rajshahi", "Khulna", "Barishal", "Rangpur", "Mymensingh"};
    private static final double[][] XY = {
        {23.8103, 90.4125}, {22.3569, 91.7832}, {24.8949, 91.8687}, {24.3745, 88.6042},
        {22.8456, 89.5403}, {22.7010, 90.3535}, {25.7439, 89.2752}, {24.7471, 90.4203}};
    static final String[] NAME = {"ফজর", "যোহর", "আসর", "মাগরিব", "ইশা"};

    static int city(Context c) {
        int i = c.getSharedPreferences("ytp", Context.MODE_PRIVATE).getInt("city", 0);
        return i >= 0 && i < CITY.length ? i : 0;
    }

    private static double sin(double d) { return Math.sin(Math.toRadians(d)); }
    private static double cos(double d) { return Math.cos(Math.toRadians(d)); }
    private static double tan(double d) { return Math.tan(Math.toRadians(d)); }
    private static double acos(double x) { return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, x)))); }
    private static double fixAngle(double a) { a = a - 360.0 * Math.floor(a / 360.0); return a < 0 ? a + 360 : a; }
    private static double fixHour(double a) { a = a - 24.0 * Math.floor(a / 24.0); return a < 0 ? a + 24 : a; }

    private static double julian(int y, int m, int d) {
        if (m <= 2) { y -= 1; m += 12; }
        double a = Math.floor(y / 100.0);
        double b = 2 - a + Math.floor(a / 4.0);
        return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + b - 1524.5;
    }

    /** {declination, equation of time} */
    private static double[] sun(double jd) {
        double D = jd - 2451545.0;
        double g = fixAngle(357.529 + 0.98560028 * D);
        double q = fixAngle(280.459 + 0.98564736 * D);
        double L = fixAngle(q + 1.915 * sin(g) + 0.020 * sin(2 * g));
        double e = 23.439 - 0.00000036 * D;
        double ra = Math.toDegrees(Math.atan2(cos(e) * sin(L), cos(L))) / 15.0;
        double eqt = q / 15.0 - fixHour(ra);
        double decl = Math.toDegrees(Math.asin(sin(e) * sin(L)));
        return new double[]{decl, eqt};
    }

    private static double midDay(double jd, double t) { return fixHour(12 - sun(jd + t)[1]); }

    private static double angleTime(double angle, double jd, double t, double lat, boolean ccw) {
        double decl = sun(jd + t)[0];
        double noon = midDay(jd, t);
        double tt = (1.0 / 15.0) * acos((-sin(angle) - sin(decl) * sin(lat)) / (cos(decl) * cos(lat)));
        return noon + (ccw ? -tt : tt);
    }

    private static double asrTime(double factor, double jd, double t, double lat) {
        double decl = sun(jd + t)[0];
        double angle = -Math.toDegrees(Math.atan(1.0 / (factor + tan(Math.abs(lat - decl)))));
        return angleTime(angle, jd, t, lat, false);
    }

    /** hours of the day: {fajr, sunrise, dhuhr, asr, maghrib, isha} */
    static double[] times(Context c) {
        double lat = XY[city(c)][0], lng = XY[city(c)][1];
        Calendar cal = Calendar.getInstance();
        double tz = TimeZone.getDefault().getOffset(cal.getTimeInMillis()) / 3600000.0;
        double jd = julian(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH)) - lng / (15.0 * 24.0);
        double fajr = angleTime(18, jd, 5 / 24.0, lat, true);
        double rise = angleTime(0.833, jd, 6 / 24.0, lat, true);
        double dhuhr = midDay(jd, 12 / 24.0);
        double asr = asrTime(2, jd, 13 / 24.0, lat);
        double set = angleTime(0.833, jd, 18 / 24.0, lat, false);
        double isha = angleTime(18, jd, 18 / 24.0, lat, false);
        double adj = tz - lng / 15.0;
        return new double[]{fixHour(fajr + adj), fixHour(rise + adj), fixHour(dhuhr + adj), fixHour(asr + adj), fixHour(set + adj), fixHour(isha + adj)};
    }

    static String fmt(double h) {
        int m = (int) Math.round(h * 60) % (24 * 60);
        int hh = m / 60, mm = m % 60;
        int h12 = hh % 12 == 0 ? 12 : hh % 12;
        return String.format(Locale.US, "%d:%02d %s", h12, mm, hh < 12 ? "AM" : "PM");
    }

    /** index in NAME of the prayer whose time started within the last 4 minutes, or -1 */
    static int dueNow(Context c) {
        double[] t = times(c);
        int[] map = {0, 2, 3, 4, 5};
        Calendar cal = Calendar.getInstance();
        int now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        for (int i = 0; i < 5; i++) {
            int pm = (int) Math.round(t[map[i]] * 60);
            if (now >= pm && now < pm + 4) return i;
        }
        return -1;
    }

    static String todayText(Context c) {
        double[] t = times(c);
        return "ফজর  " + fmt(t[0]) + "\nসূর্যোদয়  " + fmt(t[1]) + "\nযোহর  " + fmt(t[2]) + "\nআসর  " + fmt(t[3]) + "\nমাগরিব  " + fmt(t[4]) + "\nইশা  " + fmt(t[5]);
    }
}
