package com.quantumclk.erp.lead.portal;

import java.util.Map;

/** A website inquiry with wrong or missing fields → 400 VALIDATION_FAILED with a message per field. */
public class InquiryValidationException extends RuntimeException {

    private final Map<String, String> fields;

    public InquiryValidationException(Map<String, String> fields) {
        super("Inquiry has invalid fields: " + fields.keySet());
        this.fields = Map.copyOf(fields);
    }

    public Map<String, String> fields() {
        return fields;
    }
}
