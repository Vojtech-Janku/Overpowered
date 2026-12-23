package io.github.vojtechjanku.overpowered.wager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Closes the wagers nobody won in time. Every 15 minutes, like the other deadline jobs. */
@Component
public class WagerDeadlineJob {

    private static final Logger log = LoggerFactory.getLogger(WagerDeadlineJob.class);

    private final WagerService wagers;

    public WagerDeadlineJob(WagerService wagers) {
        this.wagers = wagers;
    }

    /** One wager's failure is logged and skipped: the others still close. */
    @Scheduled(cron = "0 */15 * * * *")
    public void closeOverdue() {
        wagers.overdue().forEach(id -> {
            try {
                wagers.lapse(id);
            } catch (Exception e) {
                log.error("Closing the overdue wager {} failed", id, e);
            }
        });
    }
}
