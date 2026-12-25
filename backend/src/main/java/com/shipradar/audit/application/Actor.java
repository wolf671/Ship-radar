package com.shipradar.audit.application;

/** Who is acting. Transactions started inside {@link #runAs} are audited under that name. */
public final class Actor {

    public static final String SYSTEM = "system";

    private static final ScopedValue<String> CURRENT = ScopedValue.newInstance();

    private Actor() {
    }

    public static String current() {
        return CURRENT.orElse(SYSTEM);
    }

    public static void runAs(String actor, Runnable work) {
        ScopedValue.where(CURRENT, actor).run(work);
    }
}
