/**
 * pms module <b>rooms</b> (ADR-009 §2, schema `rooms`). Room master: categories, types, zones, features, rooms; later the status engine and blocks (2.3). Built from 2.3-M2.
 * <p>Other modules use only this root package (the module's {@code *Api} interfaces and value types); everything else
 * goes in {@code rooms.internal} (ADR-009 §3).
 */
package com.quantumclk.erp.pms.rooms;
