package io.github.vojtechjanku.overpowered.habit;

import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;



@RestController 
public class HabitController {

    private final HabitRepository habits;
    private final HabitInstanceRepository habitInstances;
    private final HabitService service;
    
    public HabitController(HabitRepository habits, HabitInstanceRepository habitInstances, HabitService service) {
        this.habits = habits;
        this.habitInstances = habitInstances;
        this.service = service;
    }

    @GetMapping("/api/me/habits")
    public List<HabitResponse> getActive(@AuthenticationPrincipal AppUserPrincipal me) {
        return habits.findByUserIdAndActiveTrue(me.id()).stream().map(HabitResponse::of).toList();
    }

    @PostMapping("/api/me/habits")
    public HabitResponse createHabit(@Valid @RequestBody HabitRequest request, 
                                @AuthenticationPrincipal AppUserPrincipal me) {
        var result = service.create(request, me);
        return result;
    }

    @PatchMapping("/api/me/habits/{id}")
    public HabitResponse setActive(Long habitId, boolean isActive, @AuthenticationPrincipal AppUserPrincipal me) {
        var result = service.setActive(habitId, isActive, me);
        return result;
    }

    @PostMapping("/api/habits/{instanceId}/complete")
    public HabitResponse tap(Long instanceId) {
        var result = service.tap( instanceId );
        return result;
    }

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
    
    
    record HabitResponse(Long Id, Long userId, String title, String activityTypeCode, BigDecimal threshold,
            String frequency, Boolean active) {

        static HabitResponse of(Habit habit) {
            return new HabitResponse(habit.getId(), habit.getUserId(), habit.getTitle(), habit.getActivityTypeCode(), 
                            habit.getThreshold(), habit.getFrequency(), habit.getActive());
        }
    }

    record HabitRequest(@NotBlank String title, String description, 
                @NotBlank String activityTypeCode, @NotNull @Positive BigDecimal threshold) {}

    record StarterHabitResponse(String title, String description, 
                                String activityTypeCode, BigDecimal threshold) {}

    record StarterHabitsRequest(@NotEmpty List<String> titles) {}
}
