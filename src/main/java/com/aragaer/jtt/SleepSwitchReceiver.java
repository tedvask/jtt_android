// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/* The buttons of the notification shown while the sleep switch is on. */
public class SleepSwitchReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (SleepSwitch.ACTION_UP.equals(intent.getAction()))
            SleepSwitch.turnOff(context.getApplicationContext(), System.currentTimeMillis(), false);
        else if (SleepSwitch.ACTION_DISCARD.equals(intent.getAction()))
            SleepSwitch.discard(context.getApplicationContext());
    }
}
