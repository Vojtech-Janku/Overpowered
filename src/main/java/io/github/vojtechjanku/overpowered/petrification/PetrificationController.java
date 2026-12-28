package io.github.vojtechjanku.overpowered.petrification;

import java.time.LocalDate;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.petrification.PetrificationService.PetrificationView;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The petrification chamber of the Monastery. */
@RestController
@RequestMapping("/api/me/petrification")
public class PetrificationController {

    private final PetrificationService service;

    public PetrificationController(PetrificationService service) {
        this.service = service;
    }

    @GetMapping
    public PetrificationView view(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.view(me.id());
    }

    /** Turns the player to stone through {@code until}. Already a statue, or awake for less than a week: 409. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PetrificationView petrify(@Valid @RequestBody PetrifyRequest request,
                                     @AuthenticationPrincipal AppUserPrincipal me) {
        return service.petrify(me.id(), request.until(), request.reason());
    }

    /** Wakes the player before the time. Not a statue: 409. */
    @PostMapping("/wake")
    public PetrificationView wake(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.wake(me.id());
    }

    /** The player has read again what they wrote on going in. */
    @PostMapping("/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seen(@AuthenticationPrincipal AppUserPrincipal me) {
        service.seen(me.id());
    }

    record PetrifyRequest(@NotNull LocalDate until, @NotBlank @Size(max = 200) String reason) { }
}
