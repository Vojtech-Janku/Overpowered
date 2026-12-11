package io.github.vojtechjanku.overpowered.quest;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface QuestRepository extends JpaRepository<Quest, Long> {

    @EntityGraph(attributePaths = "stats")
    @Query("SELECT q FROM Quest q WHERE q.userId = :userId AND q.status = 'OPEN' ORDER BY q.createdAt, q.id")
    List<Quest> findOpen(long userId);

    @EntityGraph(attributePaths = "stats")
    @Query("""
            SELECT q FROM Quest q
            WHERE q.userId = :userId AND q.status = 'DONE' AND q.completedAt >= :since
            ORDER BY q.completedAt, q.id
            """)
    List<Quest> findDoneSince(long userId, Instant since);

    long countByUserIdAndStatus(Long userId, String status);
}
