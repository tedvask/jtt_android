// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import java.util.Calendar;
import java.util.Date;
import java.util.List;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;
import android.preference.PreferenceManager;
import android.util.Log;

import com.aragaer.jtt.core.SleepLogic;

/* Notes when the phone is in use (unlock to lock) and, once the alarm
 * has rung, writes the night - from going to bed to the alarm - into
 * Health Connect. */
class SleepTracker extends BroadcastReceiver implements ClockAlarm.Rang {
    private static final String TAG = "JTT_SLEEP";

    /* moment of the last "going to bed" press */
    static final String BED_AT = "jtt_sleep_bed_at";
    /* how the latest night went: "ok|start|end|awakenings",
     * "none|alarm", "access|alarm" or "error|alarm|text" */
    static final String RESULT = "jtt_sleep_result";
    private static final String USES = "jtt_sleep_uses";
    private static final String OPEN = "jtt_sleep_use_open";
    /* end of the night written last */
    private static final String LAST_END = "jtt_sleep_last_end";
    private static final long STALE_MS = 12 * 60 * 60 * 1000L;

    private final Context context;
    private final SharedPreferences pref;

    SleepTracker(Context ctx) {
        context = ctx;
        pref = PreferenceManager.getDefaultSharedPreferences(ctx);
        final IntentFilter filter = new IntentFilter(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON); // for a phone without a lock screen
        // Exported on purpose: the unlock notice comes from the lock
        // screen (System UI), which Android counts as another app, and
        // a receiver that is not exported never gets it.  All three
        // notices are protected: only the system can send them.
        if (Build.VERSION.SDK_INT >= 33)
            context.registerReceiver(this, filter, Context.RECEIVER_EXPORTED);
        else
            context.registerReceiver(this, filter);
        // the service may have been away for a moment: bring the log
        // in line with what the screen shows now
        final long now = System.currentTimeMillis();
        if (inUse())
            open(now);
        else if (now - pref.getLong(OPEN, now) > STALE_MS)
            pref.edit().remove(OPEN).apply(); // left over from before a restart
        else
            close(now);
    }

    void release() {
        context.unregisterReceiver(this);
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        final long now = System.currentTimeMillis();
        final String action = intent.getAction();
        if (Intent.ACTION_USER_PRESENT.equals(action))
            open(now);
        else if (Intent.ACTION_SCREEN_OFF.equals(action))
            close(now);
        else if (inUse())
            open(now);
    }

    private boolean inUse() {
        final PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        final KeyguardManager guard =
            (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        if (power == null || guard == null)
            return false;
        final boolean on = Build.VERSION.SDK_INT >= 20 ? power.isInteractive() : power.isScreenOn();
        return on && !guard.isKeyguardLocked();
    }

    private void open(long now) {
        if (pref.getLong(OPEN, 0) == 0)
            pref.edit().putLong(OPEN, now).apply();
    }

    private void close(long now) {
        final long from = pref.getLong(OPEN, 0);
        if (from == 0)
            return;
        pref.edit().remove(OPEN)
            .putString(USES, SleepLogic.addUse(pref.getString(USES, ""), from, now)).apply();
    }

    /* Switched off by hand shortly before its time: the night ended
     * when the phone was taken in hand. */
    @Override public void alarmDropped(long at) {
        final long open = pref.getLong(OPEN, 0);
        alarmRang(open != 0 && open < at ? open : at);
    }

    @Override public void alarmRang(final long at) {
        final List<SleepLogic.Span> uses = SleepLogic.parseUses(pref.getString(USES, ""));
        final long open = pref.getLong(OPEN, 0);
        if (open != 0 && open < at)
            uses.add(new SleepLogic.Span(open, at)); // the phone is in hand right now
        // A night worked out from the locks makes sense for an alarm
        // that rings in the morning; later in the day only a press counts.
        final Calendar when = Calendar.getInstance();
        when.setTimeInMillis(at);
        final boolean byLock = !"0".equals(pref.getString(Settings.PREF_SLEEP_START, "1"))
            && when.get(Calendar.HOUR_OF_DAY) < 12;
        final SleepLogic.Night night = SleepLogic.night(
                byLock ? SleepLogic.BY_LOCK : SleepLogic.BY_BUTTON,
                pref.getLong(BED_AT, 0), uses, at, pref.getLong(LAST_END, 0));
        if (night == null) {
            Log.i(TAG, "No night to record before the alarm of " + new Date(at));
            pref.edit().putString(RESULT, "none|" + at).apply();
            return;
        }
        if (Build.VERSION.SDK_INT < 34 || !SleepWriter.hasAccess(context)) {
            Log.w(TAG, "No access to Health Connect");
            pref.edit().putString(RESULT, "access|" + at).apply();
            return;
        }
        Log.i(TAG, "Night " + new Date(night.start) + " - " + new Date(night.end)
                + ", awakenings: " + night.awake.size());
        SleepWriter.write(context, night, new SleepWriter.Done() {
                @Override public void done(String error) {
                    final SharedPreferences.Editor edit = pref.edit();
                    if (error == null)
                        edit.putLong(LAST_END, night.end).putString(RESULT,
                                "ok|" + night.start + "|" + night.end + "|" + night.awake.size());
                    else
                        edit.putString(RESULT, "error|" + at + "|" + error);
                    edit.apply();
                }
            });
    }
}
