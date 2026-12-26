package com.quantumclk.erp.pms.rooms;

/**
 * A room's overall status code (2.3 plan §4.2, 2.3-M3 plan §3.2, D-467), worked out from its three parts by
 * {@link #derive}. The API, the screens and the events all use this one function, so they never disagree.
 */
public enum RoomStatus {
    /** Can be given to a guest: vacant, in service, inspected (or clean when inspection is off). */
    READY,
    /** Vacant, clean, waiting for inspection. */
    VC,
    /** Vacant, dirty or being cleaned. */
    VD,
    /** Occupied, clean. */
    OC,
    /** Occupied, dirty or being cleaned. */
    OD,
    /** Out of service: stays in stock but can't be assigned (blocks, 2.3-M4). */
    OOS,
    /** Out of order: taken out of stock for the block's dates (2.3-M4). */
    OOO;

    public enum Occupancy { VACANT, OCCUPIED }

    public enum Housekeeping { DIRTY, CLEANING, CLEAN, INSPECTED }

    public enum Service { IN_SERVICE, OUT_OF_SERVICE, OUT_OF_ORDER }

    public enum Dimension { OCCUPANCY, HOUSEKEEPING, SERVICE }

    public static RoomStatus derive(Occupancy occupancy, Housekeeping housekeeping, Service service, boolean inspectionRequired) {
        if (service == Service.OUT_OF_ORDER) return OOO;
        if (service == Service.OUT_OF_SERVICE) return OOS;
        boolean dirty = housekeeping == Housekeeping.DIRTY || housekeeping == Housekeeping.CLEANING;
        if (occupancy == Occupancy.OCCUPIED) return dirty ? OD : OC;
        if (dirty) return VD;
        if (housekeeping == Housekeeping.INSPECTED || !inspectionRequired) return READY;
        return VC;
    }
}
