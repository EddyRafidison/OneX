package com.onex.app;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Converts persisted UTC timestamps to the device's current local time only for display. */
final class NotificationDateFormatter {
    private NotificationDateFormatter() { }

    static String formatLocal(String utc, Locale locale) {
        if (utc == null || utc.trim().isEmpty()) return "";
        SimpleDateFormat parser = new SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        parser.setLenient(false);
        parser.setTimeZone(TimeZone.getTimeZone("UTC"));
        ParsePosition position = new ParsePosition(0);
        Date date = parser.parse(utc.trim(), position);
        if (date == null || position.getIndex() != utc.trim().length()) return "";
        SimpleDateFormat formatter = new SimpleDateFormat("d MMM, HH:mm", locale);
        return formatter.format(date);
    }
}
