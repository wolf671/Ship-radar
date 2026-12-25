package com.shipradar.signal.domain;

import java.util.List;
import java.util.Locale;

/** How severe each kind of signal is, from 0 to 1. */
public final class Severity {

    private static final List<String> NEWS_WORDS =
            List.of("strike", "attack", "closure", "congestion", "storm", "delay");

    private Severity() {
    }

    /** @param waveHeight highest waves of the next 24 hours in metres: 0 up to 2 metres, 1 from 6 */
    public static double weather(double waveHeight) {
        return clamp((waveHeight - 2) / 4);
    }

    /** @param alertLevel of GDACS: Green, Orange or Red */
    public static double disaster(String alertLevel) {
        return switch (alertLevel.toLowerCase(Locale.ROOT)) {
            case "red" -> 1.0;
            case "orange" -> 0.6;
            case "green" -> 0.2;
            default -> throw new IllegalArgumentException("Unknown alert level");
        };
    }

    /** By keyword, for while ml is down. The same words as in ml/app/llm/news.py. */
    public static double news(String title) {
        String text = title.toLowerCase(Locale.ROOT);
        return NEWS_WORDS.stream().anyMatch(text::contains) ? 0.3 : 0.1;
    }

    /**
     * How far traffic is below normal: 0 without a drop, 1 from a drop by half. The last 4 weeks show a sudden drop. A
     * disruption that lasts longer becomes part of them, so the same weeks of last year count too.
     *
     * @param lastYear null when unknown
     */
    public static double chokepoint(double last7Days, double last28Days, Double lastYear) {
        return Math.max(drop(last7Days, last28Days), lastYear == null ? 0 : drop(last7Days, lastYear));
    }

    private static double drop(double now, double normal) {
        return normal <= 0 ? 0 : clamp((normal - now) / normal / 0.5);
    }

    /** @param usual 90th percentile of the last 7 days, null without history */
    public static double congestion(int waiting, Double usual) {
        return clamp(waiting / Math.max(3, usual == null ? 0 : usual));
    }

    private static double clamp(double value) {
        return Math.clamp(value, 0, 1);
    }
}
