// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/* One night's sleep from what the phone knows: when the user said
 * "going to bed", when the phone was in use (unlock to lock), and when
 * the alarm rang.  The alarm is always the end of the night. */
public class SleepLogic {
    public static final int BY_BUTTON = 0, BY_LOCK = 1;

    /* a use this long before the night's main stretch is the evening,
     * not an awakening */
    public static final long LONG_USE_MS = 10 * 60 * 1000L;
    /* the phone must have lain untouched this long before a short use
     * for that use to count as an awakening and not as the evening */
    public static final long ASLEEP_GAP_MS = 2 * 60 * 60 * 1000L;
    /* shorter than this is not a night */
    public static final long MIN_SLEEP_MS = 60 * 60 * 1000L;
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

    /* bedAt: the last "going to bed" press, 0 if none.  A press inside
     * the window always wins; without one the night is worked out from
     * the locks, if the mode allows.  after: the end of the night already
     * recorded, 0 if none - nothing before it is counted again (a second
     * alarm the same morning adds only what came after the first).
     * null: nothing to record. */
    public static Night night(int mode, long bedAt, List<Span> uses, long alarm, long after) {
        final long edge = Math.max(alarm - WINDOW_MS, after);
        final List<Span> in = new ArrayList<>();
        long last = edge;
        for (Span u : sorted(uses)) {
            final long from = Math.max(u.from, last), to = Math.min(u.to, alarm);
            if (to > from) {
                in.add(new Span(from, to));
                last = to;
            }
        }
        if (bedAt >= edge && bedAt < alarm)
            return fromBed(bedAt, in, alarm);
        return mode == BY_LOCK ? fromLock(in, alarm) : null;
    }

    /* From the press to the alarm; any use of the phone after the press
     * is time awake. */
    private static Night fromBed(long bedAt, List<Span> uses, long alarm) {
        final List<Span> awake = new ArrayList<>();
        for (Span u : uses)
            if (u.to > bedAt)
                awake.add(new Span(Math.max(u.from, bedAt), u.to));
        return new Night(bedAt, alarm, awake);
    }

    /* Sleep starts at the lock that begins the longest stretch with the
     * phone untouched.  Every use after that lock, short or long, is an
     * awakening.  A short use just before the stretch is an awakening
     * too, if the phone had lain untouched for hours before it: then the
     * start moves back to the lock before that. */
    private static Night fromLock(List<Span> uses, long alarm) {
        int first = -1;
        long longest = 0;
        for (int i = 0; i < uses.size(); i++) {
            final long until = i + 1 < uses.size() ? uses.get(i + 1).from : alarm;
            if (until - uses.get(i).to > longest) {
                longest = until - uses.get(i).to;
                first = i;
            }
        }
        if (first < 0 || longest < MIN_SLEEP_MS)
            return null;
        while (first > 0) {
            final Span u = uses.get(first);
            if (u.length() >= LONG_USE_MS || u.from - uses.get(first - 1).to < ASLEEP_GAP_MS)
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
