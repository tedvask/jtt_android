// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import java.util.Calendar;
import java.util.Date;
import java.util.List;

import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;
import android.preference.PreferenceManager;
import android.text.format.DateFormat;
import android.util.Log;
import android.widget.Toast;

import com.aragaer.jtt.core.AlarmLogic;
import com.aragaer.jtt.core.SleepLogic;
import com.aragaer.jtt.resources.StringResources;

/* Notes when the phone is in use (unlock to lock) and writes sleep into
 * Health Connect.  A stretch the user marked with the sleep switch is
 * written when the switch goes off; a night nobody marked is worked
 * out from the uses once the morning alarm has rung. */
class SleepTracker extends BroadcastReceiver implements ClockAlarm.Rang {
    private static final String TAG = "JTT_SLEEP";

    /* how the latest record went: "ok|start|end|awakenings",
     * "none|alarm", "access|end" or "error|end|text" */
    static final String RESULT = "jtt_sleep_result";
    private static final String USES = "jtt_sleep_uses";
    private static final String OPEN = "jtt_sleep_use_open";
    /* end of the sleep written last */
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
        if (Build.VERSION.SDK_INT >= 21) // an alarm that rings turns the sleep switch off
            filter.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        // Exported on purpose: the unlock notice comes from the lock
        // screen (System UI), which Android counts as another app, and
        // a receiver that is not exported never gets it.  All these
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
        SleepSwitch.alarmsChanged(context); // an alarm may have rung meanwhile
        SleepSwitch.show(context);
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
        else if (Intent.ACTION_SCREEN_ON.equals(action)) {
            if (inUse())
                open(now);
        } else
            SleepSwitch.alarmsChanged(context);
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

    /* The uses known so far; one going on now runs up to the given moment. */
    static List<SleepLogic.Span> uses(SharedPreferences pref, long until) {
        final List<SleepLogic.Span> uses = SleepLogic.parseUses(pref.getString(USES, ""));
        final long open = pref.getLong(OPEN, 0);
        if (open != 0 && open < until)
            uses.add(new SleepLogic.Span(open, until));
        return uses;
    }

    /* the numbers of the advanced settings */
    static SleepLogic.Rules rules(SharedPreferences pref) {
        final long minute = 60 * 1000L;
        return new SleepLogic.Rules(
                Settings.number(pref, Settings.PREF_SLEEP_LONG_USE, 3) * minute,
                Settings.number(pref, Settings.PREF_SLEEP_GAP, 3) * 60 * minute,
                Settings.number(pref, Settings.PREF_SLEEP_MIN, 60) * minute);
    }

    static long upEarlyMs(SharedPreferences pref) {
        final long ms = Settings.number(pref, Settings.PREF_SLEEP_UP_EARLY, 0) * 60 * 60 * 1000L;
        return ms > 0 ? ms : AlarmLogic.UP_EARLY_MS;
    }

    /* Our alarm was switched off by hand shortly before its time: the
     * sleep ended when the phone was taken in hand. */
    @Override public void alarmDropped(long at) {
        if (SleepSwitch.isOn(pref)) {
            SleepSwitch.turnOff(context, at, false);
            return;
        }
        final long open = pref.getLong(OPEN, 0);
        alarmRang(open != 0 && open < at ? open : at);
    }

    @Override public void alarmRang(final long at) {
        if (SleepSwitch.isOn(pref)) {
            SleepSwitch.turnOff(context, at, true);
            return;
        }
        final long lastEnd = pref.getLong(LAST_END, 0);
        if (at <= lastEnd)
            return; // the switch has recorded the sleep up to this alarm
        // A night worked out from the uses makes sense for an alarm
        // that rings in the morning; later in the day only the switch counts.
        final Calendar when = Calendar.getInstance();
        when.setTimeInMillis(at);
        if (!pref.getBoolean(Settings.PREF_SLEEP_AUTO, true) || when.get(Calendar.HOUR_OF_DAY) >= 12)
            return;
        final SleepLogic.Night night = SleepLogic.night(uses(pref, at), at, lastEnd, rules(pref));
        if (night == null) {
            Log.i(TAG, "No night to record before the alarm of " + new Date(at));
            if (lastEnd < at - SleepLogic.WINDOW_MS) // else that record stays the latest news
                pref.edit().putString(RESULT, "none|" + at).apply();
            return;
        }
        store(context, night, false);
    }

    /* Writes the sleep and notes how it went; say: tell the user too. */
    static void store(final Context context, final SleepLogic.Night night, final boolean say) {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
        if (Build.VERSION.SDK_INT < 34 || !SleepWriter.hasAccess(context)) {
            Log.w(TAG, "No access to Health Connect");
            pref.edit().putString(RESULT, "access|" + night.end).apply();
            if (say)
                say(context, context.getString(R.string.sleep_no_access));
            return;
        }
        Log.i(TAG, "Sleep " + new Date(night.start) + " - " + new Date(night.end)
                + ", awakenings: " + night.awake.size());
        // at once, not when the store answers: an alarm of the same
        // moment must find this sleep recorded
        pref.edit().putLong(LAST_END, night.end).apply();
        SleepWriter.write(context, night, new SleepWriter.Done() {
                @Override public void done(String error) {
                    pref.edit().putString(RESULT, error == null
                            ? "ok|" + night.start + "|" + night.end + "|" + night.awake.size()
                            : "error|" + night.end + "|" + error).apply();
                    if (!say)
                        return;
                    StringResources.setLocaleToContext(context);
                    final java.text.DateFormat time = DateFormat.getTimeFormat(context);
                    say(context, error != null ? context.getString(R.string.sleep_refused)
                            : context.getString(R.string.sleep_saved,
                                time.format(new Date(night.start)), time.format(new Date(night.end))));
                }
            });
    }

    static void say(Context context, String text) {
        Toast.makeText(context.getApplicationContext(), text, Toast.LENGTH_LONG).show();
    }
}
