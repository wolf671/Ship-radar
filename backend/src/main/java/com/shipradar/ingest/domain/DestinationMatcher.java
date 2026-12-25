package com.shipradar.ingest.domain;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Matches the destination text typed by the crew to a UN/LOCODE. Returns null rather than guessing. */
public final class DestinationMatcher {

    private final Map<String, String> locodeByText = new HashMap<>();

    /** @param aliases spellings per locode */
    public DestinationMatcher(Map<String, List<String>> aliases) {
        aliases.forEach((locode, spellings) -> {
            locodeByText.put(locode, locode);
            spellings.forEach(spelling -> locodeByText.put(compact(spelling), locode));
        });
    }

    public String match(String destination) {
        // "A<>B" is a ferry line between both ports, so it names no single destination
        if (destination == null || destination.contains("<>")) {
            return null;
        }
        // "FISKV>FINLI" gives departure and destination, so the last part counts
        return locodeByText.get(compact(destination.substring(destination.lastIndexOf('>') + 1)));
    }

    private static String compact(String text) {
        return text.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }
}
