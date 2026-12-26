package com.quantumclk.erp.pms.rooms;

import java.util.Optional;
import java.util.UUID;

/**
 * The room archive guard (D-239, D-464). Any module or later unit that needs a room to stay (a future stay or booking,
 * an OTA mapping, a published web page) registers a bean; archiving asks every one. Empty = no objection.
 */
@FunctionalInterface
public interface RoomUsageCheck {
    /** @return why this room can't be archived now, in words an admin understands; empty if it can. */
    Optional<String> reasonNotToArchive(UUID roomId);
}
