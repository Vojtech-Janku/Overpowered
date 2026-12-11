package io.github.vojtechjanku.overpowered.habit;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HabitRepository extends JpaRepository<Habit, Long> {

    /** The stats come in the same query (a join), not as one more query per habit. */
    @EntityGraph(attributePaths = "stats")
    List<Habit> findByUserIdOrderByTitle(Long userId);

    long countByUserIdAndActiveTrue(Long userId);
}
