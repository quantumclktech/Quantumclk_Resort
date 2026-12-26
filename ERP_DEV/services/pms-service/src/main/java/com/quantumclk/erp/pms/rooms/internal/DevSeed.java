package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.RoomsDevSeed;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.NamedIn;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.RoomIn;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.SetupRequest;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.TypeIn;
import com.quantumclk.erp.pms.shared.Actor;
import com.quantumclk.erp.pms.shared.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The dev seed: the D-152 mix (Premium Queen 14, Premium Twin 5, Suite 1, Wooden Cottage 12, Private Pool Cottage 4;
 * four categories) saved through the same setup path as the wizard, so it gets the same checks, audit rows and events.
 * <b>The room numbers are made up</b> (the client's list is Q-058); guest numbers are the website's values (Q-063).
 */
@Component
class DevSeed implements RoomsDevSeed, ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DevSeed.class);
    private static final Actor SEED = new Actor("system:dev-seed", "Dev seed (PMS_DEV_SEED)");

    private final RoomService rooms;
    private final boolean enabled;

    DevSeed(RoomService rooms, @Value("${erp.pms.dev-seed:false}") boolean enabled) {
        this.rooms = rooms;
        this.enabled = enabled;
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (enabled && seedIfEmpty()) log.warn("PMS_DEV_SEED=true: loaded 36 DEV rooms with made-up numbers. Never set it in production.");
    }

    @Override
    public boolean seedIfEmpty() {
        if (!rooms.setupStatus().empty()) return false;
        try {
            rooms.setup(SEED, UUID.randomUUID(), request());
            return true;
        } catch (ApiException e) {
            if ("SETUP_DONE".equals(e.code)) return false;   // another instance seeded first
            throw e;
        }
    }

    static SetupRequest request() {
        List<NamedIn> categories = List.of(new NamedIn("premium", "Premium"), new NamedIn("suite", "Suite"),
                new NamedIn("cottage", "Wooden Cottage"), new NamedIn("pool", "Private Pool Cottage"));
        List<TypeIn> types = List.of(
                type("pq", "Premium Queen", "premium", "1 queen bed", 14),
                type("pt", "Premium Twin", "premium", "2 single beds", 5),
                type("su", "Suite", "suite", null, 1),
                type("wc", "Wooden Cottage", "cottage", null, 12),
                type("pp", "Private Pool Cottage", "pool", null, 4));
        List<NamedIn> zones = List.of(new NamedIn("main", "Main building"), new NamedIn("cottages", "Cottage zone"));
        List<NamedIn> features = List.of(new NamedIn("pool", "Private pool"));
        List<RoomIn> list = new ArrayList<>();
        range(list, "", 101, 14, "pq", "main", "1", List.of());
        range(list, "", 201, 5, "pt", "main", "2", List.of());
        range(list, "", 301, 1, "su", "main", "3", List.of());
        range(list, "C", 1, 12, "wc", "cottages", null, List.of());
        range(list, "PV", 1, 4, "pp", "cottages", null, List.of("pool"));
        return new SetupRequest(categories, types, zones, features, list);
    }

    private static TypeIn type(String ref, String name, String category, String beds, int planned) {
        return new TypeIn(ref, name, category, beds, 2, 2, 1, 3, true, planned);
    }

    private static void range(List<RoomIn> out, String prefix, int first, int count, String type, String zone, String floor,
                              List<String> features) {
        for (int i = 0; i < count; i++) out.add(new RoomIn(prefix + (first + i), type, zone, floor, features));
    }
}
