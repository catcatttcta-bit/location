package app.exitcountry;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.icu.text.BreakIterator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RemoteViews;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {
    private SharedPreferences options;
    private FrameLayout preview;
    private Button decorationChoice;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.settings);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            findViewById(R.id.settings_title).setAccessibilityHeading(true);
        }
        options = WidgetOptions.prefs(this);
        preview = findViewById(R.id.preview_frame);
        decorationChoice = findViewById(R.id.decoration_choice);
        decorationChoice.setOnClickListener(v -> chooseDecoration());
        findViewById(R.id.allow_precise).setOnClickListener(v -> openAlarmSettings());
        findViewById(R.id.wallpaper_note).setVisibility(
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S ? View.VISIBLE : View.GONE);
        setupPalettes();
        setupSwitch(R.id.show_ip, WidgetOptions.SHOW_IP);
        setupSwitch(R.id.show_online, WidgetOptions.SHOW_ONLINE);
        updatePreview();
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean exact = Sched.exactAvailable(this);
        TextView status = findViewById(R.id.minute_status);
        status.setText(exact ? R.string.minute_enabled : R.string.minute_disabled);
        findViewById(R.id.allow_precise).setVisibility(exact ? View.GONE : View.VISIBLE);
        if (Sched.widgetIds(this).length > 0) Sched.ensureTick(this);
    }

    private void setupPalettes() {
        RadioGroup group = findViewById(R.id.palette_choices);
        for (WidgetOptions.Palette palette : WidgetOptions.Palette.values()) {
            RadioButton choice = new RadioButton(this);
            choice.setId(View.generateViewId());
            choice.setText(palette.label);
            choice.setMinHeight(dp(48));
            group.addView(choice, new RadioGroup.LayoutParams(-1, -2));
            if (palette == WidgetOptions.palette(options)) group.check(choice.getId());
            choice.setOnClickListener(v -> {
                options.edit().putString(WidgetOptions.PALETTE, palette.name()).apply();
                appearanceChanged();
            });
        }
    }

    private void setupSwitch(int id, String key) {
        Switch toggle = findViewById(id);
        toggle.setChecked(options.getBoolean(key, true));
        toggle.setOnCheckedChangeListener((view, checked) -> {
            options.edit().putBoolean(key, checked).apply();
            appearanceChanged();
        });
    }

    private void chooseDecoration() {
        WidgetOptions.Decoration[] choices = WidgetOptions.Decoration.values();
        String[] names = new String[choices.length];
        for (int i = 0; i < choices.length; i++) names[i] = getString(choices[i].label);
        new AlertDialog.Builder(this).setTitle(R.string.decoration)
                .setSingleChoiceItems(names, WidgetOptions.decoration(options).ordinal(), (dialog, which) -> {
                    dialog.dismiss();
                    WidgetOptions.Decoration choice = choices[which];
                    if (choice == WidgetOptions.Decoration.CUSTOM) {
                        enterSymbol();
                    } else {
                        options.edit().putString(WidgetOptions.DECORATION, choice.name()).apply();
                        appearanceChanged();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void enterSymbol() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        input.setHint(R.string.custom_hint);
        input.setText(options.getString(WidgetOptions.CUSTOM_SYMBOL, ""));
        input.setSelection(input.length());
        FrameLayout holder = new FrameLayout(this);
        holder.setPadding(dp(24), 0, dp(24), 0);
        holder.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.decoration_custom)
                .setView(holder).setPositiveButton(R.string.save, null)
                .setNegativeButton(android.R.string.cancel, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String symbol = input.getText().toString().trim();
            BreakIterator graphemes = BreakIterator.getCharacterInstance();
            graphemes.setText(symbol);
            if (symbol.isEmpty() || graphemes.next() != symbol.length()
                    || symbol.codePoints().allMatch(Character::isWhitespace)
                    || symbol.codePoints().anyMatch(Character::isISOControl)) {
                input.setError(getString(R.string.custom_error));
                return;
            }
            options.edit().putString(WidgetOptions.CUSTOM_SYMBOL, symbol)
                    .putString(WidgetOptions.DECORATION, WidgetOptions.Decoration.CUSTOM.name()).apply();
            dialog.dismiss();
            appearanceChanged();
        }));
        input.requestFocus();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dialog.show();
    }

    private void updatePreview() {
        WidgetOptions.Decoration decoration = WidgetOptions.decoration(options);
        String label = decoration == WidgetOptions.Decoration.CUSTOM
                ? getString(R.string.decoration_custom_selected, WidgetOptions.symbol(options, decoration))
                : getString(decoration.label);
        decorationChoice.setText(getString(R.string.decoration_row, label));

        RemoteViews views = CountryWidget.views(this, true);
        if (preview.getChildCount() == 0) {
            preview.addView(views.apply(this, preview));
        } else {
            views.reapply(this, preview.getChildAt(0));
        }
    }

    private void appearanceChanged() {
        updatePreview();
        CountryWidget.render(this);
    }

    private void openAlarmSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.fromParts("package", getPackageName(), null)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
