// -*- Mode: Java; tab-width: 4; indent-tabs-mode: nil; -*-
// vim: et ts=4 sts=4 sw=4 syntax=java
package com.aragaer.jtt.astronomy;

import java.util.Calendar;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

import com.luckycatlabs.sunrisesunset.Zenith;
import com.luckycatlabs.sunrisesunset.calculator.SolarEventCalculator;
import com.luckycatlabs.sunrisesunset.dto.Location;

/* Morning moments named by how deep the sun is below the horizon:
 * the same ladder the main screen shows, computed the same way. */
public class MorningSun {
    public static final String ASTRO = "astro", NAUTICAL = "naut", EDO = "edo",
           CIVIL = "civil", SUNRISE = "sunrise";

    /* Degrees below the horizon; negative if the name is not one of ours. */
    public static double depression(String event) {
        if (ASTRO.equals(event))
            return 18;
        if (NAUTICAL.equals(event))
            return 12;
        if (EDO.equals(event))
            return 7.3611;
        if (CIVIL.equals(event))
            return 6;
        if (SUNRISE.equals(event))
            return 0.833333;
        return -1;
    }

    /* The first such morning moment strictly after now.  0 if the sun
     * does not get that deep in the coming days (northern summer). */
    public static long next(float latitude, float longitude, double depression, long now) {
        final SolarEventCalculator calc = new SolarEventCalculator(
                new Location(latitude, longitude),
                fixedZone((int) TimeUnit.HOURS.toMillis(Math.round(longitude / 15))));
        final Zenith zenith = new Zenith(90 + depression);
        final Calendar day = Calendar.getInstance();
        day.setTimeInMillis(now);
        for (int i = 0; i < 3; i++) {
            final Calendar at = calc.computeSunriseCalendar(zenith, (Calendar) day.clone());
            if (at != null && at.getTimeInMillis() > now)
                return at.getTimeInMillis();
            day.add(Calendar.DATE, 1);
        }
        return 0;
    }

    private static TimeZone fixedZone(int offsetMillis) {
        for (String name : TimeZone.getAvailableIDs(offsetMillis)) {
            final TimeZone zone = TimeZone.getTimeZone(name);
            if (!zone.useDaylightTime())
                return zone;
        }
        return TimeZone.getDefault();
    }
}
