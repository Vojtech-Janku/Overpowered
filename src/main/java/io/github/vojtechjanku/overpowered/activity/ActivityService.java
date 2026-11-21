package io.github.vojtechjanku.overpowered.activity;

import org.springframework.stereotype.Service;

import io.github.vojtechjanku.overpowered.activity.ActivityController.ActivityRequest;
import jakarta.transaction.Transactional;

@Service 
public class ActivityService {

     // fields: ActivityRepository, XpEventRepository, JdbcClient, Clock (constructor-injected)

    public record LogResult(Activity activity, boolean created) { }

    @Transactional
    public LogResult log(long userId, ActivityRequest request) {
        // 1. Repeat? find by (userId, clientRequestId); if found -> return new LogResult(it, false)
        // 2. Look up the type's unit + stat mapping (JdbcClient, below); empty -> 400
        // 3. amount above the cap for that unit -> 400
        // 4. save the Activity with saveAndFlush (now it has an id)
        // 5. for each mapping row: xp = amount * xpPerUnit, rounded down; skip 0;
        //    save new XpEvent(userId, stat, xp, "ACTIVITY", activity.getId(), now)
        // 6. return new LogResult(saved, true)
    }
}
