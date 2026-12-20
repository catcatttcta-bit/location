package app.exitcountry;

import android.animation.ValueAnimator;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Date;
import java.util.Locale;

public class CountryWidget extends AppWidgetProvider {
    static final String ACTION_REFRESH = "app.exitcountry.REFRESH";
    static final String ACTION_TICK = "app.exitcountry.TICK";

    @Override
    public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        Sched.listenNetwork(c);
        Sched.ensureTick(c);
        render(c);
    }

    @Override
    public void onDisabled(Context c) {
        Sched.cancel(c);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        super.onReceive(c, intent);
        String action = intent.getAction();
        if (action == null || Sched.widgetIds(c).length == 0) return;

        switch (action) {
            case ACTION_REFRESH:
                Sched.ensureTick(c);
                int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                        AppWidgetManager.INVALID_APPWIDGET_ID);
                ConnectionCheck.start(c, goAsync(), 0, id);
                break;
            case ACTION_TICK:
                Sched.scheduleTick(c);
                if (Sched.screenOn(c)) ConnectionCheck.start(c, goAsync(), 0);
                break;
            case Intent.ACTION_BOOT_COMPLETED:
            case Intent.ACTION_MY_PACKAGE_REPLACED:
            case AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED:
                Sched.listenNetwork(c);
                Sched.scheduleTick(c);
                render(c);
                if (Sched.screenOn(c)) ConnectionCheck.start(c, goAsync(), 0);
                break;
            case AppWidgetManager.ACTION_APPWIDGET_UPDATE:
                if (Sched.screenOn(c)) ConnectionCheck.start(c, goAsync(), 0);
                break;
            default:
                break;
        }
    }

    private static String flag(String code) {
        if (!code.matches("[A-Z]{2}")) return "🌐";
        int offset = 0x1F1E6 - 'A';
        return new String(new int[]{code.charAt(0) + offset, code.charAt(1) + offset}, 0, 2);
    }

    static void render(Context c) {
        render(c, AppWidgetManager.INVALID_APPWIDGET_ID);
    }

    static void render(Context c, int animatedId) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        for (int id : Sched.widgetIds(c)) {
            RemoteViews views = views(c, false);
            Intent refresh = new Intent(c, CountryWidget.class).setAction(ACTION_REFRESH)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            views.setOnClickPendingIntent(R.id.root, PendingIntent.getBroadcast(c, id, refresh,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            if (id == animatedId && ValueAnimator.areAnimatorsEnabled()) {
                // ViewFlipper replays its in-animation on the same child in the launcher process.
                views.setDisplayedChild(R.id.motion, 0);
            }
            manager.updateAppWidget(id, views);
        }
    }

    static RemoteViews views(Context c, boolean preview) {
        SharedPreferences state = ConnectionCheck.prefs(c);
        SharedPreferences options = WidgetOptions.prefs(c);
        WidgetOptions.Palette palette = WidgetOptions.palette(options);
        WidgetOptions.Decoration decoration = WidgetOptions.decoration(options);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        boolean busy = !preview && ConnectionCheck.isBusy();
        boolean failed = !preview && state.getBoolean("failed", false);
        String code = preview ? "IS" : state.getString("cc", "");
        String ip = preview ? "203.0.113.8" : state.getString("ip", "");
        int online = preview ? 3 : state.getInt("online", 0);

        String country;
        String status;
        if (code.isEmpty()) {
            country = c.getString(failed && !busy ? R.string.no_result : R.string.detecting);
            status = c.getString(failed && !busy ? R.string.tap_to_retry : R.string.checking);
        } else {
            country = new Locale("", code).getDisplayCountry(new Locale("ru"));
            String time = DateFormat.getTimeFormat(c).format(new Date(
                    preview ? System.currentTimeMillis() : state.getLong("ts", 0)));
            if (busy) {
                status = c.getString(R.string.checking);
            } else if (failed) {
                status = c.getString(R.string.stale_at, time);
            } else {
                int agree = preview ? 5 : state.getInt("agree", 1);
                int total = preview ? 6 : state.getInt("total", 1);
                status = c.getString(R.string.updated_at, time, agree, total);
            }
        }
        if (online > 0 && !busy && options.getBoolean(WidgetOptions.SHOW_ONLINE, true)) {
            status = c.getString(R.string.with_online, status, online);
        }

        boolean showIp = !ip.isEmpty() && options.getBoolean(WidgetOptions.SHOW_IP, true);
        boolean terminal = palette == WidgetOptions.Palette.TERMINAL;
        v.setTextViewText(R.id.flag, flag(code));
        v.setTextViewText(R.id.country, terminal ? "> " + country : country);
        v.setTextViewText(R.id.ip, terminal ? "ip=" + ip : ip);
        v.setViewVisibility(R.id.ip, showIp ? View.VISIBLE : View.GONE);
        v.setTextViewText(R.id.status, terminal ? "# " + status : status);
        if (!preview) {
            v.setContentDescription(R.id.root, c.getString(R.string.widget_action, country,
                    showIp ? ip + ". " : "", status));
        }

        String symbol = WidgetOptions.symbol(options, decoration);
        v.setViewVisibility(R.id.mushroom, decoration == WidgetOptions.Decoration.MUSHROOM ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.decoration, symbol.isEmpty() ? View.GONE : View.VISIBLE);
        v.setTextViewText(R.id.decoration, symbol);
        v.setInt(R.id.root, "setBackgroundResource", palette.surface);
        v.setInt(R.id.flag, "setBackgroundResource", palette.tile);
        color(c, v, R.id.country, palette.title);
        color(c, v, R.id.ip, palette.detail);
        color(c, v, R.id.status, failed && !busy ? palette.warning : palette.status);
        return v;
    }

    private static void color(Context c, RemoteViews views, int id, int resource) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorStateList(id, "setTextColor", resource);
        } else {
            views.setTextColor(id, c.getColor(resource));
        }
    }
}
