// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.provider.AlarmClock;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.aragaer.jtt.astronomy.MorningSun;
import com.aragaer.jtt.core.AlarmLogic;
import com.aragaer.jtt.core.Hour;
import com.aragaer.jtt.core.IntervalProvider;
import com.aragaer.jtt.mechanics.AndroidTicker;
import com.aragaer.jtt.resources.RuntimeResources;
import com.aragaer.jtt.resources.StringResources;


/* Keeps one alarm in the system Clock app at the next occurrence of
 * the chosen point of the chosen hour.  Clock takes "create an alarm at
 * HH:MM with this label and sound" and "dismiss the alarm with this
 * label"; a one-time alarm made this way leaves Clock by itself after
 * it rings.  So each day a new one is handed over. */
public class ClockAlarm extends BroadcastReceiver {
    private static final String TAG = "JTT_ALARM";
    static final String CLOCK_PACKAGE = "com.google.android.deskclock";

    /* what is in Clock now: its moment, its label, and all that defines it */
    static final String SENT_AT = "jtt_alarm_sent_at";
    private static final String SENT_LABEL = "jtt_alarm_sent_label";
    private static final String SENT_KEY = "jtt_alarm_sent_key";
    /* the last handover did not show up in the system's alarm list */
    static final String FAILED = "jtt_alarm_failed";
    /* moment of the latest alarm handed over, kept after it rings */
    static final String RING_AT = "jtt_alarm_ring_at";
    /* ours was seen as the system's next alarm */
    private static final String SEEN = "jtt_alarm_seen";
    /* the alarm of this moment is done with: it rang or the user
     * switched it off; the next one comes after it */
    private static final String DONE_AT = "jtt_alarm_done_at";

    private static final long IMMINENT_MS = 2 * 60 * 1000L;
    /* Clock needs a moment to act on a request */
    private static final long SETTLE_MS = 6 * 1000L;
    /* A new alarm after a dismissal waits longer than the ten seconds
     * during which Android still treats the app as just seen, so that
     * it goes out the same way as the daily one. */
    private static final long RESEND_MS = 12 * 1000L;
    private static final int NOTIFICATION_ID = 3;
    private static final String CHANNEL_ID = "jtt_alarm_channel";

    private final Context context;
    private final SharedPreferences pref;
    private final IntervalProvider provider;
    private final Handler handler = new Handler(Looper.getMainLooper());

    /* told once an alarm of ours has rung, or once the user has
     * switched it off shortly before its time */
    interface Rang {
        void alarmRang(long at);
        void alarmDropped(long at);
    }
    private Rang rang;

    void setRang(Rang listener) {
        rang = listener;
    }

    ClockAlarm(Context ctx, IntervalProvider intervalProvider) {
        context = ctx;
        provider = intervalProvider;
        pref = PreferenceManager.getDefaultSharedPreferences(ctx);
        final IntentFilter filter = new IntentFilter(AndroidTicker.ACTION_JTT_TICK);
        if (Build.VERSION.SDK_INT >= 21)
            filter.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        if (Build.VERSION.SDK_INT >= 33)
            context.registerReceiver(this, filter, Context.RECEIVER_NOT_EXPORTED);
        else
            context.registerReceiver(this, filter);
    }

    void release() {
        context.unregisterReceiver(this);
        handler.removeCallbacksAndMessages(null);
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        if (AndroidTicker.ACTION_JTT_TICK.equals(intent.getAction()))
            sync();
        else
            alarmsChanged(true);
    }

    /* Look at the system's alarms.  Ours gone well before its time:
     * the user switched it off in Clock.  That is acted upon only when
     * the system itself says its alarms changed - on a plain look, say
     * right after a restart, Clock may not have put its alarms back yet. */
    private void alarmsChanged(boolean act) {
        final long sentAt = pref.getLong(SENT_AT, 0), now = System.currentTimeMillis();
        if (Build.VERSION.SDK_INT < 21 || sentAt == 0)
            return;
        final AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        final AlarmManager.AlarmClockInfo next = am == null ? null : am.getNextAlarmClock();
        final int state = AlarmLogic.watch(sentAt, next == null ? 0 : next.getTriggerTime());
        if (state != AlarmLogic.NEXT_GONE) {
            pref.edit().putBoolean(SEEN, state == AlarmLogic.NEXT_OURS).apply();
            return;
        }
        if (!act || !pref.getBoolean(SEEN, false) || now >= sentAt - 60 * 1000L)
            return; // it is ringing, or it was never seen there
        Log.i(TAG, "Switched off in Clock by hand: the alarm of " + new Date(sentAt));
        if (!AlarmLogic.upEarly(now, sentAt, SleepTracker.upEarlyMs(pref))) {
            // long before its time: wait for that time as if it rang
            pref.edit().remove(SEEN).remove(RING_AT).apply();
            return;
        }
        pref.edit().remove(SEEN).remove(RING_AT).putLong(DONE_AT, sentAt).apply();
        forget();
        if (rang != null)
            try {
                rang.alarmDropped(now);
            } catch (RuntimeException e) {
                Log.w(TAG, "The sleep record failed", e);
            }
    }

    static boolean isAlarmSetting(String key) {
        return Settings.PREF_ALARM.equals(key) || Settings.PREF_ALARMS.equals(key)
            || Settings.PREF_ALARM_EVENT.equals(key)
            || Settings.PREF_ALARM_HOUR.equals(key)
            || Settings.PREF_ALARM_POINT.equals(key) || Settings.PREF_ALARM_SOUND.equals(key);
    }

    private final Runnable syncLater = new Runnable() {
            @Override public void run() {
                sync();
            }
        };

    /* Bring Clock in line with the settings.  Cheap enough for every tick. */
    void sync() {
        handler.removeCallbacks(syncLater);
        final long now = System.currentTimeMillis();
        long sentAt = pref.getLong(SENT_AT, 0);
        if (sentAt != 0 && sentAt - now < IMMINENT_MS) {
            if (sentAt > now)
                return; // about to ring: leave it alone
            forget(); // it has rung, Clock has dropped it
            pref.edit().putLong(DONE_AT, sentAt).apply();
            if (rang != null)
                try {
                    rang.alarmRang(sentAt);
                } catch (RuntimeException e) {
                    Log.w(TAG, "The sleep record failed", e); // the next alarm matters more
                }
            sentAt = 0;
        }
        if (!hasClock(context))
            return;
        if (!pref.getBoolean(Settings.PREF_ALARM, false)) {
            if (sentAt != 0) {
                dismiss(pref.getString(SENT_LABEL, ""));
                forget();
            }
            return;
        }
        final Next next = next(pref, provider, now);
        final long target = next == null ? 0 : next.at;
        if (target == 0) { // no alarms, or the sun does not get that deep these days
            if (sentAt != 0) {
                dismiss(pref.getString(SENT_LABEL, ""));
                forget();
            }
            return;
        }
        final String label = label(context, next.spec);
        final String ringtone = AlarmLogic.clockRingtone(pref.getString(Settings.PREF_ALARM_SOUND, ""));
        final String key = target + "|" + label + "|" + ringtone;
        if (sentAt != 0) {
            if (key.equals(pref.getString(SENT_KEY, ""))) {
                alarmsChanged(false);
                return; // already there
            }
            // settings changed: take the old one out first, hand over
            // the new one once Clock has dealt with that
            dismiss(pref.getString(SENT_LABEL, ""));
            forget();
            handler.postDelayed(syncLater, RESEND_MS);
            return;
        }
        if (!AlarmLogic.timeToSend(now, target))
            return;
        set(target, label, ringtone);
        pref.edit().putLong(SENT_AT, target).putString(SENT_LABEL, label)
            .putString(SENT_KEY, key).putLong(RING_AT, target).apply();
        handler.postDelayed(new Runnable() {
                @Override public void run() {
                    verify(target);
                }
            }, SETTLE_MS);
    }

    private void forget() {
        pref.edit().remove(SENT_AT).remove(SENT_LABEL).remove(SENT_KEY).remove(SEEN).apply();
    }

    /* The user's alarms.  Settings from before there was a list give
     * one alarm for every day. */
    static List<AlarmLogic.Spec> specs(SharedPreferences pref) {
        final String text = pref.getString(Settings.PREF_ALARMS, null);
        if (text != null)
            return AlarmLogic.parseSpecs(text);
        String event = pref.getString(Settings.PREF_ALARM_EVENT, AlarmLogic.Spec.HOUR);
        if (MorningSun.depression(event) < 0)
            event = AlarmLogic.Spec.HOUR;
        final List<AlarmLogic.Spec> one = new ArrayList<>();
        one.add(new AlarmLogic.Spec(AlarmLogic.Spec.EVERY_DAY, event,
                    parse(pref.getString(Settings.PREF_ALARM_HOUR, "6"), 6) % Hour.Glyphs.length,
                    parse(pref.getString(Settings.PREF_ALARM_POINT, "1"), AlarmLogic.AT_CENTRE)
                        == AlarmLogic.AT_START ? AlarmLogic.AT_START : AlarmLogic.AT_CENTRE));
        return one;
    }

    /* When this alarm is due next on one of its days, to the minute;
     * 0 if its moment does not come in the next days. */
    static long nextFor(AlarmLogic.Spec spec, SharedPreferences pref,
                        final IntervalProvider provider, long now) {
        float lat = 0, lon = 0;
        final String[] ll = pref.getString(Settings.PREF_LOCATION, "").split(":");
        if (ll.length == 2)
            try {
                lat = Float.parseFloat(ll[0]);
                lon = Float.parseFloat(ll[1]);
            } catch (NumberFormatException e) {
                // as on the main screen: no location, zero coordinates
            }
        final float latitude = lat, longitude = lon;
        // not the one that has just rung or was switched off by hand
        final long from = Math.max(now, pref.getLong(DONE_AT, 0) + 60 * 1000L);
        return AlarmLogic.nextOnDays(new AlarmLogic.Moments() {
                @Override public long next(AlarmLogic.Spec s, long after) {
                    final double depression = MorningSun.depression(s.event);
                    if (depression >= 0)
                        return MorningSun.next(latitude, longitude, depression, after);
                    return AlarmLogic.nextOccurrence(provider, after,
                            AlarmLogic.targetTick(s.hour, s.point));
                }
            }, spec, from, TimeZone.getDefault());
    }

    static class Next {
        final long at;
        final AlarmLogic.Spec spec;
        Next(long at, AlarmLogic.Spec spec) {
            this.at = at;
            this.spec = spec;
        }
    }

    /* The nearest of the user's alarms; null if none is due. */
    static Next next(SharedPreferences pref, IntervalProvider provider, long now) {
        Next best = null;
        for (AlarmLogic.Spec spec : specs(pref)) {
            final long at = nextFor(spec, pref, provider, now);
            if (at != 0 && (best == null || at < best.at))
                best = new Next(at, spec);
        }
        return best;
    }

    /* The alarm's name, in Clock and in the settings: its moment, and
     * how long before or after it. */
    static String label(Context context, AlarmLogic.Spec spec) {
        StringResources.setLocaleToContext(context);
        final String moment = moment(context, spec);
        if (spec.offset == 0)
            return moment;
        return context.getString(spec.offset < 0 ? R.string.alarm_label_before
                : R.string.alarm_label_after, Math.abs(spec.offset), moment);
    }

    private static String moment(Context context, AlarmLogic.Spec spec) {
        if (MorningSun.depression(spec.event) >= 0) {
            final String[] values = context.getResources().getStringArray(R.array.alarm_event_values);
            final String[] names = context.getResources().getStringArray(R.array.alarm_event_names);
            for (int i = 0; i < values.length; i++)
                if (values[i].equals(spec.event))
                    return names[i];
        }
        return Hour.Glyphs[spec.hour] + " "
            + RuntimeResources.get(context).getStringResources().getHrOf(spec.hour) + " \u00b7 "
            + context.getString(spec.point == AlarmLogic.AT_START
                    ? R.string.alarm_boundary_short : R.string.bell_short);
    }

    /* All of this is built on what Google's Clock does with such
     * requests; another clock app is not asked. */
    static boolean hasClock(Context context) {
        return context.getPackageManager().getLaunchIntentForPackage(CLOCK_PACKAGE) != null;
    }

    private Intent toClock(String action) {
        return new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .setPackage(CLOCK_PACKAGE);
    }

    private void set(long target, String label, String ringtone) {
        final Calendar at = Calendar.getInstance();
        at.setTimeInMillis(target);
        final Intent intent = toClock(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, at.get(Calendar.HOUR_OF_DAY))
            .putExtra(AlarmClock.EXTRA_MINUTES, at.get(Calendar.MINUTE))
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true);
        if (ringtone != null)
            intent.putExtra(AlarmClock.EXTRA_RINGTONE, ringtone);
        start(intent);
        Log.i(TAG, "Handed over to Clock: " + label + " at " + at.getTime());
    }

    private void dismiss(String label) {
        if (Build.VERSION.SDK_INT < 23 || label.isEmpty())
            return;
        start(toClock(AlarmClock.ACTION_DISMISS_ALARM)
                .putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_LABEL)
                .putExtra(AlarmClock.EXTRA_MESSAGE, label));
        Log.i(TAG, "Asked Clock to drop: " + label);
        // Clock answers this request by opening its alarm list on top
        // of everything.  If the user was changing our settings, put
        // our screen back in front.
        if (JTTMainActivity.inFront) {
            handler.postDelayed(comeBack, 1200);
            handler.postDelayed(comeBack, 3000);
        }
    }

    private final Runnable comeBack = new Runnable() {
            @Override public void run() {
                if (JTTMainActivity.inFront)
                    return;
                try {
                    context.startActivity(new Intent(context, JTTMainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) {
                    Log.w(TAG, "Could not come back in front of Clock", e);
                }
            }
        };

    private void start(Intent intent) {
        try {
            context.startActivity(intent);
        } catch (RuntimeException e) {
            Log.w(TAG, "Clock did not take the request", e);
        }
    }

    /* Android drops a request sent from the background without telling
     * the sender, so look whether the alarm showed up.  An earlier alarm
     * of the user's own hides ours; then there is nothing to tell. */
    private void verify(long target) {
        if (Build.VERSION.SDK_INT < 21 || pref.getLong(SENT_AT, 0) != target)
            return;
        final AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        final AlarmManager.AlarmClockInfo next = am == null ? null : am.getNextAlarmClock();
        final boolean there = next != null && next.getTriggerTime() <= target + 60 * 1000L;
        if (there) {
            pref.edit().putBoolean(FAILED, false).putBoolean(SEEN, AlarmLogic.watch(target,
                        next.getTriggerTime()) == AlarmLogic.NEXT_OURS).apply();
            tellFailure(false);
        } else {
            Log.w(TAG, "The alarm did not show up in Clock");
            tellFailure(true);
            pref.edit().remove(SENT_AT).remove(SENT_LABEL).remove(SENT_KEY)
                .putBoolean(FAILED, true).apply();
        }
    }

    /* A missed handover means no alarm tomorrow: say so.  Opening the
     * app is enough, a request from a visible app always goes through. */
    private void tellFailure(boolean failed) {
        final NotificationManager nm =
            (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null)
            return;
        if (!failed) {
            nm.cancel(NOTIFICATION_ID);
            return;
        }
        StringResources.setLocaleToContext(context);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                        context.getString(R.string.alarm_category),
                        NotificationManager.IMPORTANCE_HIGH));
        nm.notify(NOTIFICATION_ID, new NotificationCompat.Builder(context)
                .setSmallIcon(R.drawable.notification_icon)
                .setContentTitle(context.getString(R.string.alarm_failed_title))
                .setContentText(context.getString(R.string.alarm_failed_text))
                .setStyle(new NotificationCompat.BigTextStyle()
                    .bigText(context.getString(R.string.alarm_failed_text)))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(PendingIntent.getActivity(context, 0,
                        new Intent(context, JTTMainActivity.class),
                        Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0))
                .setChannelId(CHANNEL_ID)
                .build());
    }

    private static int parse(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
