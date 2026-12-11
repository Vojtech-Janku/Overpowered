package io.github.vojtechjanku.overpowered.user;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Who am I. The levels, habits and raid are in GET /api/me/status. */
@RestController
class MeController {

    private final AppUserRepository users;

    MeController(AppUserRepository users) {
        this.users = users;
    }

    @GetMapping("/api/me")
    MeResponse me(@AuthenticationPrincipal AppUserPrincipal me) {
        return users.findById(me.id()).map(MeResponse::of).orElseThrow();
    }

    record MeResponse(String username, String displayName, String timezone) {

        static MeResponse of(AppUser user) {
            return new MeResponse(user.getUsername(), user.getDisplayName(), user.getTimezone().getId());
        }
    }
}
