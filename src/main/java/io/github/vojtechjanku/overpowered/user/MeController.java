package io.github.vojtechjanku.overpowered.user;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Who am I, my avatar's silhouette and my class. Levels, Aura, gold and the rest are in
 * GET /api/me/status.
 */
@RestController
class MeController {

    private final AppUserRepository users;
    private final PlayerClassRepository classes;

    MeController(AppUserRepository users, PlayerClassRepository classes) {
        this.users = users;
        this.classes = classes;
    }

    @GetMapping("/api/me")
    MeResponse me(@AuthenticationPrincipal AppUserPrincipal me) {
        return users.findById(me.id()).map(MeResponse::of).orElseThrow();
    }

    /** Picks one of the class's five silhouettes. */
    @PatchMapping("/api/me/silhouette")
    SilhouetteResponse silhouette(@Valid @RequestBody SilhouetteRequest request,
                                  @AuthenticationPrincipal AppUserPrincipal me) {
        AppUser user = users.findById(me.id()).orElseThrow();
        user.setSilhouette(request.silhouette());
        return new SilhouetteResponse(users.save(user).getSilhouette());
    }

    /**
     * Changes the player's class. Aura, gold, levels, gear, habits and the guild stay; the class's
     * skill and main stat are the new class's from now on, and the player picks a silhouette of
     * the new class. 400 for a class that doesn't exist, 409 for the class the player already is.
     */
    @PatchMapping("/api/me/class")
    ClassResponse changeClass(@Valid @RequestBody ClassRequest request,
                              @AuthenticationPrincipal AppUserPrincipal me) {
        if (!classes.existsById(request.classCode())) {
            throw problem(HttpStatus.BAD_REQUEST, "Unknown class '%s'".formatted(request.classCode()));
        }
        AppUser user = users.findById(me.id()).orElseThrow();
        if (user.getClassCode().equals(request.classCode())) {
            throw problem(HttpStatus.CONFLICT, "Already of class '%s'".formatted(request.classCode()));
        }
        user.changeClass(request.classCode());
        return new ClassResponse(users.save(user).getClassCode());
    }

    /** Spring MVC turns an ErrorResponseException into an RFC 9457 problem+json response. */
    private static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }

    record MeResponse(String username, String displayName, String timezone, int dayEndsAt, boolean wallBell) {

        static MeResponse of(AppUser user) {
            return new MeResponse(user.getUsername(), user.getDisplayName(), user.getTimezone().getId(),
                    user.getDayEndsAt(), user.isWallBell());
        }
    }

    record SilhouetteRequest(@NotNull @Min(1) @Max(5) Integer silhouette) { }

    record SilhouetteResponse(int silhouette) { }

    record ClassRequest(@NotBlank String classCode) { }

    record ClassResponse(String classCode) { }
}
