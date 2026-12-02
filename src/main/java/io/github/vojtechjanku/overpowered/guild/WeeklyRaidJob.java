package io.github.vojtechjanku.overpowered.guild;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Closes the raids of past weeks. Hourly although a week ends once: the statement is idempotent,
 * so extra runs cost one cheap UPDATE, and a run missed during a restart is caught up an hour later.
 * A separate bean, like DailyResetJob, so the call goes through RaidService's transactional proxy.
 */
@Component
public class WeeklyRaidJob {

    private static final Logger log = LoggerFactory.getLogger(WeeklyRaidJob.class);

    private final RaidService raids;

    public WeeklyRaidJob(RaidService raids) {
        this.raids = raids;
    }

    @Scheduled(cron = "0 5 * * * *")
    public void closePastRaids() {
        int escaped = raids.escapePastRaids();
        if (escaped > 0) {
            log.info("{} raid(s) of past weeks escaped", escaped);
        }
    }
}
