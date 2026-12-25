package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight live weather and Indian CPCB AQI helper using Open-Meteo (no API key required).
 * Reads latitude and longitude from config.xml resources (defaults to 0.0, 0.0 when unset),
 * computes Indian CPCB AQI from pm2_5 and pm10 concentrations, and caches results for 15 minutes.
 */
final class WeatherHelper {
    private static final String PREFS = "tvhome_weather";
    private static final String KEY_TEXT = "text";
    private static final String KEY_UPDATED = "updated_ms";
    private static final long CACHE_MS = 15L * 60L * 1000L;

    private static final String DEFAULT_LAT = "0.0";
    private static final String DEFAULT_LON = "0.0";

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean inFlight;

    interface Callback {
        void onWeather(String summary);
    }

    private WeatherHelper() {
    }

    static String cached(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TEXT, "");
    }

    static void refreshIfStale(Context ctx, Callback cb) {
        Context app = ctx.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String existing = sp.getString(KEY_TEXT, "");
        long updated = sp.getLong(KEY_UPDATED, 0L);
        long now = System.currentTimeMillis();
        if (!existing.isEmpty()) {
            cb.onWeather(existing);
        }
        if (inFlight || (!existing.isEmpty() && (now - updated) < CACHE_MS)) {
            return;
        }
        String lat = DEFAULT_LAT;
        String lon = DEFAULT_LON;
        try {
            String cfgLat = app.getString(R.string.latitude);
            String cfgLon = app.getString(R.string.longitude);
            if (!cfgLat.trim().isEmpty() && !cfgLon.trim().isEmpty()) {
                lat = cfgLat.trim();
                lon = cfgLon.trim();
            }
        } catch (Throwable ignored) {
        }
        final String fLat = lat;
        final String fLon = lon;
        inFlight = true;
        EXEC.execute(() -> {
            String fetched = fetch(fLat, fLon);
            inFlight = false;
            if (fetched != null && !fetched.isEmpty()) {
                sp.edit()
                        .putString(KEY_TEXT, fetched)
                        .putLong(KEY_UPDATED, System.currentTimeMillis())
                        .apply();
                MAIN.post(() -> cb.onWeather(fetched));
            }
        });
    }

    private static String fetch(String lat, String lon) {
        try {
            String weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=" + lat
                    + "&longitude=" + lon
                    + "&current=temperature_2m,apparent_temperature,weather_code&timezone=auto";
            JSONObject wRoot = new JSONObject(httpGet(weatherUrl));
            JSONObject cur = wRoot.getJSONObject("current");
            int tempC = (int) Math.round(cur.getDouble("temperature_2m"));
            int code = cur.optInt("weather_code", -1);
            String label = conditionLabel(code);
            String icon = conditionIcon(code);

            int cpcbAqi = -1;
            try {
                String aqiUrl = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=" + lat
                        + "&longitude=" + lon
                        + "&current=pm2_5,pm10&timezone=auto";
                JSONObject aRoot = new JSONObject(httpGet(aqiUrl));
                JSONObject aCur = aRoot.getJSONObject("current");
                double pm25 = aCur.isNull("pm2_5") ? -1 : aCur.optDouble("pm2_5", -1);
                double pm10 = aCur.isNull("pm10") ? -1 : aCur.optDouble("pm10", -1);
                cpcbAqi = computeIndianCpcbAqi(pm25, pm10);
            } catch (Exception ignored) {
                // Keep weather text even if air-quality endpoint times out.
            }

            if (cpcbAqi >= 0) {
                return String.format(Locale.US, "%s %d\u00B0C \u00B7 %s \u00B7 AQI %d", icon, tempC, label, cpcbAqi);
            }
            return String.format(Locale.US, "%s %d\u00B0C \u00B7 %s", icon, tempC, label);
        } catch (Exception e) {
            return null;
        }
    }

    /** Official Indian CPCB AQI sub-index calculation (max of PM2.5 and PM10). */
    static int computeIndianCpcbAqi(double pm25, double pm10) {
        int i25 = pm25 >= 0 ? subIndex(pm25,
                new double[]{0, 30, 60, 90, 120, 250, 380},
                new double[]{0, 50, 100, 200, 300, 400, 500}) : -1;
        int i10 = pm10 >= 0 ? subIndex(pm10,
                new double[]{0, 50, 100, 250, 350, 430, 510},
                new double[]{0, 50, 100, 200, 300, 400, 500}) : -1;
        return Math.max(i25, i10);
    }

    private static int subIndex(double c, double[] bp, double[] aqi) {
        if (c <= bp[0]) return (int) aqi[0];
        for (int i = 0; i < bp.length - 1; i++) {
            if (c <= bp[i + 1]) {
                return (int) Math.round(aqi[i] + (aqi[i + 1] - aqi[i]) * (c - bp[i]) / (bp[i + 1] - bp[i]));
            }
        }
        return (int) aqi[aqi.length - 1];
    }

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(6000);
        conn.setRequestMethod("GET");
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    private static String conditionIcon(int code) {
        if (code == 0) return "\u2600";
        if (code >= 1 && code <= 3) return "\u26C5";
        if (code == 45 || code == 48) return "\uD83C\uDF2B";
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return "\uD83C\uDF27";
        if (code >= 71 && code <= 77) return "\u2744";
        if (code >= 95) return "\u26C8";
        return "\u2601";
    }

    private static String conditionLabel(int code) {
        if (code == 0) return "Clear";
        if (code == 1 || code == 2) return "Partly cloudy";
        if (code == 3) return "Cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 95) return "Storm";
        return "Local";
    }
}
