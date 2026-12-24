package io.github.vojtechjanku.overpowered.habit;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HabitRepository extends JpaRepository<Habit, Long> {

    /** The player's habits, deleted ones left out. The stats and days come in the same query (joins). */
    @EntityGraph(attributePaths = {"stats", "days"})
    List<Habit> findByUserIdAndDeletedAtIsNullOrderByTitle(Long userId);

    /** The habits in these questlines. A deleted one has left its questline. */
    @EntityGraph(attributePaths = {"stats", "days"})
    List<Habit> findByQuestlineIdInOrderByTitle(Collection<Long> questlineIds);

    long countByUserIdAndActiveTrue(Long userId);
}
