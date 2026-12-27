package com.quantumclk.erp.pms.rooms.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Request and response shapes of /api/v1/room-blocks (2.3-M4 plan §3.4). Dates as text so a bad one is a field error. */
final class BlockDtos {
    private BlockDtos() {
    }

    record NewBlock(UUID roomId, String kind, String from, String to, String reasonCode, String note) {
    }

    record Extend(String to, Integer version) {
    }

    record EndBlock(String reason, Integer version) {
    }

    record BlockView(UUID id, UUID roomId, String number, UUID roomTypeId, String roomTypeName, String kind, LocalDate from,
                     LocalDate to, String reasonCode, String note, String state, String createdBy, Instant createdAt,
                     String endedBy, Instant endedAt, String endReason, boolean waitingForJob, int version) {
    }

    record JobView(Instant lastRunAt, int activated, int released, String lastError) {
    }
}
