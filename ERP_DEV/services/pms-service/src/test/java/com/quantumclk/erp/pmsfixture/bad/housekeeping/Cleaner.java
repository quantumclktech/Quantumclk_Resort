package com.quantumclk.erp.pmsfixture.bad.housekeeping;

import com.quantumclk.erp.pmsfixture.bad.rooms.internal.RoomRepo;

/** Fixture: another module reaches into rooms' internals. Must fail the module rule. */
public class Cleaner {
    public int work() { return new RoomRepo().count("SUITE"); }
}
