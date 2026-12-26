package com.quantumclk.erp.pmsfixture.good.housekeeping;

import com.quantumclk.erp.pmsfixture.good.rooms.RoomsApi;

/** Fixture: another module uses rooms only through RoomsApi. Allowed. */
public class Cleaner {
    private final RoomsApi rooms;
    public Cleaner(RoomsApi rooms) { this.rooms = rooms; }
    public int work() { return rooms.activeRooms("SUITE"); }
}
