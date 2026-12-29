// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import java.util.List;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.util.Log;

/* Clock raises the volume gradually only for its built-in sounds; an
 * alarm that plays from Spotify starts at full volume.  So when the
 * sound of our alarm starts, the alarm volume goes to the minimum and
 * comes back to the user's level step by step. */
class AlarmVolumeRamp {
    private static final String TAG = "JTT_ALARM";

    /* user's alarm volume to put back, kept in case the service dies mid-ramp */
    private static final String RESTORE = "jtt_alarm_restore_volume";
    /* ours is what sounds from a little before the alarm's moment to
     * half an hour after it: that takes in the snoozes */
    private static final long OURS_BEFORE_MS = 3 * 60 * 1000L;
    private static final long OURS_AFTER_MS = 30 * 60 * 1000L;

    private final Context context;
    private final SharedPreferences pref;
    private final AudioManager audio;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Object callback; // AudioManager.AudioPlaybackCallback, API 26
    private boolean sounding;
    private int goal = -1, level;
    private long stepMs;

    AlarmVolumeRamp(Context ctx) {
        context = ctx;
        pref = PreferenceManager.getDefaultSharedPreferences(ctx);
        audio = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        restoreLeftover();
        if (Build.VERSION.SDK_INT < 26 || audio == null)
            return;
        final AudioManager.AudioPlaybackCallback cb = new AudioManager.AudioPlaybackCallback() {
                @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) {
                    boolean alarm = false;
                    for (AudioPlaybackConfiguration config : configs)
                        if (config.getAudioAttributes().getUsage() == AudioAttributes.USAGE_ALARM)
                            alarm = true;
                    onAlarmSound(alarm);
                }
            };
        audio.registerAudioPlaybackCallback(cb, handler);
        callback = cb;
    }

    void release() {
        if (Build.VERSION.SDK_INT >= 26 && callback != null)
            audio.unregisterAudioPlaybackCallback((AudioManager.AudioPlaybackCallback) callback);
        finish(true);
    }

    private void restoreLeftover() {
        final int leftover = pref.getInt(RESTORE, -1);
        if (leftover >= 0 && audio != null) {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, leftover, 0);
            pref.edit().remove(RESTORE).apply();
        }
    }

    /* Alarm volume to the minimum, the user's level remembered.
     * false: the rise is switched off or there is nowhere to rise from. */
    private boolean drop() {
        final int seconds = parse(pref.getString(Settings.PREF_ALARM_RAMP, "60"));
        if (seconds <= 0 || !pref.getBoolean(Settings.PREF_ALARM, false))
            return false;
        final int user = audio.getStreamVolume(AudioManager.STREAM_ALARM);
        final int min = Build.VERSION.SDK_INT >= 28
            ? audio.getStreamMinVolume(AudioManager.STREAM_ALARM) : 1;
        if (user <= min)
            return false;
        goal = user;
        level = min;
        stepMs = seconds * 1000L / (user - min);
        pref.edit().putInt(RESTORE, user).apply();
        audio.setStreamVolume(AudioManager.STREAM_ALARM, min, 0);
        return true;
    }

    private void onAlarmSound(boolean alarm) {
        if (alarm == sounding)
            return;
        sounding = alarm;
        if (!alarm) {
            finish(true); // dismissed or snoozed: put the volume back at once
            return;
        }
        final long ringAt = pref.getLong(ClockAlarm.RING_AT, 0), now = System.currentTimeMillis();
        if (now < ringAt - OURS_BEFORE_MS || now > ringAt + OURS_AFTER_MS || !drop())
            return; // not our alarm, or no rise wanted
        handler.removeCallbacks(step);
        handler.postDelayed(step, stepMs);
        Log.i(TAG, "Alarm sounds: volume from " + level + " to " + goal + ", a step every "
                + stepMs / 1000 + " s");
    }

    private final Runnable step = new Runnable() {
            @Override public void run() {
                if (goal < 0)
                    return;
                // The user took the volume in hand: stop raising it.  The
                // level from before the alarm still comes back once the
                // alarm stops, so tomorrow's is not quieter for it.
                if (audio.getStreamVolume(AudioManager.STREAM_ALARM) != level)
                    return;
                level++;
                audio.setStreamVolume(AudioManager.STREAM_ALARM, level, 0);
                if (level >= goal)
                    finish(false);
                else
                    handler.postDelayed(this, stepMs);
            }
        };

    private void finish(boolean restore) {
        handler.removeCallbacks(step);
        if (goal < 0)
            return;
        if (restore)
            audio.setStreamVolume(AudioManager.STREAM_ALARM, goal, 0);
        goal = -1;
        pref.edit().remove(RESTORE).apply();
    }

    private static int parse(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
