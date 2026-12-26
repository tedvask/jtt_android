// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt.core;

import java.util.List;

import static org.junit.Assert.*;

import org.junit.Test;


public class AlarmSoundsTest {
    private static final String A = "spotify:playlist:37i9dQZF1DXcBWIGoYBM5M",
        B = "spotify:album:4aawyAB9vmqN3uQ7FjRGTy";

    @Test public void emptyList() {
        assertTrue(AlarmSounds.parse(null).isEmpty());
        assertTrue(AlarmSounds.parse("").isEmpty());
        assertNull(AlarmSounds.nameOf("", A));
    }

    @Test public void addKeepsOrderAndNames() {
        String stored = AlarmSounds.add(null, A, "Liked Songs");
        stored = AlarmSounds.add(stored, B, "Утро\tрадио\n");
        List<AlarmSounds.Sound> sounds = AlarmSounds.parse(stored);
        assertEquals(2, sounds.size());
        assertEquals(A, sounds.get(0).address);
        assertEquals("Liked Songs", sounds.get(0).name);
        assertEquals(B, sounds.get(1).address);
        assertEquals("Утро радио", sounds.get(1).name);
        assertEquals("Утро радио", AlarmSounds.nameOf(stored, B));
    }

    @Test public void addingAgainRenamesInPlace() {
        String stored = AlarmSounds.add(AlarmSounds.add(null, A, "one"), B, "two");
        stored = AlarmSounds.add(stored, A, "renamed");
        List<AlarmSounds.Sound> sounds = AlarmSounds.parse(stored);
        assertEquals(2, sounds.size());
        assertEquals("renamed", sounds.get(0).name);
        assertEquals("two", sounds.get(1).name);
    }

    @Test public void emptyNameFallsBackToAddress() {
        assertEquals(A, AlarmSounds.nameOf(AlarmSounds.add(null, A, "  "), A));
        assertEquals(A, AlarmSounds.nameOf(AlarmSounds.add(null, A, null), A));
    }

    @Test public void remove() {
        String stored = AlarmSounds.add(AlarmSounds.add(null, A, "one"), B, "two");
        stored = AlarmSounds.remove(stored, A);
        List<AlarmSounds.Sound> sounds = AlarmSounds.parse(stored);
        assertEquals(1, sounds.size());
        assertEquals(B, sounds.get(0).address);
        assertEquals("", AlarmSounds.remove(stored, B));
    }
}
