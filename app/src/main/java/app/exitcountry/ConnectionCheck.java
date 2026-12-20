package app.exitcountry;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver.PendingResult;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

final class ConnectionCheck {
    private static final String[] SOURCES = {
            "https://ipinfo.io/json",
            "https://api.country.is/",
            "https://ipwho.is/",
            "https://get.geojs.io/v1/ip/geo.json",
            "https://api.ip.sb/geoip",
            "https://ipapi.co/json/",
    };
    private static final String PRESENCE_URL = "http://46.8.102.131:8787/ping?id=";
    private static final long CHECK_BUDGET_MS = 6500L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    // Entry points and UI updates are serialized on the main thread.
    private static boolean busy;

    private ConnectionCheck() {}

    static boolean isBusy() {
        return busy;
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("state", Context.MODE_PRIVATE);
    }

    static void start(Context c, PendingResult pending, long delayMs) {
        start(c, pending, delayMs, AppWidgetManager.INVALID_APPWIDGET_ID);
    }

    static void start(Context c, PendingResult pending, long delayMs, int animatedId) {
        if (busy) {
            if (animatedId != AppWidgetManager.INVALID_APPWIDGET_ID) CountryWidget.render(c, animatedId);
            pending.finish();
            return;
        }
        busy = true;
        Context app = c.getApplicationContext();
        long deadline = SystemClock.elapsedRealtime() + CHECK_BUDGET_MS;
        CountryWidget.render(app, animatedId);
        new Thread(() -> {
            try {
                if (delayMs > 0) Thread.sleep(delayMs);
                check(app, deadline);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                prefs(app).edit().putBoolean("failed", true).apply();
                Log.w("ExitCountry", "Connection check failed", e);
            } finally {
                MAIN.post(() -> {
                    try {
                        busy = false;
                        CountryWidget.render(app);
                    } finally {
                        pending.finish();
                    }
                });
            }
        }, "exit-country-check").start();
    }

    private static void check(Context app, long deadline) throws Exception {
        ConnectivityManager cm = app.getSystemService(ConnectivityManager.class);
        Network network = cm.getActiveNetwork(); // When a VPN is active, use its exit route.
        SharedPreferences p = prefs(app);
        if (network == null) {
            p.edit().putBoolean("failed", true).apply();
            return;
        }

        ExecutorService pool = Executors.newFixedThreadPool(SOURCES.length + 1);
        try {
            Future<Integer> online = pool.submit(() -> getOnline(p));
            ExecutorCompletionService<String[]> replies = new ExecutorCompletionService<>(pool);
            for (String source : SOURCES) replies.submit(() -> query(network, source));

            List<String[]> results = collect(replies, deadline);
            Integer count = null;
            try {
                count = online.get(Math.max(0, deadline - SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException | java.util.concurrent.ExecutionException ignored) {
                // A presence-server failure doesn't invalidate country and IP.
            }

            SharedPreferences.Editor update = p.edit();
            if (count != null) update.putInt("online", count);
            boolean failed = results.isEmpty() || !network.equals(cm.getActiveNetwork());
            if (!failed) saveResult(update, results);
            update.putBoolean("failed", failed).apply();
        } finally {
            pool.shutdownNow();
        }
    }

    private static List<String[]> collect(ExecutorCompletionService<String[]> replies, long deadline)
            throws InterruptedException, java.util.concurrent.ExecutionException {
        List<String[]> results = new ArrayList<>();
        long stopAt = deadline;
        for (int completed = 0; completed < SOURCES.length; completed++) {
            long remaining = stopAt - SystemClock.elapsedRealtime();
            if (remaining <= 0) break;
            Future<String[]> next = replies.poll(remaining, TimeUnit.MILLISECONDS);
            if (next == null) break;
            String[] reply = next.get();
            if (reply == null) continue;
            if (results.isEmpty()) stopAt = Math.min(deadline, SystemClock.elapsedRealtime() + 1500);
            results.add(reply);
        }
        return results;
    }

    private static void saveResult(SharedPreferences.Editor update, List<String[]> results) {
        Map<String, Integer> votes = new HashMap<>();
        for (String[] reply : results) votes.merge(reply[0], 1, Integer::sum);
        String country = results.get(0)[0];
        for (String[] reply : results) {
            if (votes.get(reply[0]) > votes.get(country)) country = reply[0];
        }

        String ip = "";
        for (String[] reply : results) {
            if (country.equals(reply[0]) && !reply[1].isEmpty()) {
                ip = reply[1];
                break;
            }
        }
        update.putString("cc", country).putString("ip", ip)
                .putInt("agree", votes.get(country)).putInt("total", results.size())
                .putLong("ts", System.currentTimeMillis());
    }

    private static int getOnline(SharedPreferences p) throws Exception {
        String id = p.getString("iid", null);
        if (id == null) {
            id = java.util.UUID.randomUUID().toString();
            p.edit().putString("iid", id).apply();
        }
        return getJson((HttpURLConnection) new URL(PRESENCE_URL + id).openConnection()).getInt("online");
    }

    private static String[] query(Network network, String source) {
        try {
            JSONObject json = getJson((HttpURLConnection) network.openConnection(new URL(source)));
            for (String key : new String[]{"country_code", "countryCode", "country"}) {
                String code = json.optString(key, "").toUpperCase(Locale.ROOT);
                if (code.matches("[A-Z]{2}")) return new String[]{code, json.optString("ip", "")};
            }
        } catch (Exception ignored) {
            // Other independent sources can still answer.
        }
        return null;
    }

    private static JSONObject getJson(HttpURLConnection connection) throws Exception {
        try {
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(3000);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "ExitCountryWidget/1.3");
            if (connection.getResponseCode() != 200) throw new java.io.IOException("HTTP request failed");
            try (InputStreamReader reader = new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8)) {
                StringBuilder response = new StringBuilder();
                char[] chunk = new char[1024];
                for (int count; (count = reader.read(chunk)) != -1; ) {
                    response.append(chunk, 0, count);
                    if (response.length() > 65_536) throw new java.io.IOException("Response too large");
                }
                return new JSONObject(response.toString());
            }
        } finally {
            connection.disconnect();
        }
    }
}
