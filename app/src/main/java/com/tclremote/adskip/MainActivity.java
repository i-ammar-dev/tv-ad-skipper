package com.tclremote.adskip;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

/**
 * The only screen in this app. It launches on the TV like any other app (D-pad focusable,
 * big text, works from 10 feet away) and does three things:
 *  1. Shows whether the accessibility permission is actually turned on for this app
 *     (that's the real on/off switch; Android requires the user to grant it by hand
 *     in Settings, we can't flip it for them).
 *  2. A local "paused" switch, so skipping can be turned off without revoking the
 *     whole permission.
 *  3. A running count of ads skipped, so it's visible that something is happening.
 */
public class MainActivity extends AppCompatActivity {
    private TextView statusText;
    private TextView countText;
    private Switch pauseSwitch;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);

        statusText = findViewById(R.id.statusText);
        countText = findViewById(R.id.countText);
        pauseSwitch = findViewById(R.id.pauseSwitch);
        Button openAccessibility = findViewById(R.id.openAccessibilityBtn);

        openAccessibility.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));

        pauseSwitch.setOnCheckedChangeListener((CompoundButton b, boolean checked) ->
                prefs.edit().putBoolean(Prefs.KEY_ENABLED, checked).apply());
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean granted = isAccessibilityServiceEnabled();
        boolean skippingOn = prefs.getBoolean(Prefs.KEY_ENABLED, true);

        pauseSwitch.setEnabled(granted);
        pauseSwitch.setChecked(skippingOn);

        if (!granted) {
            statusText.setText(getString(R.string.status_not_granted));
        } else if (!skippingOn) {
            statusText.setText(getString(R.string.status_paused));
        } else {
            statusText.setText(getString(R.string.status_active));
        }

        int count = prefs.getInt(Prefs.KEY_SKIP_COUNT, 0);
        long lastAt = prefs.getLong(Prefs.KEY_LAST_SKIP_AT, 0);
        if (count == 0) {
            countText.setText(getString(R.string.count_none_yet));
        } else {
            String when = lastAt == 0 ? "" : " (last " + DateUtils.getRelativeTimeSpanString(lastAt) + ")";
            countText.setText(getResources().getQuantityString(R.plurals.count_skipped, count, count) + when);
        }
    }

    private boolean isAccessibilityServiceEnabled() {
        AccessibilityManager am = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (am == null) return false;
        List<AccessibilityServiceInfo> enabledServices =
                am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        for (AccessibilityServiceInfo s : enabledServices) {
            if (getPackageName().equals(s.getResolveInfo().serviceInfo.packageName)) return true;
        }
        return false;
    }
}
