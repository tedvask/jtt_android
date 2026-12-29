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
        return SleepLogic.night(Arrays.asList(uses), ALARM, 0, SleepLogic.DEFAULT);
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
        assertNull(SleepLogic.night(uses, ALARM, 0, SleepLogic.DEFAULT));
        assertNull(byLock());
    }

    private static Night byAlarm(long on, Span... uses) {
        return SleepLogic.session(on, ALARM, true, Arrays.asList(uses));
    }

    /* the switch turned on while still reading: sleep begins when the
     * phone is put down, a look at night is time awake */
    @Test public void switchOnThenAlarm() {
        final Night n = byAlarm(t(23, 0), EVENING, use(27, 0, 27, 2));
        assertEquals(t(23, 30), n.start);
        assertEquals(ALARM, n.end);
        assertEquals(1, n.awake.size());
        assertEquals(t(27, 0), n.awake.get(0).from);
    }

    /* turned on from the lock screen, the phone not in use */
    @Test public void switchOnWithThePhoneLocked() {
        final Night n = byAlarm(t(23, 40), EVENING);
        assertEquals(t(23, 40), n.start);
        assertTrue(n.awake.isEmpty());
    }

    /* long reading in the middle of the night stays inside the night */
    @Test public void longReadingAtNightIsTimeAwake() {
        final Night n = byAlarm(t(23, 40), use(27, 0, 27, 25));
        assertEquals(t(23, 40), n.start);
        assertEquals(ALARM, n.end);
        assertEquals(25 * MIN, n.awake.get(0).length());
    }

    /* a nap: on at 14:00, the phone picked up at 14:40 and the switch
     * turned off ten minutes later - sleep ended at 14:40 */
    @Test public void napEndsWhenThePhoneIsPickedUp() {
        final Night n = SleepLogic.session(t(14, 0), t(14, 50), false,
                Arrays.asList(use(13, 50, 14, 1), new Span(t(14, 40), t(14, 55))));
        assertEquals(t(14, 1), n.start);
        assertEquals(t(14, 40), n.end);
        assertTrue(n.awake.isEmpty());
    }

    /* switched off from the lock screen: sleep ended at that moment */
    @Test public void napSwitchedOffWithThePhoneLocked() {
        final Night n = SleepLogic.session(t(14, 0), t(14, 45), false,
                Arrays.asList(use(14, 20, 14, 21)));
        assertEquals(t(14, 0), n.start);
        assertEquals(t(14, 45), n.end);
        assertEquals(1, n.awake.size());
    }

    /* an alarm that rings with the phone in hand: awake up to the alarm */
    @Test public void sessionWithThePhoneInHandAtTheAlarm() {
        final Night n = byAlarm(t(23, 40), new Span(t(31, 20), ALARM + 5 * MIN));
        assertEquals(ALARM, n.end);
        assertEquals(ALARM, n.awake.get(0).to);
    }

    /* on and off by mistake, or on and never put down: no record */
    @Test public void switchByMistake() {
        assertNull(SleepLogic.session(t(14, 0), t(14, 3), false, new ArrayList<Span>()));
        assertNull(SleepLogic.session(t(14, 0), t(15, 0), false,
                    Arrays.asList(use(13, 50, 15, 10))));
        assertNotNull(SleepLogic.session(t(14, 0), t(14, 6), false, new ArrayList<Span>()));
    }

    /* the numbers of the advanced settings change the verdict */
    @Test public void rulesAreTheUsers() {
        final List<Span> uses = Arrays.asList(use(18, 0, 19, 0), use(22, 15, 22, 17));
        // by default a two-minute look after three quiet hours is an awakening
        assertEquals(t(19, 0), SleepLogic.night(uses, ALARM, 0, SleepLogic.DEFAULT).start);
        // "a look is shorter than 1 minute": two minutes are the evening
        assertEquals(t(22, 17), SleepLogic.night(uses, ALARM, 0,
                    new SleepLogic.Rules(MIN, 180 * MIN, 60 * MIN)).start);
        // "after at least 4 hours of quiet": three hours are not enough
        assertEquals(t(22, 17), SleepLogic.night(uses, ALARM, 0,
                    new SleepLogic.Rules(3 * MIN, 240 * MIN, 60 * MIN)).start);
        // "no sleep shorter than 10 hours": nothing to record
        assertNull(SleepLogic.night(uses, ALARM, 0,
                    new SleepLogic.Rules(3 * MIN, 180 * MIN, 600 * MIN)));
    }

    /* two alarms the same morning: the second adds only the sleep
     * after the first, so nothing is counted twice */
    @Test public void secondAlarmOfTheMorning() {
        final long first = t(30, 26), second = t(31, 57);
        final List<Span> uses = Arrays.asList(EVENING, new Span(first, first + MIN));
        final Night one = SleepLogic.night(uses, first, 0, SleepLogic.DEFAULT);
        assertEquals(t(23, 30), one.start);
        final Night two = SleepLogic.night(uses, second, first, SleepLogic.DEFAULT);
        assertEquals(first + MIN, two.start);
        assertEquals(second, two.end);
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
