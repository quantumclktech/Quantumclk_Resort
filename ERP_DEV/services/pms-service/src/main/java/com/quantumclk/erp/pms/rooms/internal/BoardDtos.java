package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.internal.RoomDtos.AllowedChange;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Room board, drawer counts, inspection queue and phone list (2.3-M5 plan §3.1, §3.3, §3.4). */
final class BoardDtos {
    private BoardDtos() {}

    /** The next planned (SCHEDULED) block of a room. */
    record NextBlock(String kind, LocalDate from, LocalDate to) {}

    /** One room on the board; {@code allowedChanges} are the caller's own (M3 rule table). */
    record Tile(UUID id, String number, UUID roomTypeId, String roomTypeCode, String roomTypeName, UUID zoneId, String zoneName,
                String floor, String roomStatus, String occupancy, String housekeeping, String service, int statusVersion,
                List<AllowedChange> allowedChanges, LocalDate blockedUntil, Instant since, NextBlock nextBlock) {}

    /** {@code total} and {@code counts} cover the rooms after the zone, type and floor filters, before the status filter. */
    record Board(int total, Map<String, Integer> counts, List<Tile> rooms) {}

    /** Blocks of one room (D-240): not cancelled and touching the last 30 / 90 days, and planned ones still to come. */
    record BlocksSummary(int last30, int last90, int upcoming) {}

    record QueueRow(UUID id, String number, String roomTypeName, String zoneName, String floor, Instant since, String cleanedBy,
                    int statusVersion) {}

    record InspectionQueue(boolean inspectionRequired, List<QueueRow> rooms) {}

    /** The housekeeper's view of a room: no guest data (ADR-007 §3). {@code listed} = still needs cleaning. */
    record PhoneRoom(UUID id, String number, String roomTypeName, String zoneName, String floor, String housekeeping,
                     boolean occupied, int statusVersion, boolean listed) {}
}
