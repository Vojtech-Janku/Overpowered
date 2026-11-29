package io.github.vojtechjanku.overpowered.habit;

import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.http.HttpStatus;




@RestController 
public class HabitController {

    private final HabitRepository habits;
    private final HabitService service;
    
    public HabitController(HabitRepository habits, HabitService service) {
        this.habits = habits;
        this.service = service;
    }

    /** All the player's habits, switched off ones included. */
    @GetMapping("/api/me/habits")
    public List<HabitResponse> getAll(@AuthenticationPrincipal AppUserPrincipal me) {
        return habits.findByUserIdOrderByTitle(me.id()).stream().map(HabitResponse::of).toList();
    }

    @PostMapping("/api/me/habits")
    @ResponseStatus(HttpStatus.CREATED)
    public HabitResponse createHabit(@Valid @RequestBody HabitRequest request,
                                     @AuthenticationPrincipal AppUserPrincipal me) {
        return HabitResponse.of(service.create(me.id(), request));
    }

    /////////

    @GetMapping("/api/habits")
    public List<TodayHabitResponse> todayInstances(@AuthenticationPrincipal AppUserPrincipal me) {
        var result = service.todayInstances(me.id());
        return result;
    }

    @PostMapping("/api/habits/{instanceId}/complete") 
    public TodayHabitResponse tap(@PathVariable Long instanceId, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.complete( me.id(), instanceId );
    }

    //////////////

    @PatchMapping("/api/me/habits/{id}")
    public HabitResponse setActive(@PathVariable Long id, @Valid @RequestBody HabitPatch body,
                                   @AuthenticationPrincipal AppUserPrincipal me) {
        return HabitResponse.of(service.setActive(me.id(), id, body.active()));
    }

    ///////////////

    @GetMapping("/api/me/starter-habits")
    public List<StarterHabitResponse> getStarterHabits(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.starterHabitsFor(me.id());
    }
    
    @PostMapping("/api/me/starter-habits")
    public List<HabitResponse> setStarterHabits(@Valid @RequestBody StarterHabitsRequest request,
                                                @AuthenticationPrincipal AppUserPrincipal me) {
        service.addStarterHabits(me.id(), request.titles());
        return habits.findByUserIdAndActiveTrue(me.id()).stream().map(HabitResponse::of).toList();
    }
    
    
    record HabitResponse(Long id, Long userId, String title, String activityTypeCode, BigDecimal threshold,
            String frequency, Boolean active) {

        static HabitResponse of(Habit habit) {
            return new HabitResponse(habit.getId(), habit.getUserId(), habit.getTitle(), habit.getActivityTypeCode(), 
                            habit.getThreshold(), habit.getFrequency(), habit.getActive());
        }
    }

    /** {@code threshold} may be left out for a yes/no habit; it then means 1. */
    record HabitRequest(@NotBlank @Size(max = 64) String title, @Size(max = 256) String description,
                        @NotBlank String activityTypeCode, @Positive BigDecimal threshold) {}

    record HabitPatch(@NotNull Boolean active) {}

    record StarterHabitResponse(String title, String description, 
                                String activityTypeCode, BigDecimal threshold) {}

    record StarterHabitsRequest(@NotEmpty List<String> titles) {}

    record TodayHabitResponse(Long instanceId, String title, String activityTypeCode, BigDecimal threshold, String status) {}

}
