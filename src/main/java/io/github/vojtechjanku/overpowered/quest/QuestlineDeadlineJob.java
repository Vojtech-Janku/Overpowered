package io.github.vojtechjanku.overpowered.quest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import io.github.vojtechjanku.overpowered.user.AppUserRepository;

/**
 * Fails the questlines nobody answered for, a week after their deadline. Every 15 minutes, like
 * the daily reset, so it happens soon after midnight in each player's own time zone.
 */
@Component
public class QuestlineDeadlineJob {

    private static final Logger log = LoggerFactory.getLogger(QuestlineDeadlineJob.class);

    private final AppUserRepository users;
    private final QuestlineService questlines;

    public QuestlineDeadlineJob(AppUserRepository users, QuestlineService questlines) {
        this.users = users;
        this.questlines = questlines;
    }

    /** One player's failure is logged and skipped: the others still get theirs. */
    @Scheduled(cron = "0 */15 * * * *")
    public void failUnanswered() {
        users.findAll().forEach(user -> {
            try {
                questlines.failUnanswered(user.getId());
            } catch (Exception e) {
                log.error("Failing unanswered questlines failed for user {}", user.getId(), e);
            }
        });
    }
}
