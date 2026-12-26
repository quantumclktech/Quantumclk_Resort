package com.quantumclk.erp.pms.rooms;

import static com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping.CLEAN;
import static com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping.CLEANING;
import static com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping.DIRTY;
import static com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping.INSPECTED;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.quantumclk.erp.pms.rooms.RoomStatus.Housekeeping;
import com.quantumclk.erp.pms.rooms.RoomStatus.Occupancy;
import com.quantumclk.erp.pms.rooms.RoomStatus.Service;

/** The overall status code (2.3-M3 plan §3.2, D-467): every one of the 48 combinations, written out independently. */
class RoomStatusTest {

    static RoomStatus expected(Occupancy o, Housekeeping h, Service s, boolean inspection) {
        if (s == Service.OUT_OF_ORDER) return RoomStatus.OOO;
        if (s == Service.OUT_OF_SERVICE) return RoomStatus.OOS;
        boolean dirty = h == DIRTY || h == CLEANING;
        if (o == Occupancy.OCCUPIED) return dirty ? RoomStatus.OD : RoomStatus.OC;
        if (dirty) return RoomStatus.VD;
        if (h == INSPECTED || !inspection) return RoomStatus.READY;
        return RoomStatus.VC;
    }

    @Test
    void everyCombination() {
        int n = 0;
        for (Occupancy o : Occupancy.values())
            for (Housekeeping h : Housekeeping.values())
                for (Service s : Service.values())
                    for (boolean inspection : new boolean[] {true, false}) {
                        assertThat(RoomStatus.derive(o, h, s, inspection)).as(o + " " + h + " " + s + " inspection=" + inspection)
                                .isEqualTo(expected(o, h, s, inspection));
                        n++;
                    }
        assertThat(n).isEqualTo(48);
    }

    @Test
    void theReadableCases() {
        assertThat(RoomStatus.derive(Occupancy.VACANT, CLEAN, Service.IN_SERVICE, true)).isEqualTo(RoomStatus.VC);
        assertThat(RoomStatus.derive(Occupancy.VACANT, CLEAN, Service.IN_SERVICE, false)).isEqualTo(RoomStatus.READY);
        assertThat(RoomStatus.derive(Occupancy.VACANT, INSPECTED, Service.OUT_OF_ORDER, true)).isEqualTo(RoomStatus.OOO);
        assertThat(RoomStatus.derive(Occupancy.OCCUPIED, INSPECTED, Service.IN_SERVICE, true)).isEqualTo(RoomStatus.OC);
    }
}
