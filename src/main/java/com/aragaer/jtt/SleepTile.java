// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt;

import android.annotation.TargetApi;
import android.content.SharedPreferences;
import android.os.Build;
import android.preference.PreferenceManager;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.aragaer.jtt.resources.StringResources;

/* The sleep switch as a Quick Settings tile: lit while sleep is being
 * recorded, with the time it was turned on. */
@TargetApi(24)
public class SleepTile extends TileService {
    @Override public void onTileAdded() {
        note(true);
    }

    @Override public void onTileRemoved() {
        note(false);
    }

    @Override public void onStartListening() {
        note(true); // a tile added before the app kept this note
        show();
    }

    /* the settings offer to add the tile only while it is not there */
    private void note(boolean added) {
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(this);
        if (pref.getBoolean(SleepSwitch.TILE_ADDED, false) != added)
            pref.edit().putBoolean(SleepSwitch.TILE_ADDED, added).apply();
    }

    @Override public void onClick() {
        SleepSwitch.toggle(this, false);
        show();
    }

    private void show() {
        final Tile tile = getQsTile();
        if (tile == null)
            return;
        StringResources.setLocaleToContext(this);
        final SharedPreferences pref = PreferenceManager.getDefaultSharedPreferences(this);
        final long on = SleepSwitch.since(pref);
        tile.setState(on != 0 ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(getString(R.string.sleep_tile));
        if (Build.VERSION.SDK_INT >= 29)
            tile.setSubtitle(on != 0
                    ? getString(R.string.sleep_since, SleepSwitch.time(this, on)) : null);
        tile.updateTile();
    }
}
