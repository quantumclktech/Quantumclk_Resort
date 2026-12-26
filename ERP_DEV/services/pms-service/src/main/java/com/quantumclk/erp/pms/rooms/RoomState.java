package com.quantumclk.erp.pms.rooms;

import java.util.UUID;

/** A room's status as other modules see it (front office, 2.4). */
public record RoomState(UUID roomId, String number, RoomStatus.Occupancy occupancy, RoomStatus.Housekeeping housekeeping,
                        RoomStatus.Service service, RoomStatus status, int statusVersion) {
}
