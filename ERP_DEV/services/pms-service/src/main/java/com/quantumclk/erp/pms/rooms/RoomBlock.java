package com.quantumclk.erp.pms.rooms;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A room block as other modules see it (2.3-M4, D-472). {@code from}/{@code to} are resort dates, both included.
 * {@code freedFrom} is set once the block ends: the first date the room is free again (stock is given back from it).
 */
public record RoomBlock(UUID id, UUID roomId, UUID roomTypeId, String number, String kind, LocalDate from, LocalDate to,
                        String state, LocalDate freedFrom) {
}
