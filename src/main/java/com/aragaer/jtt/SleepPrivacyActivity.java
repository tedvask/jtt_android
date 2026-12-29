// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;

import com.aragaer.jtt.resources.StringResources;

/* What the app does with health data.  Android opens this from its
 * own screen of health permissions, and shows those permissions only
 * for an app that has such a page. */
public class SleepPrivacyActivity extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StringResources.setLocaleToContext(this);
        new AlertDialog.Builder(this)
            .setTitle(R.string.sleep_privacy_title)
            .setMessage(R.string.sleep_privacy)
            .setPositiveButton(android.R.string.ok, null)
            .setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override public void onDismiss(DialogInterface dialog) {
                        finish();
                    }
                })
            .show();
    }
}
