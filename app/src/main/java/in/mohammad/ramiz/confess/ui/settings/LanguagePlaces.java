package in.mohammad.ramiz.confess.ui.settings;

import android.content.Context;
import android.telephony.TelephonyManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import in.mohammad.ramiz.confess.data.locale.AppLanguage;

/**
 * Where languages are at home, for the map on the Language page ({@link WorldView}): soft lights where many people
 * speak one, the place its hello stands on, and how the map looks at it. A language isn't a country, so there are no
 * borders anywhere. Every language of {@link AppLanguage#ALL} needs a line here.
 *
 * Places are in the map's own units: Mercator, the whole world 1000 wide, 0 / 0 at the top left.
 */
final class LanguagePlaces {

    static final int SOUTH_ASIA = 0, EAST_ASIA = 1, EUROPE_AMERICAS = 2, MIDDLE_EAST_AFRICA = 3;

    static final class Place {
        final String tag, hello;
        final int area;
        /** x, y, size of each light. */
        final float[] lights;
        /** Where the hello stands. */
        final float x, y;
        /** The middle of the map while it's looked at, and how close. */
        final float lookX, lookY, zoom;

        Place(@NonNull String tag, @NonNull String hello, int area, @NonNull float[] at, @NonNull float[] look, float zoom, float... lights) {
            this.tag = tag;
            this.hello = hello;
            this.area = area;
            this.zoom = zoom;
            x = LanguagePlaces.x(at[0]);
            y = LanguagePlaces.y(at[1]);
            lookX = LanguagePlaces.x(look[0]);
            lookY = LanguagePlaces.y(look[1]);
            for (int i = 0; i < lights.length; i += 3) {
                float lon = lights[i], lat = lights[i + 1];
                lights[i] = LanguagePlaces.x(lon);
                lights[i + 1] = LanguagePlaces.y(lat);
            }
            this.lights = lights;
        }
    }

    /** In the order of AppLanguage.ALL. */
    static final Place[] ALL = {
            new Place("en", "hello", -1, at(-1.5f, 52.8f), at(52, 24), .62f, -1.5f, 52.5f, 6, -78, 40, 12, -97, 38, 10, -120, 40, 8, -80, 47, 7,
                    77.5f, 19, 10, 147, -33, 9, 116, -32, 5, 7, 8, 7, 28, -28, 7),
            one("hi", "नमस्ते", SOUTH_ASIA, 79, 26.5f, 5, 78, 27, 12, 84, 25.5f, 7, 75, 25, 7),
            one("bn", "নমস্কার", SOUTH_ASIA, 89.3f, 23.6f, 5.2f, 89, 23.7f, 10),
            one("mr", "नमस्कार", SOUTH_ASIA, 75.5f, 19, 5.2f, 75.5f, 19.2f, 9),
            one("ta", "வணக்கம்", SOUTH_ASIA, 78.5f, 10.8f, 5.4f, 78.5f, 10.8f, 7, 80.6f, 7.6f, 4),
            one("te", "నమస్కారం", SOUTH_ASIA, 79.3f, 16.8f, 5.4f, 79.5f, 16.5f, 8),
            one("kn", "ನಮಸ್ಕಾರ", SOUTH_ASIA, 75.9f, 14.6f, 5.6f, 76, 14.5f, 7),
            one("gu", "નમસ્તે", SOUTH_ASIA, 71.6f, 22.6f, 5.6f, 71.5f, 22.5f, 7),
            one("ml", "നമസ്കാരം", SOUTH_ASIA, 76.4f, 10.2f, 5.8f, 76.4f, 10.2f, 5),
            one("pa", "ਨਮਸਕਾਰ", SOUTH_ASIA, 75, 31, 5.6f, 75, 31, 7),
            new Place("ur", "سلام", SOUTH_ASIA, at(68.5f, 26.5f), at(72, 27), 4.6f, 68.5f, 27, 9, 81, 27, 5),
            new Place("es-419", "hola", EUROPE_AMERICAS, at(-73, 4), at(-76, 2.5f), 1.25f, -101, 22, 14, -74, 5, 12, -64, -34, 15, -76, -10, 10),
            one("es", "hola", EUROPE_AMERICAS, -4, 40, 4.2f, -4, 40, 9),
            new Place("pt-BR", "olá", EUROPE_AMERICAS, at(-47, -13), at(-14, 4), 1.05f, -47, -14, 22, -8.3f, 39.6f, 5, 36, -17, 8, 17, -12, 7),
            new Place("fr", "bonjour", EUROPE_AMERICAS, at(2.5f, 47), at(-14, 44.5f), 1.2f, 2.5f, 47, 9, -72, 48, 8, -4, 10, 13, 18, 2, 11),
            one("de", "hallo", EUROPE_AMERICAS, 10.4f, 50.8f, 4.8f, 10.5f, 50.8f, 8),
            one("it", "ciao", EUROPE_AMERICAS, 12.4f, 42.8f, 4.8f, 12.3f, 43, 6, 15, 40, 4),
            one("nl", "hallo", EUROPE_AMERICAS, 5.3f, 52.2f, 5.6f, 5.3f, 52.2f, 4.5f),
            one("pl", "cześć", EUROPE_AMERICAS, 19.4f, 52, 4.8f, 19.4f, 52, 7),
            new Place("ru", "привет", EUROPE_AMERICAS, at(40, 55.5f), at(68, 54.5f), 1.35f, 42, 55, 16, 82, 57, 17, 125, 60, 16),
            one("uk", "привіт", EUROPE_AMERICAS, 31.3f, 49, 4.6f, 31.3f, 49, 9),
            one("tr", "merhaba", MIDDLE_EAST_AFRICA, 33.5f, 39, 4.6f, 33.5f, 39, 9),
            new Place("ar", "مرحبا", MIDDLE_EAST_AFRICA, at(45, 24), at(28, 26), 2.1f, 45, 24, 14, 30, 28, 9, 4, 31, 12, -7, 32.5f, 6, 44, 33, 6),
            new Place("fa", "سلام", MIDDLE_EAST_AFRICA, at(54, 32.6f), at(56, 32), 3.8f, 54, 32.6f, 12, 66, 34.6f, 5),
            new Place("id", "halo", EAST_ASIA, at(110, -7.2f), at(111, -3), 3.3f, 110, -7.2f, 8, 102, -1.5f, 9, 114, -1, 8, 121, -3, 7),
            new Place("ms", "helo", EAST_ASIA, at(102, 4), at(106, 4), 4, 102, 4, 6, 113.5f, 3, 6),
            new Place("fil", "kumusta", EAST_ASIA, at(121.2f, 14.8f), at(122, 14.6f), 4.4f, 121.2f, 15, 6, 124.5f, 8.5f, 6),
            new Place("vi", "xin chào", EAST_ASIA, at(105.8f, 20.8f), at(107, 19.8f), 4, 105.8f, 20.8f, 6, 107.6f, 12.5f, 7),
            one("th", "สวัสดี", EAST_ASIA, 101, 15.6f, 4.6f, 101, 15.6f, 8),
            new Place("ja", "こんにちは", EAST_ASIA, at(138.6f, 36), at(137, 37), 4, 138.6f, 36, 8, 142.5f, 43, 5, 131.5f, 33.2f, 5),
            one("ko", "안녕하세요", EAST_ASIA, 127.8f, 36.8f, 5, 127.8f, 36.8f, 6),
            new Place("zh-Hans", "你好", EAST_ASIA, at(110, 32), at(108, 33), 2.6f, 112, 31, 20, 104, 30, 13, 117, 39, 11),
            new Place("zh-Hant", "你好", EAST_ASIA, at(121, 23.9f), at(118, 23.5f), 4.8f, 121, 23.8f, 5, 114.2f, 22.6f, 4),
            new Place("sw", "habari", MIDDLE_EAST_AFRICA, at(37.5f, -5), at(36, -3), 3.6f, 37.5f, -5, 11, 38.5f, 0, 7)};

    /** The parts of the world, by the numbers above: the middle of the map, and how close. */
    static final float[][] AREAS = {{x(80), y(21), 3.1f}, {x(117), y(17), 1.9f}, {x(-28), y(34), .86f}, {x(40), y(20), 1.9f}};

    /** Where people stand when Confess speaks English to them: country, longitude, latitude. */
    private static final String COUNTRIES = "IN 78 21.5,PK 69.5 30,BD 90 24,NP 84 28,LK 80.7 7.7,AF 66 34,BT 90.4 27.4,MV 73.4 4,"
            + "CN 104 34,TW 121 23.8,HK 114.2 22.4,MO 113.6 22.2,JP 138.4 36.4,KR 127.8 36.4,MN 103.8 46.9,ID 113.8 -2.5,MY 102.2 4,SG 103.8 1.4,"
            + "TH 101 15.4,VN 107.6 15,PH 122 13,MM 96 21,KH 105 12.6,LA 103 18.6,BN 114.7 4.5,TL 125.8 -8.8,"
            + "AU 147 -30,NZ 172.5 -41,FJ 178 -17.8,PG 144.5 -6.5,"
            + "US -96 39,CA -100 53,MX -102 23.5,GT -90.3 15.7,HN -86.6 14.8,SV -88.9 13.7,NI -85 12.9,CR -84 10,PA -80 8.5,CU -79 21.8,DO -70.5 18.9,"
            + "HT -72.4 19,JM -77.3 18.1,PR -66.4 18.2,TT -61.3 10.4,CO -73.5 4,VE -66.2 7,EC -78.4 -1.4,PE -75 -9.5,BO -64.7 -16.7,BR -51 -11,"
            + "PY -58.4 -23.3,UY -56 -32.8,AR -65 -35,CL -71 -33.5,GY -59 5,SR -56 4,"
            + "GB -1.5 52.8,IE -8 53.2,PT -8.2 39.6,ES -3.7 40.2,FR 2.5 46.7,BE 4.6 50.6,NL 5.4 52.2,LU 6.1 49.8,DE 10.4 51,CH 8.2 46.8,AT 14.2 47.6,"
            + "IT 12.4 42.9,MT 14.4 35.9,DK 9.5 56,NO 9 61,SE 15.5 60.5,FI 26 62.5,IS -18.6 65,EE 25.6 58.7,LV 24.8 57,LT 23.9 55.3,PL 19.4 52,"
            + "CZ 15.4 49.8,SK 19.5 48.7,HU 19.4 47.1,RO 25 45.9,BG 25.3 42.7,GR 22.4 39.3,CY 33.2 35,AL 20 41,MK 21.7 41.6,RS 20.8 44,XK 20.9 42.6,"
            + "ME 19.3 42.8,BA 17.8 44.2,HR 16 45.2,SI 14.9 46.1,UA 31.3 49,BY 28 53.5,MD 28.5 47.2,RU 40 55.7,"
            + "TR 33.5 39,GE 43.6 42.2,AM 44.9 40.2,AZ 47.7 40.3,KZ 67 48,UZ 64 41.5,TM 59 39,KG 74.6 41.4,TJ 71 38.6,"
            + "IR 54 32.6,IQ 43.7 33,SY 38.5 35,LB 35.9 33.9,IL 34.9 31.4,PS 35.2 31.9,JO 36.7 31.2,SA 45 24,AE 54.4 23.9,QA 51.2 25.3,BH 50.5 26,"
            + "KW 47.6 29.3,OM 57 21,YE 47.8 15.6,EG 30 27,LY 17.5 27,TN 9.6 34,DZ 3 30,MA -6.5 32,SD 30 15.6,SS 30.3 7.3,"
            + "ET 39.6 8.6,ER 38.9 15.4,DJ 42.6 11.8,SO 46 5,KE 38 .5,UG 32.4 1.3,TZ 35 -6.3,RW 30 -2,BI 29.9 -3.4,CD 23.6 -2.8,CG 15.3 -.8,GA 11.8 -.6,"
            + "CM 12.6 5.6,CF 20.9 6.6,TD 18.7 15.4,NE 9.4 17.3,NG 8 9.4,BJ 2.3 9.6,TG 1 8.5,GH -1.2 7.9,CI -5.6 7.5,BF -1.7 12.3,ML -3.6 17,"
            + "SN -14.5 14.4,GM -15.4 13.4,GN -10.9 10.4,GW -15 12,SL -11.8 8.5,LR -9.3 6.4,MR -10.3 20.2,AO 17.6 -12.3,ZM 27.8 -13.4,MW 34.3 -13.2,"
            + "MZ 35.5 -17.3,ZW 29.9 -19,BW 23.8 -22.2,NA 17.2 -22.1,ZA 25 -29,LS 28.2 -29.6,SZ 31.5 -26.5,MG 46.7 -19.4,MU 57.6 -20.2";

    private static final Map<String, Place> BY_TAG = new HashMap<>();

    static {
        for (Place p : ALL) BY_TAG.put(p.tag, p);
    }

    private LanguagePlaces() { }

    @NonNull
    static Place of(@NonNull String tag) {
        Place p = BY_TAG.get(tag);
        return p != null ? p : ALL[0];
    }

    private static Place one(@NonNull String tag, @NonNull String hello, int area, float lon, float lat, float zoom, float... lights) {
        return new Place(tag, hello, area, at(lon, lat), at(lon, lat), zoom, lights);
    }

    private static float[] at(float lon, float lat) {
        return new float[]{lon, lat};
    }

    static float x(float lon) {
        return (lon + 180f) / 360f * 1000f;
    }

    static float y(float lat) {
        return (float) (500 - 1000 / (2 * Math.PI) * Math.log(Math.tan(Math.PI / 4 + lat * Math.PI / 360)));
    }

    /**
     * Longitude and latitude of the country this phone belongs to: its SIM card's, or the one it's set to. Never where
     * it is; Confess doesn't ask for that here, and none of it leaves the phone.
     */
    @Nullable
    static float[] home(@NonNull Context c) {
        TelephonyManager t = c.getSystemService(TelephonyManager.class);
        String sim = t == null ? null : t.getSimCountryIso();
        float[] at = country(sim);
        return at != null ? at : country(AppLanguage.phoneLocale(c).getCountry());
    }

    @Nullable
    private static float[] country(@Nullable String code) {
        if (code == null || code.length() != 2) return null;
        int from = ("," + COUNTRIES).indexOf("," + code.toUpperCase(Locale.ROOT) + " ");
        if (from < 0) return null;
        int to = COUNTRIES.indexOf(',', from);
        String[] p = COUNTRIES.substring(from, to < 0 ? COUNTRIES.length() : to).split(" ");
        return at(Float.parseFloat(p[1]), Float.parseFloat(p[2]));
    }

    /** The part of the world a place is in, so that its languages come first. */
    static int area(@Nullable float[] at) {
        if (at == null) return SOUTH_ASIA;
        float lon = at[0], lat = at[1];
        if (lon < -25) return EUROPE_AMERICAS;
        if (lon > 91) return EAST_ASIA;
        if (lon >= 60) return lat < 37 ? SOUTH_ASIA : EUROPE_AMERICAS;
        return lat > 36 && !(lon > 26 && lat < 42) ? EUROPE_AMERICAS : MIDDLE_EAST_AFRICA;
    }
}
