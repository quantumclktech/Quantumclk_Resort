package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.internal.BlockDtos.BlockView;
import com.quantumclk.erp.pms.rooms.internal.BlockDtos.EndBlock;
import com.quantumclk.erp.pms.rooms.internal.BlockDtos.Extend;
import com.quantumclk.erp.pms.rooms.internal.BlockDtos.JobView;
import com.quantumclk.erp.pms.rooms.internal.BlockDtos.NewBlock;
import com.quantumclk.erp.pms.shared.Actor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** /api/v1/room-blocks: out-of-order and out-of-service blocks (2.3-M4 plan §3.4; D-472…D-476). rooms.read / rooms.block. */
@RestController
class RoomBlocksController {
    private final BlockService blocks;
    private final BlockJob job;

    RoomBlocksController(BlockService blocks, BlockJob job) {
        this.blocks = blocks;
        this.job = job;
    }

    /** Planned and running blocks by default; {@code state=ALL} or one state for the rest. */
    @GetMapping("/api/v1/room-blocks")
    @PreAuthorize("hasAuthority('PERM_rooms.read')")
    List<BlockView> list(@RequestParam(required = false) String state, @RequestParam(required = false) UUID roomId,
                         @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        return blocks.list(state, roomId, from, to);
    }

    @PostMapping("/api/v1/room-blocks")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_rooms.block')")
    BlockView create(Authentication auth, @RequestHeader("Idempotency-Key") UUID key, @RequestBody NewBlock body) {
        return blocks.create(Actor.of(auth), key, body);
    }

    @PostMapping("/api/v1/room-blocks/{id}/extend")
    @PreAuthorize("hasAuthority('PERM_rooms.block')")
    BlockView extend(Authentication auth, @PathVariable UUID id, @RequestBody Extend body) {
        return blocks.extend(Actor.of(auth), id, body);
    }

    @PostMapping("/api/v1/room-blocks/{id}/release")
    @PreAuthorize("hasAuthority('PERM_rooms.block')")
    BlockView release(Authentication auth, @PathVariable UUID id, @RequestBody EndBlock body) {
        return blocks.release(Actor.of(auth), id, body);
    }

    @PostMapping("/api/v1/room-blocks/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_rooms.block')")
    BlockView cancel(Authentication auth, @PathVariable UUID id, @RequestBody EndBlock body) {
        return blocks.cancel(Actor.of(auth), id, body);
    }

    @GetMapping("/api/v1/room-blocks/job")
    @PreAuthorize("hasAuthority('PERM_rooms.read')")
    JobView job() {
        return job.last();
    }
}
