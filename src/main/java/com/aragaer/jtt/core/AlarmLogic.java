// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt.core;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/* Wake-up alarm at a chosen point of a chosen hour: when it falls next,
 * and how to name a Spotify item for the system Clock app. */
public class AlarmLogic {
    public static final int AT_START = 0, AT_CENTRE = 1;

    /* Hand the alarm over to the Clock app only this close to its
     * moment.  Clock takes hour and minute, not a date, so the request
     * must go out less than a day ahead; the slack also keeps the next
     * alarm from being merged with one still ringing or snoozed. */
    public static final long SEND_AHEAD_MS = 20 * 60 * 60 * 1000L;
    private static final long MINUTE_MS = 60 * 1000L;

    /* Tick of the day (0 = centre of the Cock hour, dusk) for the
     * start or the centre (bell) of the hour. */
    public static int targetTick(int hourNum, int point) {
        int t = hourNum * Hour.TICKS_PER_HOUR
            - (point == AT_START ? Hour.TICKS_PER_HOUR / 2 : 0);
        return (t + Hour.TICKS_PER_DAY) % Hour.TICKS_PER_DAY;
    }

    /* First moment strictly after now at which the clock shows the tick. */
    public static long nextOccurrence(IntervalProvider provider, long now, int tick) {
        final int T = Hour.TICKS_PER_INTERVAL;
        final boolean wantDay = tick >= T;
        final int inInterval = tick % T;
        ThreeIntervals around = provider.getIntervalsForTimestamp(now);
        for (int i = 0; i < 4; i++) {
            final long[] tr = around.getTransitions();
            final long at = ChimeLogic.timeOfTick(tr,
                    around.isDay() == wantDay ? inInterval : T + inInterval);
            if (at > now)
                return at;
            around = provider.getIntervalsForTimestamp(tr[2]);
        }
        throw new IllegalStateException("no occurrence of tick " + tick);
    }

    /* One alarm of the user's list: the days of the week it rings on
     * and its moment - an hour of the clock (start or bell) or a named
     * morning moment of the sun - and how many minutes before or after
     * that moment it rings. */
    public static class Spec {
        public static final int EVERY_DAY = 127;
        public static final String HOUR = "hour";
        public static final int MAX_OFFSET = 12 * 60;
        public final int days; // bit 0 Monday ... bit 6 Sunday
        public final String event;
        public final int hour, point;
        public final int offset; // minutes: below zero before the moment, above zero after it

        public Spec(int days, String event, int hour, int point) {
            this(days, event, hour, point, 0);
        }

        public Spec(int days, String event, int hour, int point, int offset) {
            this.days = days & EVERY_DAY;
            this.event = event;
            this.hour = hour;
            this.point = point;
            this.offset = Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, offset));
        }
    }

    /* The list as one settings string: "days,event,hour,point[,offset];..." */
    public static List<Spec> parseSpecs(String text) {
        final List<Spec> out = new ArrayList<>();
        if (text == null)
            return out;
        for (String item : text.split(";")) {
            final String[] f = item.trim().split(",");
            if (f.length < 4 || f.length > 5 || !f[1].matches("[a-z]+"))
                continue;
            try {
                final int days = Integer.parseInt(f[0]), hour = Integer.parseInt(f[2]),
                      point = Integer.parseInt(f[3]),
                      offset = f.length == 5 ? Integer.parseInt(f[4]) : 0;
                if (days > 0 && days <= Spec.EVERY_DAY && hour >= 0 && hour < Hour.Glyphs.length
                        && (point == AT_START || point == AT_CENTRE)
                        && Math.abs(offset) <= Spec.MAX_OFFSET)
                    out.add(new Spec(days, f[1], hour, point, offset));
            } catch (NumberFormatException e) {
                // a damaged entry: skip it
            }
        }
        return out;
    }

    public static String formatSpecs(List<Spec> specs) {
        final StringBuilder out = new StringBuilder();
        for (Spec s : specs) {
            if (out.length() > 0)
                out.append(';');
            out.append(s.days).append(',').append(s.event).append(',')
                .append(s.hour).append(',').append(s.point);
            if (s.offset != 0)
                out.append(',').append(s.offset);
        }
        return out.toString();
    }

    /* The next time the alarm's moment comes after the given time, any
     * day of the week; 0 if it does not come. */
    public interface Moments {
        long next(Spec spec, long after);
    }

    /* The next time the alarm is due on one of its days, to the minute;
     * 0 if never in the coming days.  The alarm rings its offset before
     * or after the moment, and the day is the one it rings on. */
    public static long nextOnDays(Moments moments, Spec spec, long now, TimeZone zone) {
        final long shift = spec.offset * MINUTE_MS;
        long at = now - shift; // the moment whose alarm is still ahead
        for (int i = 0; i < 10; i++) {
            at = moments.next(spec, at);
            if (at <= 0)
                return 0;
            final long ring = roundToMinute(at + shift);
            if (onDay(spec.days, ring, zone))
                return ring;
        }
        return 0;
    }

    public static boolean onDay(int days, long timestamp, TimeZone zone) {
        final Calendar c = Calendar.getInstance(zone);
        c.setTimeInMillis(timestamp);
        return (days >> ((c.get(Calendar.DAY_OF_WEEK) + 5) % 7) & 1) != 0;
    }

    public static long roundToMinute(long timestamp) {
        return (timestamp + MINUTE_MS / 2) / MINUTE_MS * MINUTE_MS;
    }

    /* What the system's next alarm tells about ours: it is the next
     * one, an earlier alarm stands in front of it, or it is not there. */
    public static final int NEXT_OURS = 0, NEXT_HIDDEN = 1, NEXT_GONE = 2;

    public static int watch(long sentAt, long nextAt) {
        if (nextAt > 0 && Math.abs(nextAt - sentAt) < MINUTE_MS)
            return NEXT_OURS;
        return nextAt > 0 && nextAt < sentAt ? NEXT_HIDDEN : NEXT_GONE;
    }

    /* An alarm switched off by hand this close before its time: the
     * user is up already.  Earlier than that it says nothing of the
     * kind - the user may have decided to sleep longer. */
    public static final long UP_EARLY_MS = 3 * 60 * MINUTE_MS;

    public static boolean upEarly(long now, long sentAt, long upEarlyMs) {
        return now < sentAt - MINUTE_MS && now >= sentAt - upEarlyMs;
    }

    /* target is already rounded to the minute */
    public static boolean timeToSend(long now, long target) {
        return target - now > MINUTE_MS / 2 && target - now < SEND_AHEAD_MS;
    }

    private static final Pattern SPOTIFY_URI = Pattern.compile(
            "spotify:(playlist|album|track|artist):([a-zA-Z0-9]{22})(?![a-zA-Z0-9])");
    private static final Pattern SPOTIFY_LINK = Pattern.compile(
            "https?://open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?"
            + "(playlist|album|track|artist)/([a-zA-Z0-9]{22})(?![a-zA-Z0-9])");

    /* Spotify address ("spotify:playlist:<id>") found in a pasted or
     * shared text - a link or the address itself; null if there is none. */
    public static String spotifyAddress(String text) {
        if (text == null)
            return null;
        Matcher m = SPOTIFY_LINK.matcher(text);
        if (!m.find()) {
            m = SPOTIFY_URI.matcher(text);
            if (!m.find())
                return null;
        }
        return "spotify:" + m.group(1) + ":" + m.group(2);
    }

    /* The way Google Clock stores a Spotify item as an alarm sound;
     * null for no address (Clock then uses its default sound). */
    public static String clockRingtone(String spotifyAddress) {
        if (spotifyAddress == null || spotifyAddress.isEmpty())
            return null;
        return "MusicModelDelegate://1?mediaId=" + spotifyAddress.replace(":", "%3A");
    }
}
