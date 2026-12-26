package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.internal.RoomDtos.Reason;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.TypeEdit;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.TypeView;
import com.quantumclk.erp.pms.shared.Actor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** /api/v1/room-types: what a guest books (D-152). Archive is refused while the type has active rooms. */
@RestController
class RoomTypesController {
    private final RoomListService lists;

    RoomTypesController(RoomListService lists) {
        this.lists = lists;
    }

    @GetMapping("/api/v1/room-types")
    @PreAuthorize("hasAuthority('PERM_rooms.read')")
    List<TypeView> list() {
        return lists.types();
    }

    @PostMapping("/api/v1/room-types")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    TypeView create(Authentication auth, @RequestBody TypeEdit body) {
        return lists.createType(Actor.of(auth), body);
    }

    @PutMapping("/api/v1/room-types/{id}")
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    TypeView update(Authentication auth, @PathVariable UUID id, @RequestBody TypeEdit body) {
        return lists.updateType(Actor.of(auth), id, body);
    }

    @PostMapping("/api/v1/room-types/{id}/archive")
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    TypeView archive(Authentication auth, @PathVariable UUID id, @RequestBody(required = false) Reason body) {
        return lists.archiveType(Actor.of(auth), id, body == null ? null : body.reason());
    }

    @PostMapping("/api/v1/room-types/{id}/restore")
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    TypeView restore(Authentication auth, @PathVariable UUID id, @RequestBody(required = false) Reason body) {
        return lists.restoreType(Actor.of(auth), id, body == null ? null : body.reason());
    }
}
