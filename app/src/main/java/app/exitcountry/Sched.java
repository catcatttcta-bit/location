package app.exitcountry;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;

final class Sched {
    static final long TICK_MS = 60_000L;
    private static final String NEXT_TICK = "next_tick";
    private static final String EXACT = "exact_tick";

    private Sched() {}

    static int[] widgetIds(Context c) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, CountryWidget.class));
    }

    static boolean exactAvailable(Context c) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    static void ensureTick(Context c) {
        SharedPreferences p = c.getSharedPreferences("schedule", Context.MODE_PRIVATE);
        long remaining = p.getLong(NEXT_TICK, 0) - SystemClock.elapsedRealtime();
        if (remaining <= 0 || remaining > TICK_MS || p.getBoolean(EXACT, false) != exactAvailable(c)) {
            scheduleTick(c);
        }
    }

    static void scheduleTick(Context c) {
        AlarmManager alarms = c.getSystemService(AlarmManager.class);
        long next = SystemClock.elapsedRealtime() + TICK_MS;
        boolean exact = exactAvailable(c);
        if (exact) {
            try {
                alarms.setExact(AlarmManager.ELAPSED_REALTIME, next, tickIntent(c));
            } catch (SecurityException revoked) {
                exact = false;
            }
        }
        if (!exact) alarms.set(AlarmManager.ELAPSED_REALTIME, next, tickIntent(c));
        c.getSharedPreferences("schedule", Context.MODE_PRIVATE).edit()
                .putLong(NEXT_TICK, next).putBoolean(EXACT, exact).apply();
    }

    static boolean screenOn(Context c) {
        return c.getSystemService(PowerManager.class).isInteractive();
    }

    static void cancel(Context c) {
        c.getSystemService(AlarmManager.class).cancel(tickIntent(c));
        c.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(networkIntent(c));
        c.getSharedPreferences("schedule", Context.MODE_PRIVATE).edit().clear().apply();
    }

    static void listenNetwork(Context c) {
        c.getSystemService(ConnectivityManager.class).registerNetworkCallback(new NetworkRequest.Builder()
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build(), networkIntent(c));
    }

    private static PendingIntent tickIntent(Context c) {
        // This also replaces the old wakeup alarm on an in-place upgrade.
        return PendingIntent.getBroadcast(c, 2,
                new Intent(c, CountryWidget.class).setAction(CountryWidget.ACTION_TICK),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent networkIntent(Context c) {
        return PendingIntent.getBroadcast(c, 1, new Intent(c, NetReceiver.class),
                PendingIntent.FLAG_MUTABLE);
    }
}
