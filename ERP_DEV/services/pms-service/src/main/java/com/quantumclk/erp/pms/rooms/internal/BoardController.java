package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.internal.BoardDtos.BlocksSummary;
import com.quantumclk.erp.pms.rooms.internal.BoardDtos.Board;
import com.quantumclk.erp.pms.rooms.internal.BoardDtos.InspectionQueue;
import com.quantumclk.erp.pms.rooms.internal.BoardDtos.PhoneRoom;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

/**
 * The room board and housekeeping reads (2.3-M5 plan §3.1–§3.4; D-478…D-481). Status changes still go through
 * {@code POST /api/v1/rooms/{id}/status} (M3).
 */
@RestController
class BoardController {
    private final BoardService board;
    private final BoardStream stream;

    BoardController(BoardService board, BoardStream stream) {
        this.board = board;
        this.stream = stream;
    }

    @GetMapping("/api/v1/rooms/board")
    @PreAuthorize("hasAuthority('PERM_rooms.read')")
    Board board(@RequestParam(required = false) UUID zoneId, @RequestParam(required = false) String floor,
                @RequestParam(required = false) UUID roomTypeId, @RequestParam(required = false) String roomStatus) {
        return board.board(zoneId, floor, roomTypeId, roomStatus);
    }

    /** Live changes as server-sent events (D-479); the phone view gets phone fields only. */
    @GetMapping(path = "/api/v1/rooms/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasAnyAuthority('PERM_rooms.read', 'PERM_housekeeping.tasks_read_own')")
    SseEmitter stream(Authentication auth) {
        return stream.open(auth);
    }

    @GetMapping("/api/v1/rooms/{id}/blocks-summary")
    @PreAuthorize("hasAuthority('PERM_rooms.read')")
    BlocksSummary blocksSummary(@PathVariable UUID id) {
        return board.blocksSummary(id);
    }

    @GetMapping("/api/v1/housekeeping/inspection-queue")
    @PreAuthorize("hasAuthority('PERM_housekeeping.inspect')")
    InspectionQueue inspectionQueue() {
        return board.inspectionQueue();
    }

    @GetMapping("/api/v1/housekeeping/rooms")
    @PreAuthorize("hasAnyAuthority('PERM_housekeeping.tasks_read_own', 'PERM_housekeeping.tasks_complete')")
    List<PhoneRoom> phoneRooms() {
        return board.phoneRooms();
    }
}
