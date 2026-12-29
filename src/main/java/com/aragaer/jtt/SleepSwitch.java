// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import java.util.Date;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.preference.PreferenceManager;
import android.text.format.DateFormat;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.aragaer.jtt.core.SleepLogic;
import com.aragaer.jtt.resources.StringResources;

/* The sleep switch: on when the user lies down, off when they get up.
 * It is turned by the Quick Settings tile, the row in the settings, the
 * shortcut of the app icon and the notification shown while it is on;
 * an alarm that rings turns it off.  What lay between on and off goes
 * to Health Connect as one stretch of sleep - a night or a nap alike. */
final class SleepSwitch {
    private static final String TAG = "JTT_SLEEP";

    /* since when the switch is on; absent: it is off */
    private static final String ON_AT = "jtt_sleep_on_at";
    /* the tile is in Quick Settings: noted by the tile itself */
    static final String TILE_ADDED = "jtt_sleep_tile_added";
    /* the system's next alarm, as seen while the switch is on */
    private static final String NEXT_ALARM = "jtt_sleep_next_alarm";

    static final String ACTION_UP = "com.aragaer.jtt.action.SLEEP_UP";
    static final String ACTION_DISCARD = "com.aragaer.jtt.action.SLEEP_DISCARD";
    private static final int NOTIFICATION_ID = 4;
    private static final String CHANNEL_ID = "jtt_sleep_channel";

    private SleepSwitch() { }

    static long since(SharedPreferences pref) {
        return pref.getLong(ON_AT, 0);
    }

    static boolean isOn(SharedPreferences pref) {
        return since(pref) != 0;
    }

    /* say: tell with a passing note that it went on - for a caller that
     * shows nothing itself */
    static void toggle(Context context, boolean say) {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
        if (isOn(pref))
            turnOff(context, System.currentTimeMillis(), false);
        else
            turnOn(context, say);
    }

    private static void turnOn(Context context, boolean say) {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
        StringResources.setLocaleToContext(context);
        if (!pref.getBoolean(Settings.PREF_SLEEP, false)) {
            SleepTracker.say(context, context.getString(R.string.sleep_off));
            return;
        }
        if (Build.VERSION.SDK_INT < 34) { // no Health Connect to write to
            SleepTracker.say(context, context.getString(R.string.sleep_access_old));
            return;
        }
        final long now = System.currentTimeMillis();
        pref.edit().putLong(ON_AT, now).putLong(NEXT_ALARM, nextAlarm(context)).apply();
        Log.i(TAG, "Sleep switch on at " + new Date(now));
        show(context);
        if (say)
            SleepTracker.say(context, context.getString(R.string.sleep_on_title, time(context, now)));
    }

    /* at: the moment of the tap, or of the alarm that rang */
    static void turnOff(Context context, long at, boolean byAlarm) {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
        final long on = since(pref);
        if (on == 0)
            return;
        pref.edit().remove(ON_AT).remove(NEXT_ALARM).apply();
        Log.i(TAG, "Sleep switch off at " + new Date(at) + (byAlarm ? ", by an alarm" : ", by hand"));
        show(context);
        final SleepLogic.Night night =
            SleepLogic.session(on, at, byAlarm, SleepTracker.uses(pref, at));
        if (night != null) {
            SleepTracker.store(context, night, !byAlarm);
        } else if (!byAlarm) {
            StringResources.setLocaleToContext(context);
            SleepTracker.say(context, context.getString(R.string.sleep_short));
        }
    }

    /* off, and nothing written */
    static void discard(Context context) {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
        if (!isOn(pref))
            return;
        pref.edit().remove(ON_AT).remove(NEXT_ALARM).apply();
        Log.i(TAG, "Sleep switch off, discarded");
        show(context);
        StringResources.setLocaleToContext(context);
        SleepTracker.say(context, context.getString(R.string.sleep_discarded));
    }

    /* The system's alarms changed, or the service has just started.  An
     * alarm whose time came while the switch was on has rung: whoever
     * set it, it ends the sleep. */
    static void alarmsChanged(Context context) {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(context);
        if (!isOn(pref))
            return;
        final long due = pref.getLong(NEXT_ALARM, 0);
        if (due != 0 && due <= System.currentTimeMillis())
            turnOff(context, due, true);
        else
            pref.edit().putLong(NEXT_ALARM, nextAlarm(context)).apply();
    }

    private static long nextAlarm(Context context) {
        if (Build.VERSION.SDK_INT < 21)
            return 0;
        final AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        final AlarmManager.AlarmClockInfo next = am == null ? null : am.getNextAlarmClock();
        return next == null ? 0 : next.getTriggerTime();
    }

    static String time(Context context, long at) {
        return DateFormat.getTimeFormat(context).format(new Date(at));
    }

    /* Bring the notification in line with the switch; it stays for as
     * long as the switch is on, so that it is not left on by mistake.
     * The tile needs no telling: the system asks it for its state each
     * time it comes into view. */
    static void show(Context context) {
        final NotificationManager nm =
            (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null)
            return;
        final long on = since(PreferenceManager.getDefaultSharedPreferences(context));
        if (on == 0 || Build.VERSION.SDK_INT < 24) {
            nm.cancel(NOTIFICATION_ID);
            return;
        }
        StringResources.setLocaleToContext(context);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                        context.getString(R.string.sleep_category),
                        NotificationManager.IMPORTANCE_LOW));
        nm.notify(NOTIFICATION_ID, new NotificationCompat.Builder(context)
                .setSmallIcon(R.drawable.ic_tile_sleep)
                .setContentTitle(context.getString(R.string.sleep_on_title, time(context, on)))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(PendingIntent.getActivity(context, 0,
                        new Intent(context, JTTMainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .addAction(0, context.getString(R.string.sleep_up), action(context, ACTION_UP))
                .addAction(0, context.getString(R.string.sleep_discard),
                        action(context, ACTION_DISCARD))
                .setChannelId(CHANNEL_ID)
                .build());
    }

    private static PendingIntent action(Context context, String action) {
        return PendingIntent.getBroadcast(context, 0,
                new Intent(context, SleepSwitchReceiver.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }
}
