// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.*;

import com.aragaer.jtt.android.fragments.LocationFragment;
import com.aragaer.jtt.android.fragments.SleepAdvancedFragment;
import com.aragaer.jtt.astronomy.AstronomyModule;
import com.aragaer.jtt.astronomy.MorningSun;
import com.aragaer.jtt.core.AlarmLogic;
import com.aragaer.jtt.core.AlarmSounds;
import com.aragaer.jtt.core.Hour;
import com.aragaer.jtt.core.IntervalProvider;
import com.aragaer.jtt.mechanics.MechanicsModule;
import com.aragaer.jtt.resources.RuntimeResources;
import com.aragaer.jtt.resources.StringResources;

import android.app.ActionBar;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.DateUtils;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.*;
import android.preference.Preference.OnPreferenceChangeListener;
import android.view.Menu;
import android.view.MenuInflater;
import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;


public class SettingsFragment extends PreferenceFragment implements OnPreferenceChangeListener,
        SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String[] prefcodes = {Settings.PREF_LOCATION, Settings.PREF_NOTIFY,
            Settings.PREF_LOCALE, Settings.PREF_HNAME,
            Settings.PREF_THEME, Settings.PREF_WIDGET,
            Settings.PREF_EMOJI_WIDGET, Settings.PREF_BOUNDARY,
            Settings.PREF_CHIME_WHEN, Settings.PREF_CHIME_OUTPUT,
            Settings.PREF_QUIET_FROM, Settings.PREF_QUIET_TO,
            Settings.PREF_ALARM_SOUND, Settings.PREF_ALARM_RAMP};

    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference instanceof ListPreference) {
            final ListPreference lp = (ListPreference) preference;
            lp.setSummary(lp.getEntries()[lp.findIndexOfValue((String) newValue)]);
        } else if (preference.getKey().equals(Settings.PREF_LOCATION)) {
            findPreference(Settings.PREF_LOCATION).setSummary((String) newValue);
        }
        return true;
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StringResources.setLocaleToContext(getActivity());
        Settings.carryOver(PreferenceManager.getDefaultSharedPreferences(getActivity()));
        addPreferencesFromResource(R.xml.preferences);
        ListPreference pref_locale = (ListPreference) findPreference(Settings.PREF_LOCALE);

        final CharSequence[] llist = pref_locale.getEntryValues();
        final CharSequence[] lnames = new CharSequence[llist.length];
        lnames[0] = getString(R.string.locale_default);
        for (int i = 1; i < llist.length; i++) {
            final Locale l = new Locale(llist[i].toString());
            final String name = l.getDisplayLanguage(l);
            lnames[i] = name.substring(0, 1).toUpperCase(l) + name.substring(1);
        }
        pref_locale.setEntries(lnames);

        // Rows that ask for something - a permission, adding the tile -
        // are on the screen only while there is something to ask for.
        alarmGroup = (PreferenceGroup) findPreference("jtt_alarm_category");
        sleepGroup = (PreferenceGroup) findPreference("jtt_sleep_category");
        keepOrder(alarmGroup);
        keepOrder(sleepGroup);
        overlayRow = findPreference(Settings.PREF_ALARM_OVERLAY);
        accessRow = findPreference(Settings.PREF_SLEEP_ACCESS);
        tileRow = findPreference(Settings.PREF_SLEEP_TILE);

        alarmAdd = findPreference(Settings.PREF_ALARM_ADD);
        alarmList = (PreferenceCategory) findPreference(Settings.PREF_ALARM_LIST);
        fillAlarmSounds();

        for (String code : prefcodes) {
            final Preference pref = findPreference(code);
            pref.setOnPreferenceChangeListener(this);
            if (pref instanceof ListPreference)
                pref.setSummary(((ListPreference) pref).getEntry());
        }

        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(getActivity());
        if (pref.contains(Settings.PREF_LOCATION)) {
            Preference pref_location = findPreference(Settings.PREF_LOCATION);
            pref_location.setSummary(pref.getString(Settings.PREF_LOCATION, ""));
        }

        // FIXME: notification must be shown for application to work properly
        CheckBoxPreference notify = (CheckBoxPreference) findPreference(Settings.PREF_NOTIFY);
        notify.setEnabled(false);
        notify.setChecked(true);

        setHasOptionsMenu(true);
    }

    @Override public void onResume() {
        super.onResume();
        PreferenceManager.getDefaultSharedPreferences(getActivity())
            .registerOnSharedPreferenceChangeListener(this);
        fillAlarmSounds();
        fillAlarms();
        showAlarmState();
        showSleepState();
    }

    @Override public void onPause() {
        PreferenceManager.getDefaultSharedPreferences(getActivity())
            .unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    public void onSharedPreferenceChanged(SharedPreferences pref, String key) {
        if (key == null || getActivity() == null)
            return;
        if (key.startsWith("jtt_sleep")) {
            showSleepState();
            return;
        }
        if (!key.startsWith("jtt_alarm"))
            return;
        if (Settings.PREF_ALARM_SOUNDS.equals(key) || Settings.PREF_ALARM_SOUND.equals(key)
                || Settings.PREF_ALARM.equals(key))
            fillAlarmSounds();
        if (Settings.PREF_ALARMS.equals(key) || Settings.PREF_ALARM.equals(key))
            fillAlarms();
        showAlarmState();
    }

    /* the user's list of sounds, with Clock's own sound first */
    private void fillAlarmSounds() {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(getActivity());
        final List<AlarmSounds.Sound> sounds =
            AlarmSounds.parse(pref.getString(Settings.PREF_ALARM_SOUNDS, ""));
        final CharSequence[] names = new CharSequence[sounds.size() + 1];
        final CharSequence[] values = new CharSequence[sounds.size() + 1];
        names[0] = getString(R.string.alarm_sound_default);
        values[0] = "";
        for (int i = 0; i < sounds.size(); i++) {
            names[i + 1] = sounds.get(i).name;
            values[i + 1] = sounds.get(i).address;
        }
        final ListPreference sound = (ListPreference) findPreference(Settings.PREF_ALARM_SOUND);
        sound.setEntries(names);
        sound.setEntryValues(values);
        String current = pref.getString(Settings.PREF_ALARM_SOUND, "");
        if (sound.findIndexOfValue(current) < 0)
            current = ""; // the chosen sound was removed from the list
        if (!current.equals(sound.getValue()))
            sound.setValue(current);
        sound.setSummary(sound.getEntry());
        findPreference(Settings.PREF_ALARM_SOUND_REMOVE).setEnabled(
                !sounds.isEmpty() && pref.getBoolean(Settings.PREF_ALARM, false));
    }

    private PreferenceGroup alarmGroup, sleepGroup;
    private Preference overlayRow, accessRow, tileRow;

    /* so that a row taken out comes back to its own place */
    private static void keepOrder(PreferenceGroup group) {
        for (int i = 0; i < group.getPreferenceCount(); i++)
            group.getPreference(i).setOrder(i);
    }

    private static void showRow(PreferenceGroup group, Preference row, boolean show) {
        final boolean there = group.findPreference(row.getKey()) != null;
        if (show && !there)
            group.addPreference(row);
        else if (!show && there)
            group.removePreference(row);
    }

    private IntervalProvider intervalProvider;
    private Preference alarmAdd;
    private PreferenceCategory alarmList;

    private IntervalProvider provider() {
        if (intervalProvider == null)
            intervalProvider = DaggerServiceComponent.builder()
                .astronomyModule(new AstronomyModule(getActivity()))
                .mechanicsModule(new MechanicsModule(getActivity()))
                .build().provideIntervalProvider();
        return intervalProvider;
    }

    /* the nearest alarm and whether Clock has it */
    private void showAlarmState() {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(getActivity());
        final Preference alarm = findPreference(Settings.PREF_ALARM);
        final boolean on = pref.getBoolean(Settings.PREF_ALARM, false);
        final boolean clock = ClockAlarm.hasClock(getActivity());
        alarm.setEnabled(clock || on); // without Google's Clock it can only be switched off
        if (!clock) {
            alarm.setSummary(R.string.alarm_clock_missing);
        } else if (!on) {
            alarm.setSummary(R.string.alarm_ex);
        } else if (ClockAlarm.specs(pref).isEmpty()) {
            alarm.setSummary(R.string.alarm_list_empty);
        } else {
            final ClockAlarm.Next next = ClockAlarm.next(pref, provider(),
                    System.currentTimeMillis());
            if (next == null) {
                alarm.setSummary(R.string.alarm_next_none);
            } else {
                final int text = pref.getLong(ClockAlarm.SENT_AT, 0) == next.at
                    ? R.string.alarm_next_set
                    : pref.getBoolean(ClockAlarm.FAILED, false)
                        ? R.string.alarm_next_failed : R.string.alarm_next_waiting;
                alarm.setSummary(getString(text, when(next.at) + ", "
                            + ClockAlarm.label(getActivity(), next.spec)));
            }
        }
        final boolean granted = Build.VERSION.SDK_INT < 23
            || android.provider.Settings.canDrawOverlays(getActivity());
        overlayRow.setSummary(R.string.alarm_overlay_needed);
        showRow(alarmGroup, overlayRow, !granted);
    }

    /* one row per alarm of the list, then the row that adds one */
    private void fillAlarms() {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(getActivity());
        final boolean on = pref.getBoolean(Settings.PREF_ALARM, false);
        final List<AlarmLogic.Spec> specs = ClockAlarm.specs(pref);
        final long now = System.currentTimeMillis();
        alarmList.removeAll();
        for (int i = 0; i < specs.size(); i++) {
            final int index = i;
            final AlarmLogic.Spec spec = specs.get(i);
            final long at = on ? ClockAlarm.nextFor(spec, pref, provider(), now) : 0;
            final Preference row = new Preference(getActivity());
            row.setPersistent(false);
            row.setKey("jtt_alarm_row_" + i);
            row.setOrder(i);
            row.setTitle(ClockAlarm.label(getActivity(), spec));
            row.setSummary(!on ? daysText(spec.days) : daysText(spec.days) + " \u00b7 " + (at == 0
                        ? getString(R.string.alarm_row_none)
                        : getString(R.string.alarm_row_next, when(at))));
            row.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
                    @Override public boolean onPreferenceClick(Preference preference) {
                        editAlarm(index);
                        return true;
                    }
                });
            alarmList.addPreference(row);
            row.setEnabled(on);
        }
        alarmAdd.setOrder(specs.size());
        alarmList.addPreference(alarmAdd);
        alarmAdd.setEnabled(on);
    }

    /* Monday first */
    private static final int[] WEEK = {Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
        Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY};

    private Locale appLocale() {
        return getResources().getConfiguration().locale;
    }

    private String daysText(int days) {
        if (days == AlarmLogic.Spec.EVERY_DAY)
            return getString(R.string.alarm_every_day);
        final String[] names = new DateFormatSymbols(appLocale()).getShortWeekdays();
        final StringBuilder out = new StringBuilder();
        for (int d = 0; d < WEEK.length; d++)
            if ((days >> d & 1) != 0)
                out.append(out.length() > 0 ? " " : "").append(names[WEEK[d]]);
        return out.toString();
    }

    private TextView caption(int text) {
        final TextView view = new TextView(getActivity());
        view.setText(text);
        view.setPadding(0, (int) (12 * getResources().getDisplayMetrics().density), 0, 0);
        return view;
    }

    private Spinner spinner(String[] names, int selected) {
        final Spinner view = new Spinner(getActivity());
        final ArrayAdapter<String> adapter = new ArrayAdapter<>(getActivity(),
                android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        view.setAdapter(adapter);
        view.setSelection(Math.max(0, selected));
        return view;
    }

    /* One alarm: its days, its moment, and how long before or after the
     * moment it rings.  index -1: a new one. */
    private void editAlarm(final int index) {
        final Activity a = getActivity();
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(a);
        final List<AlarmLogic.Spec> specs = ClockAlarm.specs(pref);
        final boolean isNew = index < 0 || index >= specs.size();
        final AlarmLogic.Spec old = isNew
            ? new AlarmLogic.Spec(AlarmLogic.Spec.EVERY_DAY, AlarmLogic.Spec.HOUR, 6, AlarmLogic.AT_CENTRE)
            : specs.get(index);
        final int pad = (int) (20 * getResources().getDisplayMetrics().density);
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, 0, pad, 0);

        box.addView(caption(R.string.alarm_days));
        final LinearLayout week = new LinearLayout(a);
        final CheckBox[] days = new CheckBox[WEEK.length];
        final String[] dayNames = new DateFormatSymbols(appLocale()).getShortWeekdays();
        for (int d = 0; d < WEEK.length; d++) {
            final LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            final TextView name = new TextView(a);
            name.setText(dayNames[WEEK[d]]);
            name.setGravity(Gravity.CENTER);
            days[d] = new CheckBox(a);
            days[d].setChecked((old.days >> d & 1) != 0);
            days[d].setContentDescription(dayNames[WEEK[d]]);
            // the whole cell, name included, ticks the day
            final CheckBox tick = days[d];
            cell.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        tick.toggle();
                    }
                });
            cell.addView(name);
            cell.addView(days[d], new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            week.addView(cell, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        box.addView(week);

        box.addView(caption(R.string.alarm_event));
        final String[] eventValues = getResources().getStringArray(R.array.alarm_event_values);
        final Spinner event = spinner(getResources().getStringArray(R.array.alarm_event_names),
                Arrays.asList(eventValues).indexOf(old.event));
        box.addView(event);

        final String[] hourValues = getResources().getStringArray(R.array.alarm_hour_values);
        final String[] hourNames = new String[hourValues.length];
        final StringResources sr = RuntimeResources.get(a).getStringResources();
        for (int i = 0; i < hourValues.length; i++) {
            final int num = Integer.parseInt(hourValues[i]);
            hourNames[i] = Hour.Glyphs[num] + " " + sr.getHrOf(num);
        }
        final TextView hourCaption = caption(R.string.alarm_hour);
        final Spinner hour = spinner(hourNames,
                Arrays.asList(hourValues).indexOf(String.valueOf(old.hour)));
        final TextView pointCaption = caption(R.string.alarm_point);
        final Spinner point = spinner(getResources().getStringArray(R.array.alarm_point_names),
                old.point == AlarmLogic.AT_START ? 0 : 1);
        box.addView(hourCaption);
        box.addView(hour);
        box.addView(pointCaption);
        box.addView(point);
        // hour and its moment matter only when the alarm follows the clock's hours
        event.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                    final int show = AlarmLogic.Spec.HOUR.equals(eventValues[position])
                        ? View.VISIBLE : View.GONE;
                    hourCaption.setVisibility(show);
                    hour.setVisibility(show);
                    pointCaption.setVisibility(show);
                    point.setVisibility(show);
                }
                @Override public void onNothingSelected(AdapterView<?> parent) { }
            });

        box.addView(caption(R.string.alarm_shift));
        final LinearLayout shiftRow = new LinearLayout(a);
        shiftRow.setGravity(Gravity.CENTER_VERTICAL);
        final Spinner shift = spinner(getResources().getStringArray(R.array.alarm_shift_names),
                old.offset == 0 ? 0 : old.offset < 0 ? 1 : 2);
        final EditText minutes = new EditText(a);
        minutes.setInputType(InputType.TYPE_CLASS_NUMBER);
        minutes.setFilters(new InputFilter[] {new InputFilter.LengthFilter(3)});
        minutes.setEms(3);
        minutes.setGravity(Gravity.CENTER);
        minutes.setSelectAllOnFocus(true);
        minutes.setText(String.valueOf(old.offset == 0 ? 15 : Math.abs(old.offset)));
        final TextView unit = new TextView(a);
        unit.setText(R.string.alarm_shift_minutes);
        shiftRow.addView(shift, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        shiftRow.addView(minutes, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        shiftRow.addView(unit);
        box.addView(shiftRow);
        // the number of minutes shows only when the alarm is moved
        shift.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                    final int show = position == 0 ? View.INVISIBLE : View.VISIBLE;
                    minutes.setVisibility(show);
                    unit.setVisibility(show);
                }
                @Override public void onNothingSelected(AdapterView<?> parent) { }
            });
        // the dialog opens without the keyboard: the box, not the number, takes the focus
        box.setFocusableInTouchMode(true);

        final ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        final AlertDialog.Builder dialog = new AlertDialog.Builder(a)
            .setTitle(isNew ? R.string.alarm_add : R.string.alarm_edit)
            .setView(scroll)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        int mask = 0;
                        for (int i = 0; i < days.length; i++)
                            if (days[i].isChecked())
                                mask |= 1 << i;
                        if (mask == 0) {
                            Toast.makeText(a, R.string.alarm_days_needed, Toast.LENGTH_LONG).show();
                            return;
                        }
                        int offset = 0;
                        if (shift.getSelectedItemPosition() != 0)
                            try {
                                final int m = Math.min(AlarmLogic.Spec.MAX_OFFSET,
                                        Integer.parseInt(minutes.getText().toString().trim()));
                                offset = shift.getSelectedItemPosition() == 1 ? -m : m;
                            } catch (NumberFormatException e) {
                                // no number: the alarm stays at its moment
                            }
                        final List<AlarmLogic.Spec> list = ClockAlarm.specs(pref);
                        final AlarmLogic.Spec spec = new AlarmLogic.Spec(mask,
                                eventValues[event.getSelectedItemPosition()],
                                Integer.parseInt(hourValues[hour.getSelectedItemPosition()]),
                                point.getSelectedItemPosition() == 0
                                    ? AlarmLogic.AT_START : AlarmLogic.AT_CENTRE, offset);
                        if (isNew)
                            list.add(spec);
                        else if (index < list.size())
                            list.set(index, spec);
                        pref.edit().putString(Settings.PREF_ALARMS,
                                AlarmLogic.formatSpecs(list)).apply();
                    }
                });
        if (!isNew)
            dialog.setNeutralButton(R.string.alarm_delete, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        final List<AlarmLogic.Spec> list = ClockAlarm.specs(pref);
                        if (index < list.size())
                            list.remove(index);
                        pref.edit().putString(Settings.PREF_ALARMS,
                                AlarmLogic.formatSpecs(list)).apply();
                    }
                });
        dialog.show();
    }

    /* weekday and time, in the app's language */
    private String when(long timestamp) {
        return new SimpleDateFormat("EEE", appLocale()).format(new Date(timestamp))
            + " " + time(timestamp);
    }

    private String time(long timestamp) {
        return android.text.format.DateFormat.getTimeFormat(getActivity())
            .format(new Date(timestamp));
    }

    /* the sleep switch, the tile, the access, and how the latest record went */
    private void showSleepState() {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(getActivity());
        final long on = SleepSwitch.since(pref);
        final Preference bed = findPreference(Settings.PREF_SLEEP_BED);
        bed.setTitle(on != 0 ? R.string.sleep_up : R.string.sleep_bed);
        bed.setSummary(on != 0 ? getString(R.string.sleep_on_title, time(on))
                : getString(R.string.sleep_bed_ex));
        tileRow.setSummary(Build.VERSION.SDK_INT >= 33
                ? R.string.sleep_tile_add_ex : R.string.sleep_tile_add_manual);
        showRow(sleepGroup, tileRow, Build.VERSION.SDK_INT >= 24
                && !pref.getBoolean(SleepSwitch.TILE_ADDED, false));
        accessRow.setSummary(Build.VERSION.SDK_INT < 34
                ? R.string.sleep_access_old : R.string.sleep_access_needed);
        showRow(sleepGroup, accessRow,
                Build.VERSION.SDK_INT < 34 || !SleepWriter.hasAccess(getActivity()));
        final String result = pref.getString(SleepTracker.RESULT, "");
        final String[] r = result.split("\\|", 4);
        String text = getString(R.string.sleep_last_nothing);
        try {
            if (r[0].equals("ok") && r.length == 4)
                text = getString(R.string.sleep_last_ok, when(Long.parseLong(r[1])),
                        time(Long.parseLong(r[2])), Integer.parseInt(r[3]));
            else if (r[0].equals("none") && r.length >= 2)
                text = getString(R.string.sleep_last_none, when(Long.parseLong(r[1])));
            else if (r[0].equals("access") && r.length >= 2)
                text = getString(R.string.sleep_last_access, when(Long.parseLong(r[1])));
            else if (r[0].equals("error") && r.length >= 3)
                text = getString(R.string.sleep_last_error, when(Long.parseLong(r[1])),
                        result.split("\\|", 3)[2]);
        } catch (NumberFormatException e) {
            // a damaged note: show it as no record
        }
        if (Build.VERSION.SDK_INT >= 34)
            text += "\n" + getString(R.string.sleep_last_hint);
        findPreference(Settings.PREF_SLEEP_LAST).setSummary(text);
    }

    /* Android's own dialog that offers to put the tile into Quick Settings */
    @android.annotation.TargetApi(33)
    private void addTile() {
        final Activity a = getActivity();
        final android.app.StatusBarManager bar = a.getSystemService(android.app.StatusBarManager.class);
        if (bar == null)
            return;
        bar.requestAddTileService(new android.content.ComponentName(a, SleepTile.class),
                getString(R.string.sleep_tile),
                android.graphics.drawable.Icon.createWithResource(a, R.drawable.ic_tile_sleep),
                a.getMainExecutor(), new java.util.function.Consumer<Integer>() {
                    @Override public void accept(Integer result) {
                        final boolean was = result == android.app.StatusBarManager
                            .TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED;
                        if (!was && result != android.app.StatusBarManager
                                .TILE_ADD_REQUEST_RESULT_TILE_ADDED)
                            return; // declined
                        // the row goes away: the note is a setting the screen follows
                        PreferenceManager.getDefaultSharedPreferences(a).edit()
                            .putBoolean(SleepSwitch.TILE_ADDED, true).apply();
                        if (was)
                            Toast.makeText(a, R.string.sleep_tile_added, Toast.LENGTH_LONG).show();
                    }
                });
    }

    /* Health Connect's own list of records: a wrong one is deleted there */
    private void openHealthConnect() {
        for (String action : new String[] {"android.health.connect.action.MANAGE_HEALTH_DATA",
                "android.health.connect.action.HEALTH_HOME_SETTINGS"})
            try {
                startActivity(new Intent(action));
                return;
            } catch (RuntimeException e) {
                // this phone has no such screen: try the next
            }
    }

    private void removeAlarmSound() {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(getActivity());
        final List<AlarmSounds.Sound> sounds =
            AlarmSounds.parse(pref.getString(Settings.PREF_ALARM_SOUNDS, ""));
        final CharSequence[] names = new CharSequence[sounds.size()];
        for (int i = 0; i < names.length; i++)
            names[i] = sounds.get(i).name;
        new AlertDialog.Builder(getActivity())
            .setTitle(R.string.alarm_sound_remove)
            .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        pref.edit().putString(Settings.PREF_ALARM_SOUNDS, AlarmSounds.remove(
                                    pref.getString(Settings.PREF_ALARM_SOUNDS, ""),
                                    sounds.get(which).address)).apply();
                    }
                })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    @Override public void onStart() {
        super.onStart();
        ActionBar actionBar = getActivity().getActionBar();
        if (actionBar != null) {
            actionBar.setTitle(R.string.settings);
            actionBar.setDisplayOptions(ActionBar.DISPLAY_SHOW_TITLE);
        }
    }

    @Override public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        menu.clear();
    }

    @Override public boolean onPreferenceTreeClick(PreferenceScreen screen,
                                                   Preference preference) {
        if (Settings.PREF_LOCATION.equals(preference.getKey())) {
            LocationFragment f = new LocationFragment();
            f.setChangeListener(this);
            getFragmentManager().beginTransaction()
                .replace(android.R.id.content, f)
                .addToBackStack("location")
                .commit();
            return true;
        }
        if (Settings.PREF_ALARM_ADD.equals(preference.getKey())) {
            editAlarm(-1);
            return true;
        }
        if (Settings.PREF_ALARM_SOUND_ADD.equals(preference.getKey())) {
            startActivity(new Intent(getActivity(), AddSoundActivity.class));
            return true;
        }
        if (Settings.PREF_ALARM_SOUND_REMOVE.equals(preference.getKey())) {
            removeAlarmSound();
            return true;
        }
        if (Settings.PREF_SLEEP_ADVANCED.equals(preference.getKey())) {
            getFragmentManager().beginTransaction()
                .replace(android.R.id.content, new SleepAdvancedFragment())
                .addToBackStack("sleep_advanced")
                .commit();
            return true;
        }
        if (Settings.PREF_SLEEP_BED.equals(preference.getKey())) {
            SleepSwitch.toggle(getActivity().getApplicationContext(), false);
            return true;
        }
        if (Settings.PREF_SLEEP_TILE.equals(preference.getKey())) {
            if (Build.VERSION.SDK_INT >= 33)
                addTile();
            return true;
        }
        if (Settings.PREF_SLEEP_LAST.equals(preference.getKey())) {
            if (Build.VERSION.SDK_INT >= 34)
                openHealthConnect();
            return true;
        }
        if (Settings.PREF_SLEEP_ACCESS.equals(preference.getKey()) && Build.VERSION.SDK_INT >= 34) {
            getActivity().requestPermissions(new String[] {SleepWriter.PERMISSION}, 0);
            return true;
        }
        if (Settings.PREF_ALARM_OVERLAY.equals(preference.getKey()) && Build.VERSION.SDK_INT >= 23) {
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getActivity().getPackageName())));
            return true;
        }
        return super.onPreferenceTreeClick(screen, preference);
    }
}
