package com.shipradar.signal.infrastructure;

import java.net.URI;

/** Text that strangers wrote. It is stored as text and never interpreted. */
final class UntrustedText {

    private static final int MAX_LENGTH = 300;
    private static final int MAX_LINK = 1000;

    private UntrustedText() {
    }

    /** One line without control or invisible characters, at most 300 long. */
    static String clean(String text) {
        String line = text.replaceAll("[\\p{C}\\s]+", " ").strip();
        return line.length() <= MAX_LENGTH ? line : line.substring(0, MAX_LENGTH - 1) + "…";
    }

    /** The link when it is http or https, otherwise null. This rules out javascript: links. */
    static String link(String text) {
        try {
            URI uri = URI.create(text.strip());
            boolean web = "https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme());
            return web && uri.getHost() != null && text.length() <= MAX_LINK ? uri.toString() : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
