// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import android.content.Context;
import android.preference.PreferenceManager;


public class Settings {
    public static final String PREF_LOCATION = "jtt_loc";
    public static final String PREF_BOUNDARY = "jtt_day_boundary";
    public static final String PREF_CHIME = "jtt_chime";
    public static final String PREF_CHIME_WHEN = "jtt_chime_when";
    public static final String PREF_CHIME_OUTPUT = "jtt_chime_output";
    public static final String PREF_CHIME_BUILTIN = "jtt_chime_builtin";
    public static final String PREF_CHIME_RINGTONE = "jtt_chime_ringtone";
    public static final String PREF_QUIET = "jtt_quiet";
    public static final String PREF_QUIET_FROM = "jtt_quiet_from";
    public static final String PREF_QUIET_TO = "jtt_quiet_to";

    /* wake-up alarm handed over to the system Clock app */
    public static final String PREF_ALARM = "jtt_alarm";
    public static final String PREF_ALARM_HOUR = "jtt_alarm_hour";
    public static final String PREF_ALARM_POINT = "jtt_alarm_point";
    public static final String PREF_ALARM_SOUND = "jtt_alarm_sound";
    public static final String PREF_ALARM_SOUNDS = "jtt_alarm_sounds";
    public static final String PREF_ALARM_RAMP = "jtt_alarm_ramp";
    public static final String PREF_ALARM_SOUND_ADD = "jtt_alarm_sound_add";
    public static final String PREF_ALARM_SOUND_REMOVE = "jtt_alarm_sound_remove";
    public static final String PREF_ALARM_OVERLAY = "jtt_alarm_overlay";
    public static final String PREF_ALARM_EVENT = "jtt_alarm_event";
    public static final String PREF_ALARMS = "jtt_alarms";
    public static final String PREF_ALARM_LIST = "jtt_alarm_list";
    public static final String PREF_ALARM_ADD = "jtt_alarm_add";
    public static final String PREF_SLEEP = "jtt_sleep";
    public static final String PREF_SLEEP_START = "jtt_sleep_start";
    public static final String PREF_SLEEP_BED = "jtt_sleep_bed";
    public static final String PREF_SLEEP_ACCESS = "jtt_sleep_access";
    public static final String PREF_SLEEP_LAST = "jtt_sleep_last";

    /* quiet bounds in minutes since midnight; legacy values were bare
     * hours ("23"), new ones are "HH:MM" - both parse transparently */
    public static int getQuietFromMinutes(android.content.SharedPreferences pref) {
        return parseTimePref(pref.getString(PREF_QUIET_FROM, "23:00"), 23 * 60);
    }

    public static int getQuietToMinutes(android.content.SharedPreferences pref) {
        return parseTimePref(pref.getString(PREF_QUIET_TO, "07:00"), 7 * 60);
    }

    public static int parseTimePref(String v, int fallback) {
        try {
            if (v.contains(":")) {
                final String[] p = v.split(":");
                return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
            }
            return Integer.parseInt(v) * 60; // legacy bare hour
        } catch (Exception e) {
            return fallback;
        }
    }
    public static final String PREF_LOCALE = "jtt_locale";
    public static final String PREF_HNAME = "jtt_hname";
    public static final String PREF_NOTIFY = "jtt_notify";
    /* package private */ static final String PREF_THEME = "jtt_theme";
    /* package private */ static final String PREF_WIDGET = "jtt_widget_theme";
    public static final String PREF_EMOJI_WIDGET = "jtt_emoji_widget";

    private static final int[] app_themes = {R.style.JTTTheme, R.style.DarkTheme, R.style.LightTheme};
    /* package private */ static int getAppTheme(final Context  context) {
        String theme = PreferenceManager
            .getDefaultSharedPreferences(context)
            .getString(PREF_THEME, context.getString(R.string.theme_default));
        try {
            return app_themes[Integer.parseInt(theme)];
        } catch (NumberFormatException e) {
            return app_themes[0];
        }
    }

    private static final int[] widget_themes = {R.style.JTTTheme, R.style.SolidDark, R.style.SolidLight};
    /* package private */ static int getWidgetTheme(final Context context) {
        String theme = PreferenceManager.getDefaultSharedPreferences(context)
            .getString(PREF_WIDGET, context.getString(R.string.theme_default));
        try {
            return widget_themes[Integer.parseInt(theme)];
        } catch (NumberFormatException e) {
            return widget_themes[0];
        }
    }
}
