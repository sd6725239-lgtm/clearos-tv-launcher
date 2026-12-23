package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight Trakt Device Code OAuth + Recommendations/Watchlist helper.
 * Stores client_id and tokens locally on the TV only; caches fetched titles for 30 minutes.
 */
final class TraktHelper {
    private static final String PREFS = "tvhome_trakt";
    private static final String KEY_CLIENT_ID = "client_id";
    private static final String DEFAULT_CLIENT_ID = "YOUR_TRAKT_CLIENT_ID";
    private static final String DEFAULT_TMDB_KEY = "YOUR_TMDB_API_KEY";
    private static final String KEY_ACCESS = "access_token";
    private static final String KEY_REFRESH = "refresh_token";
    private static final String KEY_EXPIRES = "expires_at_ms";
    private static final String KEY_ITEMS = "items_json";
    private static final String KEY_POSTERS = "posters_json";
    private static final String KEY_UPDATED = "items_updated_ms";
    private static final String KEY_FILTER_VER = "safe_filter_ver";
    private static final int FILTER_VER = 2;
    private static final long CACHE_MS = 10L * 60L * 1000L;

    private static final String API = "https://api.trakt.tv";
    private static final String TMDB_API = "https://api.themoviedb.org/3";
    private static final String TMDB_IMG = "https://image.tmdb.org/t/p/w300";
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final ExecutorService INFO_EXEC = Executors.newSingleThreadExecutor();
    private static final ExecutorService IMG_EXEC = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final android.util.LruCache<String, android.graphics.Bitmap> POSTER_CACHE =
            new android.util.LruCache<>(16);
    private static volatile boolean inFlight;

    interface DeviceCodeCallback {
        void onCode(String verificationUrl, String userCode, String deviceCode, int intervalSec, int expiresInSec);
        void onError(String message);
    }

    interface PollCallback {
        void onAuthorized();
        void onError(String message);
    }

    interface ItemsCallback {
        void onItems(List<String> titles);
    }

    private TraktHelper() {
    }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String clientId(Context ctx) {
        String saved = prefs(ctx).getString(KEY_CLIENT_ID, "").trim();
        return saved.isEmpty() ? DEFAULT_CLIENT_ID : saved;
    }

    static void saveClientId(Context ctx, String id) {
        prefs(ctx).edit().putString(KEY_CLIENT_ID, id == null ? "" : id.trim()).apply();
    }

    static boolean isConnected(Context ctx) {
        return !prefs(ctx).getString(KEY_ACCESS, "").isEmpty() && !clientId(ctx).isEmpty();
    }

    static void disconnect(Context ctx) {
        prefs(ctx).edit()
                .remove(KEY_ACCESS)
                .remove(KEY_REFRESH)
                .remove(KEY_EXPIRES)
                .remove(KEY_ITEMS)
                .remove(KEY_UPDATED)
                .apply();
    }

    static List<String> cachedItems(Context ctx) {
        List<String> out = new ArrayList<>();
        SharedPreferences sp = prefs(ctx);
        if (sp.getInt(KEY_FILTER_VER, 0) < FILTER_VER) return out;
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_ITEMS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String t = arr.optString(i, "").trim();
                if (!t.isEmpty()) out.add(t);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static void requestDeviceCode(Context ctx, String cid, DeviceCodeCallback cb) {
        saveClientId(ctx, cid);
        EXEC.execute(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("client_id", cid.trim());
                JSONObject res = new JSONObject(httpPost(API + "/oauth/device/code", body.toString(), cid.trim(), null));
                String vUrl = res.getString("verification_url");
                String uCode = res.getString("user_code");
                String dCode = res.getString("device_code");
                int interval = Math.max(5, res.optInt("interval", 5));
                int expires = res.optInt("expires_in", 600);
                MAIN.post(() -> cb.onCode(vUrl, uCode, dCode, interval, expires));
            } catch (Exception e) {
                MAIN.post(() -> cb.onError(e.getMessage() == null ? "error" : e.getMessage()));
            }
        });
    }

    static void pollForToken(Context ctx, String cid, String deviceCode, int intervalSec, int expiresInSec, PollCallback cb) {
        Context app = ctx.getApplicationContext();
        EXEC.execute(() -> {
            long deadline = System.currentTimeMillis() + (expiresInSec * 1000L);
            while (System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(intervalSec * 1000L);
                } catch (InterruptedException ie) {
                    return;
                }
                try {
                    JSONObject body = new JSONObject();
                    body.put("code", deviceCode);
                    body.put("client_id", cid.trim());
                    HttpURLConnection conn = openPost(API + "/oauth/device/token", cid.trim(), null);
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                    }
                    int code = conn.getResponseCode();
                    if (code == 200) {
                        JSONObject tok = new JSONObject(readStream(conn.getInputStream()));
                        saveTokens(app, tok);
                        MAIN.post(cb::onAuthorized);
                        return;
                    }
                    conn.disconnect();
                    if (code == 400 || code == 429) {
                        continue; // pending or slow_down
                    }
                    if (code == 404 || code == 410 || code == 418) {
                        MAIN.post(() -> cb.onError("Code expired or denied (" + code + ")"));
                        return;
                    }
                } catch (Exception ignored) {
                }
            }
            MAIN.post(() -> cb.onError("Timed out"));
        });
    }

    static void refreshItemsIfStale(Context ctx, boolean force, ItemsCallback cb) {
        SharedPreferences sp = prefs(ctx);
        int ver = sp.getInt(KEY_FILTER_VER, 0);
        boolean filterOutdated = ver < FILTER_VER;
        if (filterOutdated) {
            sp.edit()
                    .remove(KEY_ITEMS)
                    .remove(KEY_POSTERS)
                    .remove(KEY_UPDATED)
                    .putInt(KEY_FILTER_VER, FILTER_VER)
                    .apply();
            POSTER_CACHE.evictAll();
        }
        List<String> cached = filterOutdated ? new ArrayList<>() : cachedItems(ctx);
        if (!cached.isEmpty()) {
            cb.onItems(cached);
        }
        if (!isConnected(ctx)) return;
        long updated = sp.getLong(KEY_UPDATED, 0L);
        if (inFlight || (!force && !filterOutdated && !cached.isEmpty() && System.currentTimeMillis() - updated < CACHE_MS)) {
            return;
        }
        inFlight = true;
        Context app = ctx.getApplicationContext();
        EXEC.execute(() -> {
            List<String> fetched = fetchRecommendations(app);
            inFlight = false;
            JSONArray arr = new JSONArray();
            for (String t : fetched) arr.put(t);
            prefs(app).edit()
                    .putString(KEY_ITEMS, arr.toString())
                    .putLong(KEY_UPDATED, System.currentTimeMillis())
                    .putInt(KEY_FILTER_VER, FILTER_VER)
                    .apply();
            MAIN.post(() -> cb.onItems(fetched));
        });
    }

    static String posterUrl(Context ctx, String title) {
        try {
            JSONObject map = new JSONObject(prefs(ctx).getString(KEY_POSTERS, "{}"));
            return map.optString(title, "");
        } catch (Exception ignored) {
            return "";
        }
    }

    static void bindPoster(String urlStr, android.widget.ImageView target) {
        if (urlStr == null || urlStr.isEmpty()) return;
        target.setTag(urlStr);
        android.graphics.Bitmap cached = POSTER_CACHE.get(urlStr);
        if (cached != null) {
            target.setImageBitmap(cached);
            return;
        }
        IMG_EXEC.execute(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                try (InputStream is = conn.getInputStream()) {
                    android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                    opts.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
                    android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeStream(is, null, opts);
                    if (bmp != null) {
                        POSTER_CACHE.put(urlStr, bmp);
                        MAIN.post(() -> {
                            if (urlStr.equals(target.getTag())) {
                                target.setImageBitmap(bmp);
                            }
                        });
                    }
                } finally {
                    conn.disconnect();
                }
            } catch (Exception ignored) {
            }
        });
    }

    private static boolean isBlockedCert(String rawCert) {
        if (rawCert == null) return false;
        String c = rawCert.trim().toUpperCase(java.util.Locale.ROOT);
        if (c.isEmpty()) return false;
        return c.equals("NC-17") || c.equals("X") || c.equals("XXX") || c.equals("AO")
                || c.equals("TV-MA") || c.equals("MA") || c.equals("18+") || c.equals("18")
                || c.equals("R18") || c.equals("A") || c.equals("R")
                || c.contains("18+") || c.equals("UA 18+") || c.equals("U/A 18+")
                || c.equals("ADULT");
    }

    private static boolean hasBlockedTmdbRating(JSONObject res, String type) {
        if (res.optBoolean("adult", false)) return true;
        try {
            if ("movie".equals(type) && res.has("release_dates")) {
                JSONArray countries = res.getJSONObject("release_dates").optJSONArray("results");
                if (countries != null) {
                    for (int i = 0; i < countries.length(); i++) {
                        JSONObject cObj = countries.getJSONObject(i);
                        String iso = cObj.optString("iso_3166_1", "");
                        if (!"IN".equals(iso) && !"US".equals(iso)) continue;
                        JSONArray dates = cObj.optJSONArray("release_dates");
                        if (dates == null) continue;
                        for (int j = 0; j < dates.length(); j++) {
                            if (isBlockedCert(dates.getJSONObject(j).optString("certification", ""))) {
                                return true;
                            }
                        }
                    }
                }
            } else if ("tv".equals(type) && res.has("content_ratings")) {
                JSONArray ratings = res.getJSONObject("content_ratings").optJSONArray("results");
                if (ratings != null) {
                    for (int i = 0; i < ratings.length(); i++) {
                        JSONObject rObj = ratings.getJSONObject(i);
                        String iso = rObj.optString("iso_3166_1", "");
                        if (!"IN".equals(iso) && !"US".equals(iso)) continue;
                        if (isBlockedCert(rObj.optString("rating", ""))) {
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    static final class MediaInfo {
        final String title;
        final String year;
        final String rating;
        final String overview;
        final String type;
        final String posterUrl;

        MediaInfo(String title, String year, String rating, String overview, String type, String posterUrl) {
            this.title = title;
            this.year = year;
            this.rating = rating;
            this.overview = overview;
            this.type = type;
            this.posterUrl = posterUrl;
        }
    }

    interface InfoCallback {
        void onInfo(MediaInfo info);
    }

    static void fetchInfo(String title, String fallbackPoster, InfoCallback cb) {
        INFO_EXEC.execute(() -> {
            MediaInfo info = null;
            try {
                String q = java.net.URLEncoder.encode(title, "UTF-8");
                String urlStr = TMDB_API + "/search/multi?api_key=" + DEFAULT_TMDB_KEY
                        + "&include_adult=false&query=" + q;
                JSONObject res = new JSONObject(httpGetSimple(urlStr));
                JSONArray results = res.optJSONArray("results");
                if (results != null) {
                    for (int i = 0; i < results.length(); i++) {
                        JSONObject item = results.getJSONObject(i);
                        String mediaType = item.optString("media_type", "movie");
                        if ("person".equals(mediaType) || item.optBoolean("adult", false)) continue;
                        String displayTitle = item.optString("title", item.optString("name", title));
                        String date = item.optString("release_date", item.optString("first_air_date", ""));
                        String year = date.length() >= 4 ? date.substring(0, 4) : "";
                        double vote = item.optDouble("vote_average", 0.0);
                        String rating = vote > 0 ? String.format(java.util.Locale.US, "\u2605 %.1f / 10", vote) : "";
                        String overview = item.optString("overview", "");
                        String path = item.optString("poster_path", "");
                        String poster = (!path.isEmpty() && !"null".equals(path)) ? TMDB_IMG + path : fallbackPoster;
                        String labelType = "tv".equals(mediaType) ? "TV Series" : "Movie";
                        info = new MediaInfo(displayTitle, year, rating, overview, labelType, poster);
                        break;
                    }
                }
            } catch (Exception ignored) {
            }
            if (info == null) {
                info = new MediaInfo(title, "", "", "No description available right now.", "", fallbackPoster);
            }
            final MediaInfo result = info;
            MAIN.post(() -> cb.onInfo(result));
        });
    }

    private static List<String> fetchRecommendations(Context ctx) {
        List<String> out = new ArrayList<>();
        JSONObject posters = new JSONObject();
        String cid = clientId(ctx);
        String token = prefs(ctx).getString(KEY_ACCESS, "");
        try {
            addTitles(out, posters, API + "/sync/watchlist?extended=full&limit=30", cid, token, 12);
            if (out.size() < 16) {
                addTitles(out, posters, API + "/recommendations/movies?extended=full&limit=30", cid, token, 16 - out.size());
            }
            prefs(ctx).edit().putString(KEY_POSTERS, posters.toString()).apply();
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void addTitles(List<String> out, JSONObject posters, String urlStr, String cid, String token, int maxAdd) {
        try {
            String raw = httpGet(urlStr, cid, token);
            JSONArray arr = new JSONArray(raw);
            int added = 0;
            for (int i = 0; i < arr.length() && added < maxAdd; i++) {
                JSONObject obj = arr.getJSONObject(i);
                JSONObject media = obj.has("movie") ? obj.getJSONObject("movie")
                        : obj.has("show") ? obj.getJSONObject("show") : obj;
                if (isBlockedCert(media.optString("certification", ""))) continue;
                String type = obj.has("show") ? "tv" : "movie";
                String title = media.optString("title", null);
                if (title == null || title.trim().isEmpty()) continue;
                title = title.trim();
                if (out.contains(title)) continue;
                int tmdbId = 0;
                if (media.has("ids")) {
                    tmdbId = media.getJSONObject("ids").optInt("tmdb", 0);
                }
                String pUrl = fetchTmdbPoster(type, tmdbId, title);
                if ("__BLOCKED__".equals(pUrl)) continue;
                out.add(title);
                if (!pUrl.isEmpty()) {
                    try { posters.put(title, pUrl); } catch (Exception ignored) { }
                }
                added++;
            }
        } catch (Exception ignored) {
        }
    }

    private static String fetchTmdbPoster(String type, int tmdbId, String title) {
        try {
            String urlStr;
            if (tmdbId > 0) {
                String append = "tv".equals(type) ? "content_ratings" : "release_dates";
                urlStr = TMDB_API + "/" + type + "/" + tmdbId + "?api_key=" + DEFAULT_TMDB_KEY
                        + "&append_to_response=" + append;
                JSONObject res = new JSONObject(httpGetSimple(urlStr));
                if (hasBlockedTmdbRating(res, type)) return "__BLOCKED__";
                String path = res.optString("poster_path", "");
                if (!path.isEmpty() && !"null".equals(path)) return TMDB_IMG + path;
            }
            String q = java.net.URLEncoder.encode(title, "UTF-8");
            urlStr = TMDB_API + "/search/multi?api_key=" + DEFAULT_TMDB_KEY
                    + "&include_adult=false&query=" + q;
            JSONObject res = new JSONObject(httpGetSimple(urlStr));
            JSONArray results = res.optJSONArray("results");
            if (results != null) {
                for (int i = 0; i < results.length(); i++) {
                    JSONObject item = results.getJSONObject(i);
                    if ("person".equals(item.optString("media_type", ""))) continue;
                    if (item.optBoolean("adult", false)) continue;
                    String path = item.optString("poster_path", "");
                    if (!path.isEmpty() && !"null".equals(path)) return TMDB_IMG + path;
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static String httpGetSimple(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(6000);
        conn.setRequestMethod("GET");
        try {
            return readStream(conn.getInputStream());
        } finally {
            conn.disconnect();
        }
    }

    private static void saveTokens(Context ctx, JSONObject tok) {
        String access = tok.optString("access_token", "");
        String refresh = tok.optString("refresh_token", "");
        long expiresIn = tok.optLong("expires_in", 86400L);
        prefs(ctx).edit()
                .putString(KEY_ACCESS, access)
                .putString(KEY_REFRESH, refresh)
                .putLong(KEY_EXPIRES, System.currentTimeMillis() + (expiresIn * 1000L))
                .apply();
    }

    private static HttpURLConnection openPost(String urlStr, String cid, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        conn.setDoOutput(true);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("trakt-api-version", "2");
        conn.setRequestProperty("trakt-api-key", cid);
        if (token != null && !token.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        return conn;
    }

    private static String httpPost(String urlStr, String json, String cid, String token) throws Exception {
        HttpURLConnection conn = openPost(urlStr, cid, token);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(json.getBytes(StandardCharsets.UTF_8));
        }
        try {
            return readStream(conn.getInputStream());
        } finally {
            conn.disconnect();
        }
    }

    private static String httpGet(String urlStr, String cid, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("trakt-api-version", "2");
        conn.setRequestProperty("trakt-api-key", cid);
        if (token != null && !token.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        try {
            return readStream(conn.getInputStream());
        } finally {
            conn.disconnect();
        }
    }

    private static String readStream(InputStream is) throws Exception {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }
}
