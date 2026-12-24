package io.github.vojtechjanku.overpowered.quest;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface QuestRepository extends JpaRepository<Quest, Long> {

    /** The open quests in no questline, in the player's order. */
    @EntityGraph(attributePaths = "stats")
    @Query("""
            SELECT q FROM Quest q
            WHERE q.userId = :userId AND q.status = 'OPEN' AND q.questlineId IS NULL
            ORDER BY q.position, q.id
            """)
    List<Quest> findLooseOpen(long userId);

    /** The dormant quests, in the player's order. */
    @EntityGraph(attributePaths = "stats")
    @Query("SELECT q FROM Quest q WHERE q.userId = :userId AND q.status = 'DORMANT' ORDER BY q.position, q.id")
    List<Quest> findDormant(long userId);

    /** The quests in no questline done since the given instant, in the order they were done. */
    @EntityGraph(attributePaths = "stats")
    @Query("""
            SELECT q FROM Quest q
            WHERE q.userId = :userId AND q.status = 'DONE' AND q.completedAt >= :since AND q.questlineId IS NULL
            ORDER BY q.completedAt, q.id
            """)
    List<Quest> findLooseDoneSince(long userId, Instant since);

    /** Every quest of these questlines, open and done, in the player's order: one query for all the stacks. */
    @EntityGraph(attributePaths = "stats")
    List<Quest> findByQuestlineIdInOrderByPositionAscIdAsc(Collection<Long> questlineIds);

    /** The highest position among the player's quests, or 0: a new quest goes one past it, last in any list. */
    @Query("SELECT COALESCE(MAX(q.position), 0) FROM Quest q WHERE q.userId = :userId")
    int maxPosition(long userId);

    long countByUserIdAndStatus(Long userId, String status);

    long countByQuestlineIdAndStatus(Long questlineId, String status);
}
