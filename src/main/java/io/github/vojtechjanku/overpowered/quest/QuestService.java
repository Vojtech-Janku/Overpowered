package io.github.vojtechjanku.overpowered.quest;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.activity.ActivityService;
import io.github.vojtechjanku.overpowered.activity.ActivityService.Completion;
import io.github.vojtechjanku.overpowered.progression.Difficulty;
import io.github.vojtechjanku.overpowered.progression.Reward;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.progression.Stat;
import io.github.vojtechjanku.overpowered.user.AppUser;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerClassRepository;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/** Quests: created in one line, done once, dropped while still open. */
@Service
public class QuestService {

    private final QuestRepository quests;
    private final AppUserRepository users;
    private final PlayerClassRepository classes;
    private final ActivityService activityService;
    private final PlayerLock playerLock;
    private final Clock clock;

    public QuestService(QuestRepository quests, AppUserRepository users, PlayerClassRepository classes,
                        ActivityService activityService, PlayerLock playerLock, Clock clock) {
        this.quests = quests;
        this.users = users;
        this.classes = classes;
        this.activityService = activityService;
        this.playerLock = playerLock;
        this.clock = clock;
    }

    /** A quest as the client sees it. {@code completedAt} is null while it is open. */
    public record QuestView(Long id, String title, Difficulty difficulty, List<Stat> stats, String status,
                            Instant completedAt) {

        static QuestView of(Quest quest) {
            return new QuestView(quest.getId(), quest.getTitle(), quest.getDifficulty(), quest.getStats(),
                    quest.getStatus(), quest.getCompletedAt());
        }
    }

    public record QuestCompletion(QuestView quest, Reward reward) { }

    /** The open quests, oldest first, then those done today: yesterday's are off the list. */
    @Transactional(readOnly = true)
    public List<QuestView> list(long userId) {
        AppUser user = users.findById(userId).orElseThrow();
        Instant startOfToday = user.today(clock).atStartOfDay(user.getTimezone()).toInstant();
        List<Quest> result = new ArrayList<>(quests.findOpen(userId));
        result.addAll(quests.findDoneSince(userId, startOfToday));
        return result.stream().map(QuestView::of).toList();
    }

    /** Under the player's lock, so two requests at the same moment cannot both be the 31st open quest. */
    @Transactional
    public QuestView create(long userId, String title, Difficulty difficulty, Set<Stat> stats) {
        playerLock.lock(userId);
        if (quests.countByUserIdAndStatus(userId, "OPEN") >= Rewards.MAX_OPEN_QUESTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At most %d quests can be open".formatted(Rewards.MAX_OPEN_QUESTS));
        }
        AppUser user = users.findById(userId).orElseThrow();
        Set<Stat> trained = stats == null || stats.isEmpty()
                ? Set.of(classes.findById(user.getClassCode()).orElseThrow().getMainStat())
                : stats;
        return QuestView.of(quests.save(new Quest(userId, title.strip(), difficulty, trained, clock.instant())));
    }

    /**
     * Completes the quest and pays for it; done already, the same answer again. The lock comes
     * first, so the quest is read after any other completion of it has finished.
     */
    @Transactional
    public QuestCompletion complete(long userId, long questId) {
        playerLock.lock(userId);
        Quest quest = ownQuest(userId, questId);
        LocalDate today = users.findById(userId).orElseThrow().today(clock);

        var result = activityService.complete(userId, Completion.quest(questId, quest.getTitle(),
                quest.getDifficulty(), quest.getStats(), today));
        if (result.created()) {
            quest.complete(result.activity().getCreatedAt());
        }
        return new QuestCompletion(QuestView.of(quest), result.reward());
    }

    /** Drops an open quest. A done one is a record of something real and stays: 409. */
    @Transactional
    public void delete(long userId, long questId) {
        playerLock.lock(userId);
        Quest quest = ownQuest(userId, questId);
        if (!quest.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A finished quest cannot be deleted");
        }
        quests.delete(quest);
    }

    /** Someone else's quest is 404, the same as one that doesn't exist: no hint that it does. */
    private Quest ownQuest(long userId, long questId) {
        return quests.findById(questId).filter(q -> q.getUserId().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such quest"));
    }
}
