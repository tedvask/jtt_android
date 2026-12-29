// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/* Sleep from what the phone knows: when the phone was in use (unlock
 * to lock), when an alarm rang, and when the user turned the sleep
 * switch on and off.  Two ways to a record: a stretch the user marked
 * with the switch, and a night worked out from the uses alone. */
public class SleepLogic {
    /* What tells a night from an evening without the phone.  The user
     * may change these numbers; the defaults are a starting point. */
    public static class Rules {
        /* a use this long before the night's main stretch is the
         * evening, not an awakening */
        public final long longUseMs;
        /* the phone must have lain untouched this long before a short
         * use for that use to count as an awakening and not as the evening */
        public final long asleepGapMs;
        /* shorter than this is not a night */
        public final long minSleepMs;

        public Rules(long longUseMs, long asleepGapMs, long minSleepMs) {
            this.longUseMs = longUseMs;
            this.asleepGapMs = asleepGapMs;
            this.minSleepMs = minSleepMs;
        }
    }

    public static final long LONG_USE_MS = 3 * 60 * 1000L;
    public static final long ASLEEP_GAP_MS = 3 * 60 * 60 * 1000L;
    public static final long MIN_SLEEP_MS = 60 * 60 * 1000L;
    public static final Rules DEFAULT = new Rules(LONG_USE_MS, ASLEEP_GAP_MS, MIN_SLEEP_MS);

    /* a switch turned off sooner than this was turned on by mistake */
    public static final long MIN_SESSION_MS = 5 * 60 * 1000L;
    /* a night begins no earlier than this before the alarm */
    public static final long WINDOW_MS = 18 * 60 * 60 * 1000L;
    /* how long the log of uses is kept */
    public static final long KEEP_MS = 2 * 24 * 60 * 60 * 1000L;

    public static class Span {
        public final long from, to;
        public Span(long from, long to) {
            this.from = from;
            this.to = to;
        }
        public long length() {
            return to - from;
        }
    }

    public static class Stage extends Span {
        public final boolean awake;
        Stage(long from, long to, boolean awake) {
            super(from, to);
            this.awake = awake;
        }
    }

    public static class Night {
        public final long start, end;
        public final List<Span> awake;
        Night(long start, long end, List<Span> awake) {
            this.start = start;
            this.end = end;
            this.awake = awake;
        }

        /* the whole night cut into sleeping and awake stretches */
        public List<Stage> stages() {
            final List<Stage> out = new ArrayList<>();
            long at = start;
            for (Span a : awake) {
                if (a.from > at)
                    out.add(new Stage(at, a.from, false));
                out.add(new Stage(a.from, a.to, true));
                at = a.to;
            }
            if (end > at)
                out.add(new Stage(at, end, false));
            return out;
        }
    }

    /* The uses that fall between two moments, in order, cut to fit. */
    private static List<Span> within(List<Span> uses, long from, long to) {
        final List<Span> in = new ArrayList<>();
        long last = from;
        for (Span u : sorted(uses)) {
            final long a = Math.max(u.from, last), b = Math.min(u.to, to);
            if (b > a) {
                in.add(new Span(a, b));
                last = b;
            }
        }
        return in;
    }

    /* A stretch marked with the switch: on when lying down, off when
     * getting up - by hand, or by an alarm that rang.  Sleep begins once
     * the phone is put down after switching on, and ends, when switched
     * off by hand, at the moment the phone was picked up for that.  Any
     * use in between is time awake.  null: too short to be meant. */
    public static Night session(long on, long off, boolean byAlarm, List<Span> uses) {
        long start = on, end = off;
        final List<Span> awake = new ArrayList<>();
        for (Span u : within(uses, on, off)) {
            if (u.from == on)
                start = u.to; // still in hand when switching on
            else if (!byAlarm && u.to == off)
                end = u.from; // picked up, then switched off
            else
                awake.add(u);
        }
        if (end - start < MIN_SESSION_MS)
            return null;
        return new Night(start, end, awake);
    }

    /* A night nobody marked, worked out from the uses; it ends at the
     * alarm.  after: the end of the sleep already recorded, 0 if none -
     * nothing before it is counted again (a second alarm the same
     * morning adds only what came after the first).  null: nothing to
     * record. */
    public static Night night(List<Span> uses, long alarm, long after, Rules rules) {
        return fromLock(within(uses, Math.max(alarm - WINDOW_MS, after), alarm), alarm, rules);
    }

    /* Sleep starts at the lock that begins the longest stretch with the
     * phone untouched.  Every use after that lock, short or long, is an
     * awakening.  A short use just before the stretch is an awakening
     * too, if the phone had lain untouched for hours before it: then the
     * start moves back to the lock before that. */
    private static Night fromLock(List<Span> uses, long alarm, Rules rules) {
        int first = -1;
        long longest = 0;
        for (int i = 0; i < uses.size(); i++) {
            final long until = i + 1 < uses.size() ? uses.get(i + 1).from : alarm;
            if (until - uses.get(i).to > longest) {
                longest = until - uses.get(i).to;
                first = i;
            }
        }
        if (first < 0 || longest < rules.minSleepMs)
            return null;
        while (first > 0) {
            final Span u = uses.get(first);
            if (u.length() >= rules.longUseMs
                    || u.from - uses.get(first - 1).to < rules.asleepGapMs)
                break;
            first--;
        }
        return new Night(uses.get(first).to, alarm,
                new ArrayList<>(uses.subList(first + 1, uses.size())));
    }

    private static List<Span> sorted(List<Span> uses) {
        final List<Span> out = new ArrayList<>(uses);
        Collections.sort(out, new Comparator<Span>() {
                @Override public int compare(Span a, Span b) {
                    return a.from < b.from ? -1 : a.from > b.from ? 1 : 0;
                }
            });
        return out;
    }

    /* The log of uses as one settings string: "from,to;from,to". */
    public static List<Span> parseUses(String text) {
        final List<Span> out = new ArrayList<>();
        if (text == null)
            return out;
        for (String item : text.split(";")) {
            final String[] ends = item.split(",");
            if (ends.length != 2)
                continue;
            try {
                final long from = Long.parseLong(ends[0].trim()), to = Long.parseLong(ends[1].trim());
                if (to > from)
                    out.add(new Span(from, to));
            } catch (NumberFormatException e) {
                // a damaged entry: skip it
            }
        }
        return out;
    }

    /* The log with one more use, without the entries too old to matter. */
    public static String addUse(String text, long from, long to) {
        final List<Span> uses = parseUses(text);
        if (to > from)
            uses.add(new Span(from, to));
        final StringBuilder out = new StringBuilder();
        for (Span u : uses) {
            if (u.to < to - KEEP_MS || u.from > to)
                continue; // too old, or from before the clock was set back
            if (out.length() > 0)
                out.append(';');
            out.append(u.from).append(',').append(u.to);
        }
        return out.toString();
    }
}
