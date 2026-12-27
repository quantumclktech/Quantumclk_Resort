package com.quantumclk.erp.pms.rooms.internal;

import java.util.UUID;

/**
 * A room's board tile may have changed (2.3-M5, D-479). Published inside the change's transaction; {@link BoardStream}
 * sends it to open boards only after commit. {@code roomId} null = many rooms changed (setup, bulk add, a type or zone
 * renamed): boards reload.
 */
record RoomChanged(UUID roomId) {}
