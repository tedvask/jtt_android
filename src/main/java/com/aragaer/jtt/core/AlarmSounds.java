// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt.core;

import java.util.ArrayList;
import java.util.List;


/* The user's list of alarm sounds, kept in one preference string:
 * a line per sound, Spotify address and name separated by a tab. */
public class AlarmSounds {
    public static final class Sound {
        public final String address, name;

        Sound(String address, String name) {
            this.address = address;
            this.name = name;
        }
    }

    public static List<Sound> parse(String stored) {
        final List<Sound> result = new ArrayList<Sound>();
        if (stored == null)
            return result;
        for (String line : stored.split("\n")) {
            final int tab = line.indexOf('\t');
            if (tab > 0 && tab < line.length() - 1)
                result.add(new Sound(line.substring(0, tab), line.substring(tab + 1)));
        }
        return result;
    }

    /* A sound added again keeps its place and takes the new name. */
    public static String add(String stored, String address, String name) {
        final String clean = name == null ? "" : name.replaceAll("[\\t\\n\\r]+", " ").trim();
        final Sound added = new Sound(address, clean.isEmpty() ? address : clean);
        final List<Sound> sounds = parse(stored);
        for (int i = 0; i < sounds.size(); i++)
            if (sounds.get(i).address.equals(address)) {
                sounds.set(i, added);
                return serialize(sounds);
            }
        sounds.add(added);
        return serialize(sounds);
    }

    public static String remove(String stored, String address) {
        final List<Sound> sounds = parse(stored);
        for (int i = sounds.size() - 1; i >= 0; i--)
            if (sounds.get(i).address.equals(address))
                sounds.remove(i);
        return serialize(sounds);
    }

    public static String nameOf(String stored, String address) {
        for (Sound sound : parse(stored))
            if (sound.address.equals(address))
                return sound.name;
        return null;
    }

    private static String serialize(List<Sound> sounds) {
        final StringBuilder sb = new StringBuilder();
        for (Sound sound : sounds)
            sb.append(sound.address).append('\t').append(sound.name).append('\n');
        return sb.toString();
    }
}
