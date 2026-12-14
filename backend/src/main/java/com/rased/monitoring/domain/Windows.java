package com.rased.monitoring.domain;

import java.time.Duration;

/** Writes a window the way an analyst reads it: "60 minutes", "24 hours". */
final class Windows {

    private Windows() {}

    static String describe(Duration window) {
        if (window.toMinutes() < 120 || window.toMinutesPart() != 0) {
            return window.toMinutes() + " minutes";
        }
        if (window.toHours() < 48 || window.toHoursPart() != 0) {
            return window.toHours() + " hours";
        }
        return window.toDays() + " days";
    }
}
