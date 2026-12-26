package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.internal.RoomDtos.BulkRequest;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.Reason;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.RoomEdit;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.RoomView;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.SetupRequest;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.SetupResult;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.SetupStatus;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.HistoryEntry;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.StatusChange;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.StatusSummary;
import com.quantumclk.erp.pms.shared.Actor;
import com.quantumclk.erp.pms.shared.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** /api/v1/rooms: the guided setup (D-463), the room list, bulk add, edit, archive, restore (rooms.read / rooms.configure, D-465); room status changes, history and summary (2.3-M3). */
@RestController
class RoomsController {
    private final RoomService rooms;
    private final StatusService status;

    RoomsController(RoomService rooms, StatusService status) {
        this.rooms = rooms;
        this.status = status;
    }

    @GetMapping("/api/v1/rooms/setup-status")
    @PreAuthorize("hasAuthority('PERM_rooms.read')")
    SetupStatus setupStatus() {
        return rooms.setupStatus();
    }

    @PostMapping("/api/v1/rooms/setup")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    SetupResult setup(Authentication auth, @RequestHeader("Idempotency-Key") UUID key, @RequestBody SetupRequest body) {
        return rooms.setup(Actor.of(auth), key, body);
    }

    @GetMapping("/api/v1/rooms")
    @PreAuthorize("hasAuthority('PERM_rooms.read')")
    List<RoomView> list() {
        return rooms.list();
    }

    /** {@code ?dryRun=true}: 200 with every problem, nothing saved. Otherwise 201 {created}; needs an Idempotency-Key. */
    @PostMapping("/api/v1/rooms/bulk")
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    ResponseEntity<?> bulk(Authentication auth, @RequestHeader(value = "Idempotency-Key", required = false) UUID key,
                           @RequestParam(defaultValue = "false") boolean dryRun, @RequestBody BulkRequest body) {
        if (dryRun) return ResponseEntity.ok(rooms.dryRun(body));
        if (key == null) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Header Idempotency-Key is required.", Map.of());
        return ResponseEntity.status(HttpStatus.CREATED).body(rooms.bulk(Actor.of(auth), key, body));
    }

    @PutMapping("/api/v1/rooms/{id}")
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    RoomView update(Authentication auth, @PathVariable UUID id, @RequestBody RoomEdit body) {
        return rooms.update(Actor.of(auth), id, body);
    }

    @PostMapping("/api/v1/rooms/{id}/archive")
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    RoomView archive(Authentication auth, @PathVariable UUID id, @RequestBody(required = false) Reason body) {
        return rooms.archive(Actor.of(auth), id, body == null ? null : body.reason());
    }

    @PostMapping("/api/v1/rooms/{id}/restore")
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    RoomView restore(Authentication auth, @PathVariable UUID id, @RequestBody(required = false) Reason body) {
        return rooms.restore(Actor.of(auth), id, body == null ? null : body.reason());
    }

    // ---- status (2.3-M3, D-467…D-470): the rule table decides which change each permission may make

    @PostMapping("/api/v1/rooms/{id}/status")
    @PreAuthorize("hasAnyAuthority('PERM_housekeeping.tasks_complete', 'PERM_housekeeping.inspect', 'PERM_rooms.status_update', 'PERM_rooms.status_override')")
    RoomView changeStatus(Authentication auth, @PathVariable UUID id, @RequestBody StatusChange body) {
        return status.change(Actor.of(auth), id, body);
    }

    @GetMapping("/api/v1/rooms/{id}/status-history")
    @PreAuthorize("hasAuthority('PERM_rooms.read')")
    List<HistoryEntry> history(@PathVariable UUID id, @RequestParam(defaultValue = "50") int limit) {
        return status.history(id, limit);
    }

    @GetMapping("/api/v1/rooms/status-summary")
    @PreAuthorize("hasAuthority('PERM_rooms.read')")
    StatusSummary summary() {
        return status.summary();
    }
}
