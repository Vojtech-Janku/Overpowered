package io.github.vojtechjanku.overpowered.habit;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import io.github.vojtechjanku.overpowered.user.AppUserRepository;

@Component 
public class DailyResetJob {

    private final HabitService habitService;
    private final AppUserRepository users;

    private static final Logger log = LoggerFactory.getLogger(DailyResetJob.class);

    public DailyResetJob(AppUserRepository users, HabitService habitService) {
        this.users = users;
        this.habitService = habitService;
    }

    @Scheduled(cron = "0 */15 * * * *")
    public void resetUsers() {
        var appUsers = users.findAll();
        appUsers.forEach(user -> {
            try {
                habitService.rollOver(user.getId());
            } catch (Exception e) {
                log.error("Daily reset failed for user {}", user.getId(), e);
            }
        });
        
    }

}
