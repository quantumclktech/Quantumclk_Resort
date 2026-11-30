package com.quantumclk.erp.lead;

/** What the inquiry is about; each type has its own required fields (D-207, 2.6a plan). */
public enum LeadType {
    /** Room stay: dates, room type and guests required. */
    STAY,
    /** Group or event: start date, headcount and event type required; end date optional. */
    GROUP_EVENT,
    /** Loyalty Membership interest: contact details only. */
    MEMBERSHIP,
    /** Any other question: a message is required. */
    GENERAL
}
