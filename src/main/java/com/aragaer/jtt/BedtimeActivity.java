// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;


import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;

import com.aragaer.jtt.resources.StringResources;

/* The sleep switch for the long-press menu of the app icon: no screen
 * of its own, it turns the switch and says so. */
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
        } else {
            SleepSwitch.toggle(getApplicationContext(), true);
        }
        finish();
    }
}
