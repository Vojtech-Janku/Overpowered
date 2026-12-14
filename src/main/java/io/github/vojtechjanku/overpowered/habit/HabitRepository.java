package io.github.vojtechjanku.overpowered.habit;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HabitRepository extends JpaRepository<Habit, Long> {

    /** The player's habits, deleted ones left out. The stats come in the same query (a join). */
    @EntityGraph(attributePaths = "stats")
    List<Habit> findByUserIdAndDeletedAtIsNullOrderByTitle(Long userId);

    long countByUserIdAndActiveTrue(Long userId);
}
