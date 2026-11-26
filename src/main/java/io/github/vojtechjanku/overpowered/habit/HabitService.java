package io.github.vojtechjanku.overpowered.habit;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Service;

import io.github.vojtechjanku.overpowered.habit.HabitController.HabitRequest;
import io.github.vojtechjanku.overpowered.habit.HabitController.HabitResponse;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.transaction.Transactional;

@Service 
public class HabitService {

    private final HabitRepository habits;
    private final HabitInstanceRepository habitInstances;
    private final Clock clock;

	public HabitService(HabitRepository habits, HabitInstanceRepository habitInstances, Clock clock) {
        this.habits = habits;
        this.habitInstances = habitInstances;
        this.clock = clock;
    }

    public HabitResponse create(HabitRequest request, @AuthenticationPrincipal AppUserPrincipal me) {
        BigDecimal threshold = new BigDecimal(1);
        String frequency = "DAILY";
        Instant now = clock.instant();
		var habit = new Habit(me.id(), request.title(), request.description(), request.activityTypeCode(),
                            threshold, frequency, true, now);
        var saved = habits.saveAndFlush(habit); 

        // TODO Auto-generated method stub
		throw new UnsupportedOperationException("Unimplemented method 'tap'");
	}

	public HabitResponse tap(Long instanceId) {
		// TODO Auto-generated method stub
		throw new UnsupportedOperationException("Unimplemented method 'tap'");
	}

    @Transactional 
    public HabitResponse setActive(Long habitId, boolean isActive, AppUserPrincipal me) {
        Optional<Habit> habit = habits.findById(habitId);
        if (habit.isPresent()) habit.get().setActive(isActive);
        
        // TODO Auto-generated method stub
		throw new UnsupportedOperationException("Unimplemented method 'tap'");
    }

}
