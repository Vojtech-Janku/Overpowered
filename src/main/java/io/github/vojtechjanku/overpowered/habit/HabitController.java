package io.github.vojtechjanku.overpowered.habit;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.habit.HabitService.HabitCompletion;
import io.github.vojtechjanku.overpowered.progression.Difficulty;
import io.github.vojtechjanku.overpowered.progression.Stat;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
public class HabitController {

    private final HabitRepository habits;
    private final HabitService service;

    public HabitController(HabitRepository habits, HabitService service) {
        this.habits = habits;
        this.service = service;
    }

    /** All the player's habits in the player's order, switched off ones included, deleted ones not. */
    @GetMapping("/api/me/habits")
    public List<HabitResponse> getAll(@AuthenticationPrincipal AppUserPrincipal me) {
        return habits.findByUserIdAndDeletedAtIsNullOrderByPosition(me.id()).stream()
                .map(HabitResponse::of).toList();
    }

    /** A new habit in one line. Same title: 409. Already 10 active: 400. */
    @PostMapping("/api/me/habits")
    @ResponseStatus(HttpStatus.CREATED)
    public HabitResponse createHabit(@Valid @RequestBody HabitRequest request,
                                     @AuthenticationPrincipal AppUserPrincipal me) {
        return HabitResponse.of(service.create(me.id(), request));
    }

    /** Edits a habit: the same fields as a new one. Same title as another habit: 409. */
    @PutMapping("/api/me/habits/{id}")
    public HabitResponse updateHabit(@PathVariable Long id, @Valid @RequestBody HabitRequest request,
                                     @AuthenticationPrincipal AppUserPrincipal me) {
        return HabitResponse.of(service.update(me.id(), id, request));
    }

    @PatchMapping("/api/me/habits/{id}")
    public HabitResponse setActive(@PathVariable Long id, @Valid @RequestBody HabitPatch body,
                                   @AuthenticationPrincipal AppUserPrincipal me) {
        return HabitResponse.of(service.setActive(me.id(), id, body.active()));
    }

    /** Deletes a habit; what it already paid stays. Someone else's, or one deleted already: 404. */
    @DeleteMapping("/api/me/habits/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteHabit(@PathVariable Long id, @AuthenticationPrincipal AppUserPrincipal me) {
        service.delete(me.id(), id);
    }

    /** Puts a habit before another one in the player's order, or last. Someone else's: 404. */
    @PutMapping("/api/me/habits/{id}/place")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void placeHabit(@PathVariable Long id, @RequestBody HabitPlace body,
                           @AuthenticationPrincipal AppUserPrincipal me) {
        service.place(me.id(), id, body.beforeHabitId());
    }

    @GetMapping("/api/habits")
    public List<TodayHabit> todayInstances(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.todayInstances(me.id());
    }

    /** One tap of a goal habit, named by the client so a resent tap counts once. Optional. */
    record TapRequest(UUID tapId) { }

    @Operation(summary = "Complete one of today's habits, or tap a goal habit once more")
    @PostMapping("/api/habits/{instanceId}/complete")
    public HabitCompletion complete(@PathVariable Long instanceId, @RequestBody(required = false) TapRequest tap,
                                    @AuthenticationPrincipal AppUserPrincipal me) {
        return service.complete(me.id(), instanceId, tap == null ? null : tap.tapId());
    }

    record HabitResponse(Long id, String title, Difficulty difficulty, List<Stat> stats, List<DayOfWeek> days,
                         Goal goal, boolean active) {

        static HabitResponse of(Habit habit) {
            return new HabitResponse(habit.getId(), habit.getTitle(), habit.getDifficulty(), habit.getStats(),
                    habit.getDays(), habit.getGoal(), habit.getActive());
        }
    }

    /**
     * {@code stats} may be left out or empty: the habit then trains the class's main stat.
     * {@code days} may be left out: the habit is then due every day. An empty list is 400, because
     * a habit that is never due would never be done. {@code goal} replaces the days: a goal and
     * days together are 400 (the service checks that).
     */
    record HabitRequest(@NotBlank @Size(max = 64) String title, @NotNull Difficulty difficulty,
                        Set<@NotNull Stat> stats, @Size(min = 1) Set<@NotNull DayOfWeek> days,
                        @Valid Goal goal) { }

    record HabitPatch(@NotNull Boolean active) { }

    /** The habit it goes just before; null or left out means last. */
    record HabitPlace(Long beforeHabitId) { }
}
