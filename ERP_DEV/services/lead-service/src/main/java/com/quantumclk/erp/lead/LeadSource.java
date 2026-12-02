package com.quantumclk.erp.lead;

/** Where a lead came from. L0 creates WEBSITE leads only; staff enter the others from L1 (manual lead). */
public enum LeadSource {
    WEBSITE, PHONE, WALK_IN, WHATSAPP, EMAIL, AGENT
}
