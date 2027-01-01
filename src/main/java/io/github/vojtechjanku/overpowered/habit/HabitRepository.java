package io.github.vojtechjanku.overpowered.habit;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface HabitRepository extends JpaRepository<Habit, Long> {

    /** The player's habits in the player's order, deleted ones left out. The stats and days come in the same query (joins). */
    @EntityGraph(attributePaths = {"stats", "days"})
    List<Habit> findByUserIdAndDeletedAtIsNullOrderByPosition(Long userId);

    /** The habits in these questlines. A deleted one has left its questline. */
    @EntityGraph(attributePaths = {"stats", "days"})
    List<Habit> findByQuestlineIdInOrderByPosition(Collection<Long> questlineIds);

    long countByUserIdAndActiveTrue(Long userId);

    /** The last habit's position, or 0: a new habit goes one past it. */
    @Query("SELECT COALESCE(MAX(h.position), 0) FROM Habit h WHERE h.userId = :userId AND h.deletedAt IS NULL")
    int maxPosition(Long userId);
}
