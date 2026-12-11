package com.mrmaba.technews;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.CompoundButton;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import androidx.core.view.WindowCompat;

import java.util.Calendar;

/** The five switches the app offers, plus the digest time. */
public class SettingsActivity extends Activity {

    private Prefs prefs;
    private TextView digestTime;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_settings);
        InsetsUtil.apply(findViewById(R.id.root));

        prefs = new Prefs(this);

        ImageButton back = findViewById(R.id.back);
        back.setOnClickListener(v -> finish());

        Switch notifySwitch = findViewById(R.id.notify_switch);
        notifySwitch.setChecked(prefs.notifyNew());
        notifySwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.setNotifyNew(isChecked);
            Scheduler.apply(this);
        });

        Switch digestSwitch = findViewById(R.id.digest_switch);
        digestSwitch.setChecked(prefs.digestEnabled());
        digestSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.setDigestEnabled(isChecked);
            Scheduler.apply(this);
        });

        android.widget.Switch adblockSwitch = findViewById(R.id.adblock_switch);
        adblockSwitch.setChecked(prefs.adBlockEnabled());
        adblockSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> prefs.setAdBlockEnabled(isChecked));

        digestTime = findViewById(R.id.digest_time);
        updateDigestLabel();
        findViewById(R.id.digest_time_row).setOnClickListener(v -> pickTime());

        buildSourceSwitches();

        findViewById(R.id.diagnostics_row).setOnClickListener(v -> showDiagnostics());
    }

    private void showDiagnostics() {
        java.util.List<String> lines = LinkResolver.debugLog();
        String crash = MrmabaCrash.last(this);
        String text = (crash.isEmpty() ? "" : "آخر انهيار:\n" + crash + "\n---\n")
                + (lines.isEmpty() ? "لا يوجد سجل بعد" : android.text.TextUtils.join("\n", lines));
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.thumbs_debug)
                .setMessage(text)
                .setPositiveButton(R.string.back, null)
                .setNeutralButton("مسح كاش الصور", (dialog, which) -> {
                    LinkResolver.get(this).clearCache();
                    android.widget.Toast.makeText(this, "تم مسح كاش الصور", android.widget.Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void updateDigestLabel() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, prefs.digestHour());
        calendar.set(Calendar.MINUTE, prefs.digestMinute());
        digestTime.setText(DateFormat.getTimeFormat(this).format(calendar.getTime()));
    }

    private void pickTime() {
        new TimePickerDialog(this, (view, hour, minute) -> {
            prefs.setDigestTime(hour, minute);
            updateDigestLabel();
            Scheduler.apply(this);
        }, prefs.digestHour(), prefs.digestMinute(), DateFormat.is24HourFormat(this)).show();
    }

    private void buildSourceSwitches() {
        LinearLayout container = findViewById(R.id.sources_container);
        for (final FeedSource source : FeedSource.ALL) {
            Switch toggle = new Switch(this);
            toggle.setText(source.name);
            toggle.setTextColor(getColor(R.color.textPrimary));
            toggle.setTextSize(15f);
            toggle.setPadding(0, dp(10), 0, dp(10));
            toggle.setChecked(prefs.isSourceEnabled(source.url));
            toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    prefs.setSourceEnabled(source.url, isChecked);
                }
            });
            container.addView(toggle);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
