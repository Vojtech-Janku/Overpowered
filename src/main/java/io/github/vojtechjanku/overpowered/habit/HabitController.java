package io.github.vojtechjanku.overpowered.habit;

import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;



@RequestMapping("/api/habits")
@RestController 
public class HabitController {

    private final HabitRepository habits;
    private final HabitService service;

    public HabitController(HabitRepository habits, HabitService service) {
        this.habits = habits;
        this.service = service;
    }

    @GetMapping
    public List<HabitResponse> getActive(Long userId) {
        return habits.findByUserId(userId).stream().filter(h -> h.getActive()).map(HabitResponse::of).toList();
    }

    @PostMapping
    public HabitResponse createHabit(@Valid @RequestBody HabitRequest request, 
                                Long userId) {
        var result = service.create(request, userId);
        return result;
    }

    @PostMapping
    public void setActive(Long habitId, boolean isActive) {
        Optional<Habit> habit = habits.findById(habitId);
        if (habit.isPresent()) habit.get().setActive(isActive);
    }
    
    record HabitResponse(Long Id, Long userId, String title, String activityTypeCode, BigDecimal threshold,
            String frequency, Boolean active) {

        static HabitResponse of(Habit habit) {
            return new HabitResponse(habit.getId(), habit.getUserId(), habit.getTitle(), habit.getActivityTypeCode(), 
                            habit.getThreshold(), habit.getFrequency(), habit.getActive());
        }
    }

    record HabitRequest() {}

    
}
