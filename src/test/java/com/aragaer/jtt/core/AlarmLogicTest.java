// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt.core;

import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;

import com.aragaer.jtt.core.test.TestIntervalCalculator;


/* The test calculator puts sunrise at 06:00 and sunset at 18:00 local
 * time, so every traditional hour lasts two clock hours. */
public class AlarmLogicTest {
    private static final long HOUR = TimeUnit.HOURS.toMillis(1);
    private static final long DAY = TimeUnit.DAYS.toMillis(1);
    private static final int HARE = 6, DRAGON = 7, COCK = 0, RAT = 3;

    private SscCalculator provider;
    private long midnight;

    @Before public void setUp() {
        provider = new SscCalculator(new TestIntervalCalculator());
        midnight = 10 * DAY - TimeZone.getDefault().getOffset(10 * DAY);
    }

    private long next(long now, int hour, int point) {
        return AlarmLogic.nextOccurrence(provider, now, AlarmLogic.targetTick(hour, point));
    }

    @Test public void ticksOfHours() {
        assertEquals(0, AlarmLogic.targetTick(COCK, AlarmLogic.AT_CENTRE));
        assertEquals(460, AlarmLogic.targetTick(COCK, AlarmLogic.AT_START));
        assertEquals(240, AlarmLogic.targetTick(HARE, AlarmLogic.AT_CENTRE));
        assertEquals(220, AlarmLogic.targetTick(HARE, AlarmLogic.AT_START));
        assertEquals(280, AlarmLogic.targetTick(DRAGON, AlarmLogic.AT_CENTRE));
        assertEquals(260, AlarmLogic.targetTick(DRAGON, AlarmLogic.AT_START));
    }

    @Test public void hareBellIsDawn() {
        assertEquals(midnight + 6 * HOUR, next(midnight + 1 * HOUR, HARE, AlarmLogic.AT_CENTRE));
        // in the evening it is tomorrow's dawn
        assertEquals(midnight + DAY + 6 * HOUR, next(midnight + 20 * HOUR, HARE, AlarmLogic.AT_CENTRE));
        // at the very moment of dawn it is the next one
        assertEquals(midnight + DAY + 6 * HOUR, next(midnight + 6 * HOUR, HARE, AlarmLogic.AT_CENTRE));
        // during the day too
        assertEquals(midnight + DAY + 6 * HOUR, next(midnight + 12 * HOUR, HARE, AlarmLogic.AT_CENTRE));
    }

    @Test public void dragonStartAndBell() {
        // Dragon: starts an hour after dawn, bell two hours after dawn
        assertEquals(midnight + 7 * HOUR, next(midnight + 1 * HOUR, DRAGON, AlarmLogic.AT_START));
        assertEquals(midnight + 8 * HOUR, next(midnight + 1 * HOUR, DRAGON, AlarmLogic.AT_CENTRE));
        assertEquals(midnight + 8 * HOUR, next(midnight + 7 * HOUR + 1, DRAGON, AlarmLogic.AT_CENTRE));
        assertEquals(midnight + DAY + 7 * HOUR, next(midnight + 7 * HOUR, DRAGON, AlarmLogic.AT_START));
        assertEquals(midnight + DAY + 8 * HOUR, next(midnight + 22 * HOUR, DRAGON, AlarmLogic.AT_CENTRE));
    }

    @Test public void hareStartIsInTheNight() {
        assertEquals(midnight + 5 * HOUR, next(midnight + 1 * HOUR, HARE, AlarmLogic.AT_START));
        assertEquals(midnight + DAY + 5 * HOUR, next(midnight + 5 * HOUR, HARE, AlarmLogic.AT_START));
        assertEquals(midnight + DAY + 5 * HOUR, next(midnight + 19 * HOUR, HARE, AlarmLogic.AT_START));
    }

    @Test public void nightHours() {
        // Cock bell is dusk, Rat bell is midnight
        assertEquals(midnight + 18 * HOUR, next(midnight + 12 * HOUR, COCK, AlarmLogic.AT_CENTRE));
        assertEquals(midnight + DAY + 18 * HOUR, next(midnight + 18 * HOUR, COCK, AlarmLogic.AT_CENTRE));
        assertEquals(midnight + 17 * HOUR, next(midnight + 12 * HOUR, COCK, AlarmLogic.AT_START));
        assertEquals(midnight + DAY, next(midnight + 12 * HOUR, RAT, AlarmLogic.AT_CENTRE));
        assertEquals(midnight + DAY, next(midnight + 1, RAT, AlarmLogic.AT_CENTRE));
        assertEquals(midnight + 23 * HOUR, next(midnight + 1, RAT, AlarmLogic.AT_START));
    }

    @Test public void alwaysWithinADayAndAhead() {
        for (int hour = 0; hour < 12; hour++)
            for (int point = 0; point < 2; point++)
                for (long now = midnight; now < midnight + DAY; now += 7 * 60 * 1000L) {
                    long at = next(now, hour, point);
                    assertTrue(at > now);
                    assertTrue(at - now <= DAY);
                }
    }

    @Test public void rounding() {
        assertEquals(120000L, AlarmLogic.roundToMinute(120000L + 29999L));
        assertEquals(180000L, AlarmLogic.roundToMinute(120000L + 30000L));
    }

    @Test public void sendWindow() {
        long target = midnight + 8 * HOUR;
        assertTrue(AlarmLogic.timeToSend(target - 11 * HOUR, target));
        assertTrue(AlarmLogic.timeToSend(target - 60 * 1000L, target));
        assertFalse(AlarmLogic.timeToSend(target - 21 * HOUR, target));
        assertFalse(AlarmLogic.timeToSend(target - 10 * 1000L, target));
        assertFalse(AlarmLogic.timeToSend(target + 1, target));
    }

    @Test public void spotifyAddress() {
        final String address = "spotify:playlist:37i9dQZF1DXcBWIGoYBM5M";
        assertEquals(address, AlarmLogic.spotifyAddress(address));
        assertEquals(address, AlarmLogic.spotifyAddress(
                    " https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc123 "));
        assertEquals(address, AlarmLogic.spotifyAddress(
                    "Listen: https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc&pi=x"));
        assertEquals("spotify:album:4aawyAB9vmqN3uQ7FjRGTy", AlarmLogic.spotifyAddress(
                    "https://open.spotify.com/intl-ru/album/4aawyAB9vmqN3uQ7FjRGTy"));
        assertNull(AlarmLogic.spotifyAddress(""));
        assertNull(AlarmLogic.spotifyAddress(null));
        assertNull(AlarmLogic.spotifyAddress("https://example.com/playlist/37i9dQZF1DXcBWIGoYBM5M"));
        assertNull(AlarmLogic.spotifyAddress("spotify:playlist:short"));
        assertNull(AlarmLogic.spotifyAddress("spotify:playlist:37i9dQZF1DXcBWIGoYBM5Mxx"));
    }

    @Test public void clockRingtone() {
        assertEquals("MusicModelDelegate://1?mediaId=spotify%3Aplaylist%3A37i9dQZF1DXcBWIGoYBM5M",
                AlarmLogic.clockRingtone("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M"));
        assertNull(AlarmLogic.clockRingtone(""));
        assertNull(AlarmLogic.clockRingtone(null));
    }

    /* days of the week */
    private static final java.util.TimeZone VILNIUS = java.util.TimeZone.getTimeZone("Europe/Vilnius");
    private static final long SAT_2030 = 1798310160000L + 0; // Saturday 26 December 2026, 20:36
    private static final long DAY_MS = 24 * 60 * 60 * 1000L;

    /* a moment that comes every day at 07:46 local time */
    private static final AlarmLogic.Moments DAILY = new AlarmLogic.Moments() {
            @Override public long next(AlarmLogic.Spec spec, long after) {
                long at = 1798350360000L; // Sunday 27 December 2026, 07:46
                while (at <= after)
                    at += DAY_MS;
                return at;
            }
        };

    private static long next(int days) {
        return AlarmLogic.nextOnDays(DAILY, new AlarmLogic.Spec(days, "hour", 6, 1), SAT_2030, VILNIUS);
    }

    @Test public void everyDayIsTomorrow() {
        assertEquals(1798350360000L, next(127));
    }

    @Test public void onlyTheChosenDays() {
        assertEquals(1798350360000L, next(64));                 // Sunday
        assertEquals(1798350360000L + DAY_MS, next(1));          // Monday
        assertEquals(1798350360000L + DAY_MS, next(1 | 2 | 4 | 8 | 16)); // workdays: Monday first
        assertEquals(1798350360000L + 6 * DAY_MS, next(32));     // next Saturday
        assertEquals(1798350360000L + 3 * DAY_MS, next(4 | 32)); // Wednesday before Saturday
    }

    private static final long MOMENT = 1798350360000L, MIN = 60 * 1000L; // Sunday 07:46, as in DAILY

    private static AlarmLogic.Spec shifted(int days, int offset) {
        return new AlarmLogic.Spec(days, "hour", 6, 1, offset);
    }

    /* a quarter of an hour before the moment, or after it */
    @Test public void beforeAndAfterTheMoment() {
        assertEquals(MOMENT - 15 * MIN, AlarmLogic.nextOnDays(DAILY, shifted(127, -15), SAT_2030, VILNIUS));
        assertEquals(MOMENT + 15 * MIN, AlarmLogic.nextOnDays(DAILY, shifted(127, 15), SAT_2030, VILNIUS));
        assertEquals(MOMENT + DAY_MS - 15 * MIN,
                AlarmLogic.nextOnDays(DAILY, shifted(1, -15), SAT_2030, VILNIUS)); // Monday
    }

    /* the moment is still ahead, but its early alarm has already rung: tomorrow's */
    @Test public void earlyAlarmAlreadyRang() {
        assertEquals(MOMENT - 15 * MIN,
                AlarmLogic.nextOnDays(DAILY, shifted(127, -15), MOMENT - 20 * MIN, VILNIUS));
        assertEquals(MOMENT + DAY_MS - 15 * MIN,
                AlarmLogic.nextOnDays(DAILY, shifted(127, -15), MOMENT - 15 * MIN, VILNIUS));
        assertEquals(MOMENT + DAY_MS - 15 * MIN,
                AlarmLogic.nextOnDays(DAILY, shifted(127, -15), MOMENT - 10 * MIN, VILNIUS));
    }

    /* the moment has passed, but its late alarm is still to ring */
    @Test public void lateAlarmStillAhead() {
        assertEquals(MOMENT + 15 * MIN,
                AlarmLogic.nextOnDays(DAILY, shifted(127, 15), MOMENT + 5 * MIN, VILNIUS));
        assertEquals(MOMENT + DAY_MS + 15 * MIN,
                AlarmLogic.nextOnDays(DAILY, shifted(127, 15), MOMENT + 15 * MIN, VILNIUS));
    }

    /* a moment five minutes past midnight, the alarm a quarter of an
     * hour before it: the day of the week is the day it rings */
    @Test public void dayIsTheOneItRingsOn() {
        final long sundayPastMidnight = SAT_2030 + 209 * MIN; // Sunday 00:05
        final AlarmLogic.Moments pastMidnight = new AlarmLogic.Moments() {
                @Override public long next(AlarmLogic.Spec spec, long after) {
                    long at = sundayPastMidnight;
                    while (at <= after)
                        at += DAY_MS;
                    return at;
                }
            };
        final long saturdayEvening = sundayPastMidnight - 15 * MIN;  // Saturday 23:50
        assertEquals(saturdayEvening,
                AlarmLogic.nextOnDays(pastMidnight, shifted(32, -15), SAT_2030, VILNIUS)); // Saturday
        assertEquals(saturdayEvening + DAY_MS,
                AlarmLogic.nextOnDays(pastMidnight, shifted(64, -15), SAT_2030, VILNIUS)); // Sunday
    }

    @Test public void noSuchMoment() {
        final AlarmLogic.Moments never = new AlarmLogic.Moments() {
                @Override public long next(AlarmLogic.Spec spec, long after) {
                    return 0;
                }
            };
        assertEquals(0, AlarmLogic.nextOnDays(never, new AlarmLogic.Spec(127, "astro", 6, 1), SAT_2030, VILNIUS));
    }

    @Test public void listAsText() {
        final java.util.List<AlarmLogic.Spec> specs = AlarmLogic.parseSpecs("31,civil,6,1;96,hour,7,0;rubbish;0,hour,6,1;5,hour,99,1");
        assertEquals(2, specs.size());
        assertEquals(31, specs.get(0).days);
        assertEquals("civil", specs.get(0).event);
        assertEquals(7, specs.get(1).hour);
        assertEquals(0, specs.get(1).point);
        assertEquals("31,civil,6,1;96,hour,7,0", AlarmLogic.formatSpecs(specs));
        assertEquals(0, specs.get(0).offset);
        final java.util.List<AlarmLogic.Spec> moved = AlarmLogic.parseSpecs(
                "31,hour,8,1,-15;96,sunrise,6,1,20;1,hour,6,1,9999;1,hour,6,1,soon;1,hour,6,1,5,5");
        assertEquals(2, moved.size());
        assertEquals(-15, moved.get(0).offset);
        assertEquals(20, moved.get(1).offset);
        assertEquals("31,hour,8,1,-15;96,sunrise,6,1,20", AlarmLogic.formatSpecs(moved));
        assertEquals(0, AlarmLogic.parseSpecs("").size());
        assertEquals(0, AlarmLogic.parseSpecs(null).size());
    }

    /* the user's own earlier alarm hides ours; nothing at our time means it is gone */
    @Test public void watchingClock() {
        final long ours = 1798350360000L, min = 60 * 1000L;
        assertEquals(AlarmLogic.NEXT_OURS, AlarmLogic.watch(ours, ours));
        assertEquals(AlarmLogic.NEXT_OURS, AlarmLogic.watch(ours, ours + 20 * 1000L));
        assertEquals(AlarmLogic.NEXT_HIDDEN, AlarmLogic.watch(ours, ours - 90 * min));
        assertEquals(AlarmLogic.NEXT_GONE, AlarmLogic.watch(ours, 0));
        assertEquals(AlarmLogic.NEXT_GONE, AlarmLogic.watch(ours, ours + 24 * 60 * min));
    }

    /* switched off 46 minutes ahead: up already; the evening before: not that */
    @Test public void switchedOffAhead() {
        final long ours = 1798350360000L, min = 60 * 1000L;
        assertTrue(AlarmLogic.upEarly(ours - 46 * min, ours, AlarmLogic.UP_EARLY_MS));
        assertTrue(AlarmLogic.upEarly(ours - 3 * 60 * min, ours, AlarmLogic.UP_EARLY_MS));
        assertFalse(AlarmLogic.upEarly(ours - 3 * 60 * min - 1, ours, AlarmLogic.UP_EARLY_MS));
        assertFalse(AlarmLogic.upEarly(ours - 9 * 60 * min, ours, AlarmLogic.UP_EARLY_MS));
        assertFalse(AlarmLogic.upEarly(ours - 30 * 1000L, ours, AlarmLogic.UP_EARLY_MS)); // it is ringing
    }
}
