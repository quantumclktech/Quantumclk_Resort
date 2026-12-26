package com.quantumclk.erp.pms.rooms.internal;

import java.util.List;
import java.util.UUID;

/** Request and response bodies of the room master API (docs/04-modules/rooms.md, api.md §rooms). */
public final class RoomDtos {
    private RoomDtos() {}

    // ---- guided setup (D-463): refs tie the parts of one save together before anything has an id ----
    public record NamedIn(String ref, String name) {}
    public record TypeIn(String ref, String name, String categoryRef, String bedConfig, Integer baseOccupancy, Integer maxAdults,
                         Integer maxChildren, Integer maxOccupancy, Boolean extraBedAllowed, Integer plannedRooms) {}
    public record RoomIn(String number, String typeRef, String zoneRef, String floor, List<String> featureRefs) {}
    public record SetupRequest(List<NamedIn> categories, List<TypeIn> types, List<NamedIn> zones, List<NamedIn> features,
                               List<RoomIn> rooms) {}
    public record SetupResult(int categories, int types, int zones, int features, int rooms) {}
    public record TypeStatus(UUID id, String code, String name, int activeRooms, Integer plannedRooms) {}
    public record SetupStatus(boolean empty, int rooms, List<TypeStatus> types) {}

    // ---- rooms ----
    public record FeatureRef(UUID id, String code, String name) {}
    /**
     * {@code status} is the record (ACTIVE/ARCHIVED, M2); {@code roomStatus} the overall status code (READY, VD …, M3).
     * {@code allowedChanges}: the housekeeping changes the caller may make now (the web never decides on its own).
     */
    public record RoomView(UUID id, String number, UUID roomTypeId, String roomTypeCode, String roomTypeName, UUID zoneId,
                           String zoneName, String floor, List<FeatureRef> features, boolean accessible, String notes,
                           String status, int version, String occupancy, String housekeeping, String service, String roomStatus,
                           int statusVersion, List<AllowedChange> allowedChanges,
                           /** last day of the room's running block (2.3-M4); null when not blocked */ java.time.LocalDate blockedUntil) {}
    public record AllowedChange(String to, boolean reasonRequired) {}

    // ---- status (2.3-M3) ----
    public record StatusChange(String dimension, String to, String reasonCode, String note, Integer expectedVersion) {}
    public record HistoryEntry(UUID id, String dimension, String from, String to, String derivedBefore, String derivedAfter,
                               String source, boolean override, String reasonCode, String note, String actor, java.time.Instant at) {}
    public record StatusSummary(int total, java.util.Map<String, Integer> counts) {}
    public record BulkRequest(UUID roomTypeId, UUID zoneId, String floor, List<UUID> featureIds, List<String> numbers) {}
    public record Problem(String number, String reason) {}
    public record DryRun(boolean ok, List<Problem> problems) {}
    public record BulkResult(int created) {}
    public record RoomEdit(String number, UUID roomTypeId, UUID zoneId, String floor, List<UUID> featureIds, Boolean accessible,
                           String notes, Integer version) {}
    public record Reason(String reason) {}

    // ---- the lists: categories, zones, features (same shape) and room types ----
    public record NamedView(UUID id, String code, String name, int sort, String status, int version) {}
    public record NamedEdit(String name, String code, Integer sort, Integer version) {}
    public record TypeView(UUID id, String code, String name, UUID categoryId, String categoryName, String bedConfig,
                           int baseOccupancy, int maxAdults, int maxChildren, int maxOccupancy, boolean extraBedAllowed,
                           Integer plannedRooms, int activeRooms, int sort, String status, int version) {}
    public record TypeEdit(String name, String code, UUID categoryId, String bedConfig, Integer baseOccupancy, Integer maxAdults,
                           Integer maxChildren, Integer maxOccupancy, Boolean extraBedAllowed, Integer plannedRooms, Integer sort,
                           Integer version) {}
}
