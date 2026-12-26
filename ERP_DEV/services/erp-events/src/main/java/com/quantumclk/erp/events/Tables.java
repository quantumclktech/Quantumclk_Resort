package com.quantumclk.erp.events;

import java.util.regex.Pattern;

/** Table names, with the optional schema from {@code erp.events.schema} (checked: it goes into SQL text). */
record Tables(String outbox, String processed) {
    private static final Pattern NAME = Pattern.compile("[a-z_][a-z0-9_]*");

    static Tables in(String schema) {
        if (schema == null || schema.isBlank()) return new Tables("outbox_event", "processed_event");
        if (!NAME.matcher(schema).matches()) throw new IllegalArgumentException("erp.events.schema is not a plain name: " + schema);
        return new Tables(schema + ".outbox_event", schema + ".processed_event");
    }
}
