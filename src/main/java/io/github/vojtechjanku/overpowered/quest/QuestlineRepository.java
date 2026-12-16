package io.github.vojtechjanku.overpowered.quest;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface QuestlineRepository extends JpaRepository<Questline, Long> {

    List<Questline> findByUserIdAndStatusOrderByCreatedAtAscIdAsc(Long userId, String status);

    long countByUserIdAndStatus(Long userId, String status);

    List<Questline> findByUserIdAndStatusAndDeadlineBefore(Long userId, String status, LocalDate day);
}
