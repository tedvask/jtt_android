// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.aragaer.jtt.core.AlarmLogic;
import com.aragaer.jtt.core.AlarmSounds;
import com.aragaer.jtt.resources.StringResources;


/* Adds a Spotify playlist, album or track to the list of alarm sounds.
 * Opens from the settings, and from Spotify through "Share": the
 * shared text carries the link, the name is asked for if none came. */
public class AddSoundActivity extends Activity {
    /* also make the added sound the alarm's sound */
    static final String EXTRA_SELECT = "com.aragaer.jtt.extra.SELECT";

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StringResources.setLocaleToContext(this);
        final Intent intent = getIntent();
        final String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        final String address = AlarmLogic.spotifyAddress(text);
        String name = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        if (name == null)
            name = intent.getStringExtra(Intent.EXTRA_TITLE);
        if (text != null && address == null) {
            Toast.makeText(this, R.string.alarm_sound_bad, Toast.LENGTH_LONG).show();
            finish();
        } else if (address != null && name != null && !name.trim().isEmpty()) {
            save(address, name);
            finish();
        } else {
            ask(address);
        }
    }

    private void ask(String address) {
        final int pad = (int) (20 * getResources().getDisplayMetrics().density);
        final LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(pad, pad / 2, pad, 0);
        final EditText link = new EditText(this);
        link.setHint(R.string.alarm_sound_link);
        link.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        if (address != null)
            link.setText(address);
        final EditText name = new EditText(this);
        name.setHint(R.string.alarm_sound_name);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        fields.addView(link);
        fields.addView(name);
        if (address != null)
            name.requestFocus();
        new AlertDialog.Builder(this)
            .setTitle(R.string.alarm_sound_add)
            .setView(fields)
            .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        final String found = AlarmLogic.spotifyAddress(link.getText().toString());
                        if (found == null)
                            Toast.makeText(AddSoundActivity.this, R.string.alarm_sound_bad,
                                    Toast.LENGTH_LONG).show();
                        else
                            save(found, name.getText().toString());
                    }
                })
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override public void onDismiss(DialogInterface dialog) {
                        finish();
                    }
                })
            .show();
    }

    private void save(String address, String name) {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(this);
        final String sounds = AlarmSounds.add(
                pref.getString(Settings.PREF_ALARM_SOUNDS, ""), address, name);
        final SharedPreferences.Editor editor = pref.edit()
            .putString(Settings.PREF_ALARM_SOUNDS, sounds);
        if (getIntent().getBooleanExtra(EXTRA_SELECT, false))
            editor.putString(Settings.PREF_ALARM_SOUND, address);
        editor.apply();
        Toast.makeText(this, getString(R.string.alarm_sound_added,
                    AlarmSounds.nameOf(sounds, address)), Toast.LENGTH_SHORT).show();
    }
}
