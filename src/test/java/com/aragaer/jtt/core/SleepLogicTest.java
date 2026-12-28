// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt.core;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.*;

import com.aragaer.jtt.core.SleepLogic.Night;
import com.aragaer.jtt.core.SleepLogic.Span;
import com.aragaer.jtt.core.SleepLogic.Stage;

public class SleepLogicTest {
    private static final long MIN = 60 * 1000L;
    /* times are "hour, minute" of an evening that starts at 12:00 of
     * day one; hours past midnight are written 24, 25 ... */
    private static final long DAY = 1798243200000L;

    private static long t(int hour, int minute) {
        return DAY + (hour * 60L + minute) * MIN;
    }

    private static Span use(int h1, int m1, int h2, int m2) {
        return new Span(t(h1, m1), t(h2, m2));
    }

    private static final long ALARM = t(31, 46); // 07:46 next morning
    private static final Span EVENING = use(22, 0, 23, 30);

    private static Night byLock(Span... uses) {
        return SleepLogic.night(SleepLogic.BY_LOCK, 0, Arrays.asList(uses), ALARM, 0);
    }

    @Test public void plainNight() {
        final Night n = byLock(use(19, 0, 19, 20), EVENING);
        assertEquals(t(23, 30), n.start);
        assertEquals(ALARM, n.end);
        assertTrue(n.awake.isEmpty());
    }

    /* the case the user asked about: an unlock at night must not throw
     * away the sleep before it */
    @Test public void shortNightUnlockIsAnAwakening() {
        final Night n = byLock(EVENING, use(27, 0, 27, 2));
        assertEquals(t(23, 30), n.start);
        assertEquals(1, n.awake.size());
        assertEquals(t(27, 0), n.awake.get(0).from);
        assertEquals(t(27, 2), n.awake.get(0).to);
    }

    @Test public void longNightUseAfterTheMainStretchIsAnAwakening() {
        final Night n = byLock(EVENING, use(28, 0, 28, 25));
        assertEquals(t(23, 30), n.start);
        assertEquals(1, n.awake.size());
        assertEquals(25 * MIN, n.awake.get(0).length());
    }

    @Test public void wakingBeforeTheAlarmKeepsTheNight() {
        final Night n = byLock(EVENING, use(31, 0, 31, 30));
        assertEquals(t(23, 30), n.start);
        assertEquals(1, n.awake.size());
    }

    @Test public void phoneInHandWhenTheAlarmRings() {
        final Night n = byLock(EVENING, new Span(t(31, 20), ALARM + 5 * MIN));
        assertEquals(t(23, 30), n.start);
        assertEquals(ALARM, n.awake.get(0).to);
    }

    /* short looks at the phone before sleep, soon after one another,
     * are the evening: sleep starts at the last lock */
    @Test public void eveningChecksAreNotSleep() {
        final Night n = byLock(use(20, 0, 21, 0), use(23, 50, 23, 51),
                use(24, 10, 24, 12), use(24, 28, 24, 30));
        assertEquals(t(24, 30), n.start);
        assertTrue(n.awake.isEmpty());
    }

    /* a long use early in the night moves the start, as agreed */
    @Test public void longUseBeforeTheMainStretchMovesTheStart() {
        final Night n = byLock(EVENING, use(25, 0, 25, 25));
        assertEquals(t(25, 25), n.start);
        assertTrue(n.awake.isEmpty());
    }

    /* the phone lay untouched all evening; three minutes with it before
     * sleep are still the evening, a shorter look counts as waking up */
    @Test public void lookBeforeSleepAfterAQuietEvening() {
        final Night evening = byLock(use(18, 0, 19, 0), use(22, 15, 22, 18));
        assertEquals(t(22, 18), evening.start);
        assertTrue(evening.awake.isEmpty());
        final Night woke = byLock(use(18, 0, 19, 0), use(22, 15, 22, 17));
        assertEquals(t(19, 0), woke.start);
        assertEquals(1, woke.awake.size());
    }

    /* two short looks, each after three hours of sleep, with the
     * longest stretch last: the night still starts in the evening */
    @Test public void twoAwakenings() {
        final Night n = byLock(use(20, 0, 21, 0), use(24, 10, 24, 12), use(27, 20, 27, 22));
        assertEquals(t(21, 0), n.start);
        assertEquals(2, n.awake.size());
    }

    /* the price of the three-hour rule: a look sooner than that after
     * falling asleep, with the longer stretch after it, reads as still
     * being up */
    @Test public void lookSoonAfterFallingAsleepMovesTheStart() {
        final Night n = byLock(EVENING, use(25, 30, 25, 32));
        assertEquals(t(25, 32), n.start);
        assertTrue(n.awake.isEmpty());
    }

    @Test public void noNightWithoutALongQuietStretch() {
        final List<Span> uses = new ArrayList<>();
        for (int h = 14; h < 31; h++) {
            uses.add(use(h, 0, h, 20));
            uses.add(use(h, 30, h, 50));
        }
        assertNull(SleepLogic.night(SleepLogic.BY_LOCK, 0, uses, ALARM, 0));
        assertNull(byLock());
    }

    @Test public void pressWins() {
        final Night n = SleepLogic.night(SleepLogic.BY_LOCK, t(23, 0),
                Arrays.asList(EVENING, use(27, 0, 27, 2)), ALARM, 0);
        assertEquals(t(23, 0), n.start);
        assertEquals(2, n.awake.size());
        // still reading after the press: awake from the press to the lock
        assertEquals(t(23, 0), n.awake.get(0).from);
        assertEquals(t(23, 30), n.awake.get(0).to);
    }

    @Test public void buttonModeNeedsAPress() {
        assertNull(SleepLogic.night(SleepLogic.BY_BUTTON, 0, Arrays.asList(EVENING), ALARM, 0));
        // yesterday's press does not count
        assertNull(SleepLogic.night(SleepLogic.BY_BUTTON, ALARM - 30 * 60 * MIN,
                    Arrays.asList(EVENING), ALARM, 0));
        assertNotNull(SleepLogic.night(SleepLogic.BY_BUTTON, t(23, 40),
                    Arrays.asList(EVENING), ALARM, 0));
    }

    /* two alarms the same morning: the second adds only the sleep
     * after the first, so nothing is counted twice */
    @Test public void secondAlarmOfTheMorning() {
        final long first = t(30, 26), second = t(31, 57);
        final List<Span> uses = Arrays.asList(EVENING, new Span(first, first + MIN));
        final Night one = SleepLogic.night(SleepLogic.BY_LOCK, 0, uses, first, 0);
        assertEquals(t(23, 30), one.start);
        final Night two = SleepLogic.night(SleepLogic.BY_LOCK, 0, uses, second, first);
        assertEquals(first + MIN, two.start);
        assertEquals(second, two.end);
        // an evening press belongs to the night already recorded
        assertNull(SleepLogic.night(SleepLogic.BY_BUTTON, t(23, 0), uses, second, first));
    }

    @Test public void stagesCoverTheNight() {
        final List<Stage> stages = byLock(EVENING, use(27, 0, 27, 2), use(31, 40, 31, 50)).stages();
        assertEquals(4, stages.size());
        assertEquals(t(23, 30), stages.get(0).from);
        assertFalse(stages.get(0).awake);
        assertTrue(stages.get(1).awake);
        assertFalse(stages.get(2).awake);
        assertTrue(stages.get(3).awake);
        assertEquals(ALARM, stages.get(3).to);
        for (int i = 1; i < stages.size(); i++)
            assertEquals(stages.get(i - 1).to, stages.get(i).from);
    }

    @Test public void usesLog() {
        String log = SleepLogic.addUse("", t(22, 0), t(23, 30));
        log = SleepLogic.addUse(log, t(27, 0), t(27, 2));
        final List<Span> uses = SleepLogic.parseUses(log);
        assertEquals(2, uses.size());
        assertEquals(t(27, 2), uses.get(1).to);
        // three days on the old entries are gone
        final long later = t(27, 0) + 3 * 24 * 60 * MIN;
        assertEquals(1, SleepLogic.parseUses(SleepLogic.addUse(log, later, later + MIN)).size());
        assertEquals(0, SleepLogic.parseUses("rubbish;1,;5,2").size());
        assertEquals(0, SleepLogic.parseUses(null).size());
    }
}
