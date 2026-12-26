// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import java.util.Date;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.format.DateFormat;
import android.widget.Toast;

import com.aragaer.jtt.resources.StringResources;

/* The "going to bed" button: no screen of its own, it notes the moment
 * and says so.  Reached from the settings and from the long-press menu
 * of the app icon. */
public class BedtimeActivity extends Activity {
    static final String EXTRA_SELF_TEST = "com.aragaer.jtt.extra.SELF_TEST";

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StringResources.setLocaleToContext(this);
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(this);
        final boolean testBuild = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (testBuild && Build.VERSION.SDK_INT >= 34
                && getIntent().getBooleanExtra(EXTRA_SELF_TEST, false)) {
            SleepWriter.selfTest(getApplicationContext());
        } else if (!pref.getBoolean(Settings.PREF_SLEEP, false)) {
            Toast.makeText(this, R.string.sleep_off, Toast.LENGTH_LONG).show();
        } else {
            final long now = System.currentTimeMillis();
            pref.edit().putLong(SleepTracker.BED_AT, now).apply();
            Toast.makeText(this, getString(R.string.sleep_bed_marked,
                        DateFormat.getTimeFormat(this).format(new Date(now))),
                    Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
