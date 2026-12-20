package app.exitcountry;

import android.content.Context;
import android.content.SharedPreferences;

final class WidgetOptions {
    static final String PALETTE = "palette";
    static final String DECORATION = "decoration";
    static final String CUSTOM_SYMBOL = "custom_symbol";
    static final String SHOW_IP = "show_ip";
    static final String SHOW_ONLINE = "show_online";

    enum Palette {
        WALLPAPER(R.string.palette_wallpaper, R.drawable.bg_widget, R.drawable.bg_flag,
                R.color.wallpaper_title, R.color.wallpaper_detail, R.color.wallpaper_status, R.color.widget_warning),
        TERMINAL(R.string.palette_terminal, R.drawable.bg_widget_terminal, R.drawable.bg_flag_terminal,
                R.color.terminal_title, R.color.terminal_detail, R.color.terminal_status, R.color.terminal_warning),
        MONO(R.string.palette_mono, R.drawable.bg_widget_mono, R.drawable.bg_flag_mono,
                R.color.mono_title, R.color.mono_detail, R.color.mono_status, R.color.widget_warning);

        final int label, surface, tile, title, detail, status, warning;

        Palette(int label, int surface, int tile, int title, int detail, int status, int warning) {
            this.label = label;
            this.surface = surface;
            this.tile = tile;
            this.title = title;
            this.detail = detail;
            this.status = status;
            this.warning = warning;
        }
    }

    enum Decoration {
        MUSHROOM(R.string.decoration_mushroom, ""),
        SANTA(R.string.decoration_santa, "🎅"),
        TREE(R.string.decoration_tree, "🎄"),
        SNOWFLAKE(R.string.decoration_snowflake, "❄️"),
        STAR(R.string.decoration_star, "⭐"),
        ROCKET(R.string.decoration_rocket, "🚀"),
        CUSTOM(R.string.decoration_custom, ""),
        NONE(R.string.decoration_none, "");

        final int label;
        final String symbol;

        Decoration(int label, String symbol) {
            this.label = label;
            this.symbol = symbol;
        }
    }

    private WidgetOptions() {}

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("appearance", Context.MODE_PRIVATE);
    }

    static Palette palette(SharedPreferences prefs) {
        return Palette.valueOf(prefs.getString(PALETTE, Palette.WALLPAPER.name()));
    }

    static Decoration decoration(SharedPreferences prefs) {
        return Decoration.valueOf(prefs.getString(DECORATION, Decoration.MUSHROOM.name()));
    }

    static String symbol(SharedPreferences prefs, Decoration decoration) {
        return decoration == Decoration.CUSTOM ? prefs.getString(CUSTOM_SYMBOL, "") : decoration.symbol;
    }
}
