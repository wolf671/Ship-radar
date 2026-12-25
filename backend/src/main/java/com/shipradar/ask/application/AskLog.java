package com.shipradar.ask.application;

/** Keeps every question with its SQL. */
public interface AskLog {

    /** @param sql as generated, null without any @param rows null when the query did not run */
    record Entry(String question, String sql, String outcome, String provider, Integer rows) {
    }

    void write(Entry entry);
}
