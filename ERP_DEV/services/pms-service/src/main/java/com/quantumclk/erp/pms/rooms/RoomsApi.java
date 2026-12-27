package com.quantumclk.erp.pms.rooms;

import com.quantumclk.erp.pms.shared.Actor;

import java.util.UUID;

/**
 * What other pms modules may ask the rooms module (ADR-009 §3, D-232). Calls join the caller's transaction, so a
 * front-office check-in changes the stay and the room together or not at all.
 */
public interface RoomsApi {
    /** Active rooms of a room type now (stock for 2.1-A4 inventory). */
    int activeRooms(java.util.UUID roomTypeId);

    /**
     * The guest moves in (2.3-M3 plan §3.3). The room must be READY unless {@code gmOverrideReason} is given (Q-064: the
     * caller has checked the GM's permission); an override is audited. Never for a room out of order or out of service.
     * Idempotent by {@code stayRef}: the same stay again returns the current state. Another stay in the room → 409
     * ROOM_OCCUPIED.
     */
    RoomState checkIn(UUID roomId, String stayRef, Actor actor, String gmOverrideReason);

    /**
     * The guest leaves: the room becomes VACANT and DIRTY, and housekeeping is asked to clean it (CleaningRequired
     * CHECKOUT). Idempotent by {@code stayRef}; a different stay → 409 STAY_MISMATCH.
     */
    RoomState checkOut(UUID roomId, String stayRef, Actor actor);

    /**
     * Out-of-order blocks still SCHEDULED or ACTIVE that touch {@code from..to} (both included). 2.1-A4 seeds
     * {@code inventory_day.out_of_service} from these when it creates the stock (2.3-M4 plan §3.6, D-473).
     */
    java.util.List<RoomBlock> openOutOfOrderBlocks(java.time.LocalDate from, java.time.LocalDate to);
}
