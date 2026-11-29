package io.github.vojtechjanku.overpowered.habit;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface HabitRepository extends JpaRepository<Habit, Long> {

    List<Habit> findByUserIdAndActiveTrue(Long userId);

    List<Habit> findByUserIdOrderByTitle(Long userId);
}
