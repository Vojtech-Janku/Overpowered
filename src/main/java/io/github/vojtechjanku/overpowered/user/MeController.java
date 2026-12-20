package io.github.vojtechjanku.overpowered.user;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Who am I, and my avatar's silhouette. Levels, Aura, gold and the rest are in GET /api/me/status. */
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

    /** Picks one of the class's four silhouettes, until a real avatar exists. */
    @PatchMapping("/api/me/silhouette")
    SilhouetteResponse silhouette(@Valid @RequestBody SilhouetteRequest request,
                                  @AuthenticationPrincipal AppUserPrincipal me) {
        AppUser user = users.findById(me.id()).orElseThrow();
        user.setSilhouette(request.silhouette());
        return new SilhouetteResponse(users.save(user).getSilhouette());
    }

    record MeResponse(String username, String displayName, String timezone) {

        static MeResponse of(AppUser user) {
            return new MeResponse(user.getUsername(), user.getDisplayName(), user.getTimezone().getId());
        }
    }

    record SilhouetteRequest(@NotNull @Min(1) @Max(4) Integer silhouette) { }

    record SilhouetteResponse(int silhouette) { }
}
