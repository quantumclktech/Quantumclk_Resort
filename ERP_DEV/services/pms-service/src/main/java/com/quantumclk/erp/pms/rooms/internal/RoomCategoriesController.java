package com.quantumclk.erp.pms.rooms.internal;

import com.quantumclk.erp.pms.rooms.internal.RoomDtos.NamedEdit;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.NamedView;
import com.quantumclk.erp.pms.rooms.internal.RoomDtos.Reason;
import com.quantumclk.erp.pms.rooms.internal.RoomListService.Kind;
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

/** /api/v1/room-categories. Room categories (Premium, Cottage …): group room types on the website and in reports. */
@RestController
class RoomCategoriesController {
    private static final Kind KIND = Kind.CATEGORY;
    private final RoomListService lists;

    RoomCategoriesController(RoomListService lists) {
        this.lists = lists;
    }

    @GetMapping("/api/v1/room-categories")
    @PreAuthorize("hasAuthority('PERM_rooms.read')")
    List<NamedView> list() {
        return lists.list(KIND);
    }

    @PostMapping("/api/v1/room-categories")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    NamedView create(Authentication auth, @RequestBody NamedEdit body) {
        return lists.create(Actor.of(auth), KIND, body);
    }

    @PutMapping("/api/v1/room-categories/{id}")
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    NamedView update(Authentication auth, @PathVariable UUID id, @RequestBody NamedEdit body) {
        return lists.update(Actor.of(auth), KIND, id, body);
    }

    @PostMapping("/api/v1/room-categories/{id}/archive")
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    NamedView archive(Authentication auth, @PathVariable UUID id, @RequestBody(required = false) Reason body) {
        return lists.archive(Actor.of(auth), KIND, id, body == null ? null : body.reason());
    }

    @PostMapping("/api/v1/room-categories/{id}/restore")
    @PreAuthorize("hasAuthority('PERM_rooms.configure')")
    NamedView restore(Authentication auth, @PathVariable UUID id, @RequestBody(required = false) Reason body) {
        return lists.restore(Actor.of(auth), KIND, id, body == null ? null : body.reason());
    }
}
