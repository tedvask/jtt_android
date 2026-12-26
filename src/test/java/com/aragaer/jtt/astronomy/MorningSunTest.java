// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt.astronomy;

import static org.junit.Assert.*;

import java.util.Calendar;
import java.util.TimeZone;

import org.junit.*;

public class MorningSunTest {
    private static final float LAT = 54.67f, LON = 25.21f; // Vilnius
    private static final long MINUTE = 60 * 1000L;
    private TimeZone saved;

    @Before public void setUp() {
        saved = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Vilnius"));
    }

    @After public void tearDown() {
        TimeZone.setDefault(saved);
    }

    private static long at(int year, int month, int day, int hour, int minute) {
        final Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, day, hour, minute);
        return c.getTimeInMillis();
    }

    private static long next(String event, long now) {
        return MorningSun.next(LAT, LON, MorningSun.depression(event), now);
    }

    @Test public void names() {
        assertEquals(18, MorningSun.depression("astro"), 0);
        assertEquals(12, MorningSun.depression("naut"), 0);
        assertEquals(6, MorningSun.depression("civil"), 0);
        assertTrue(MorningSun.depression("hour") < 0);
        assertTrue(MorningSun.depression(null) < 0);
    }

    /* evening of 26 December: every moment falls on the next morning,
     * deeper sun first */
    @Test public void ladderOfTheNextMorning() {
        final long now = at(2026, 12, 26, 20, 36);
        final long astro = next("astro", now), naut = next("naut", now),
              edo = next("edo", now), civil = next("civil", now),
              sunrise = next("sunrise", now);
        assertTrue(astro > now);
        assertTrue(astro < naut && naut < edo && edo < civil && civil < sunrise);
        assertTrue(sunrise < at(2026, 12, 27, 9, 0));
        assertTrue(astro > at(2026, 12, 27, 6, 0));
    }

    /* the clock itself, set to the Edo boundary, put the Hare's bell
     * of that morning at 07:46 */
    @Test public void edoMatchesTheClock() {
        assertEquals(at(2026, 12, 27, 7, 46), next("edo", at(2026, 12, 26, 20, 36)), MINUTE);
    }

    @Test public void knownTimes() {
        final long now = at(2026, 12, 26, 20, 36);
        assertEquals(at(2026, 12, 27, 8, 41), next("sunrise", now), 4 * MINUTE);
        assertEquals(at(2026, 12, 27, 7, 57), next("civil", now), 4 * MINUTE);
    }

    /* before today's moment it is today's, after it tomorrow's */
    @Test public void strictlyAhead() {
        final long morning = next("civil", at(2026, 12, 27, 0, 30));
        assertTrue(morning < at(2026, 12, 27, 9, 0));
        final long after = next("civil", morning);
        assertTrue(after > morning + 23 * 60 * MINUTE);
        assertTrue(after < morning + 25 * 60 * MINUTE);
    }

    /* at midsummer the sun in Vilnius never gets 18 degrees down */
    @Test public void noAstronomicalNightAtMidsummer() {
        assertEquals(0, next("astro", at(2026, 6, 21, 0, 30)));
        assertTrue(next("civil", at(2026, 6, 21, 0, 30)) > 0);
    }
}
