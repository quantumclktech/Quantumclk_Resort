package com.quantumclk.erp.pms.rooms;

import java.util.UUID;

/** What other pms modules may ask the rooms module (ADR-009 §3). Grows with M3–M7 and 2.1-A4. */
public interface RoomsApi {
    /** Active rooms of a room type now (stock for 2.1-A4 inventory). */
    int activeRooms(UUID roomTypeId);
}
