package com.quantumclk.erp.pms;

import java.util.Map;

/** RoomSetupTest's five-room setup body, for tests in other packages (2.3-M5 stream test). */
public final class RoomSetupFixture {
    private RoomSetupFixture() {}

    /** Rooms 101, 102, 103 (Premium Queen, Main building) and C1, C2 (Wooden Cottage, Cottage zone), floor 1. */
    public static Map<String, Object> fiveRooms() {
        return RoomSetupTest.setup(RoomSetupTest.twoTypesFiveRooms());
    }
}
