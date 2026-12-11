package io.github.vojtechjanku.overpowered.monastery;

import java.time.LocalDate;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.monastery.MonasteryService.MonasteryView;
import io.github.vojtechjanku.overpowered.monastery.MonasteryService.PracticeKind;
import io.github.vojtechjanku.overpowered.monastery.MonasteryService.PracticeResult;
import io.github.vojtechjanku.overpowered.monastery.MonasteryService.ReflectionResult;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
public class MonasteryController {

    private final MonasteryService service;

    public MonasteryController(MonasteryService service) {
        this.service = service;
    }

    /** {@code fallenDay} is null when there is no fall left to atone for. */
    @GetMapping("/api/monastery")
    public MonasteryView monastery(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.monastery(me.id());
    }

    /** Not an unatoned fall within the window, or atoned already: 409. */
    @PostMapping("/api/monastery/reflections")
    @ResponseStatus(HttpStatus.CREATED)
    public ReflectionResult reflect(@Valid @RequestBody ReflectionRequest request,
                                    @AuthenticationPrincipal AppUserPrincipal me) {
        return service.reflect(me.id(), request.fallDay(), request.lesson(), request.reminder());
    }

    /** Skips the reflection on a fall, for no Aura. The same 409s as a reflection. */
    @PostMapping("/api/monastery/skips")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void skip(@Valid @RequestBody SkipRequest request, @AuthenticationPrincipal AppUserPrincipal me) {
        service.skip(me.id(), request.fallDay());
    }

    @PostMapping("/api/monastery/practice")
    public PracticeResult practice(@Valid @RequestBody PracticeRequest request,
                                   @AuthenticationPrincipal AppUserPrincipal me) {
        return service.practice(me.id(), request.kind(), request.minutes());
    }

    /** {@code lesson} holds what happened and what the player takes from it, so it gets more room. */
    record ReflectionRequest(@NotNull LocalDate fallDay,
                             @NotBlank @Size(max = 1000) String lesson,
                             @NotBlank @Size(max = 500) String reminder) { }

    record SkipRequest(@NotNull LocalDate fallDay) { }

    record PracticeRequest(@NotNull PracticeKind kind, @NotNull @Min(1) @Max(60) Integer minutes) { }
}
