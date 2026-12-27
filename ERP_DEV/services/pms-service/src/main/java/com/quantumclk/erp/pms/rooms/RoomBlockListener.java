package com.quantumclk.erp.pms.rooms;

import java.time.LocalDate;

/**
 * The room-stock hook (2.3-M4 plan §3.6, D-473). Called inside the block's transaction; throwing an
 * {@code ApiException} (for example 409 SOLD_OUT with the dates) undoes the whole block. M4 registers none: 2.1-A4 adds
 * the stock listener ({@code inventory_day.out_of_service}), 2.1-A5 / 2.4 the "needs reassignment" listener.
 */
public interface RoomBlockListener {
    /** A block was made (planned or starting today). */
    default void onBlocked(RoomBlock block) {
    }

    /** A planned or running block now ends later; {@code oldTo} was its last day before. */
    default void onExtended(RoomBlock block, LocalDate oldTo) {
    }

    /** A block was released (early or after its last day) or cancelled; see {@link RoomBlock#freedFrom()}. */
    default void onUnblocked(RoomBlock block) {
    }
}
