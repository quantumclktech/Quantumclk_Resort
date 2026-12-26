package com.quantumclk.erp.pms.rooms;

/**
 * Development data (2.3-M2 plan §3.8, D-464): with {@code PMS_DEV_SEED=true} an empty pms_db gets the D-152 room mix
 * with made-up numbers at start-up, for local work and E2E. Off by default, so a real resort starts empty and sees the
 * guided setup. Never touches a database that already has rooms or room types.
 */
public interface RoomsDevSeed {
    boolean enabled();

    /** @return true if it seeded; false if rooms or room types were already there. */
    boolean seedIfEmpty();
}
