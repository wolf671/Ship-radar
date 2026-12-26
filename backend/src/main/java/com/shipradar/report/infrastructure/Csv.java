package com.shipradar.report.infrastructure;

/** Text cells as in RFC 4180. */
final class Csv {

    private Csv() {
    }

    /**
     * Ships choose their own names, and a spreadsheet runs a cell like {@code =HYPERLINK(...)} as a formula. An
     * apostrophe in front makes it text.
     */
    static String text(String value) {
        String safe = !value.isEmpty() && "=+-@\t\r\n".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        return safe.chars().anyMatch(c -> ",\"\r\n;".indexOf(c) >= 0) ? "\"" + safe.replace("\"", "\"\"") + "\"" : safe;
    }
}
