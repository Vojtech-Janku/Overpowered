package io.github.vojtechjanku.overpowered.quest;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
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

/**
 * Quests: created in one line, done once, dropped while not done, dragged in and out of
 * questlines, put to sleep and woken, and dragged into an order.
 */
@Service
public class QuestService {

    private final QuestRepository quests;
    private final QuestlineRepository questlines;
    private final AppUserRepository users;
    private final PlayerClassRepository classes;
    private final ActivityService activityService;
    private final PlayerLock playerLock;
    private final Clock clock;

    public QuestService(QuestRepository quests, QuestlineRepository questlines, AppUserRepository users,
                        PlayerClassRepository classes, ActivityService activityService, PlayerLock playerLock,
                        Clock clock) {
        this.quests = quests;
        this.questlines = questlines;
        this.users = users;
        this.classes = classes;
        this.activityService = activityService;
        this.playerLock = playerLock;
        this.clock = clock;
    }

    /**
     * A quest as the client sees it. {@code questlineId} is null on the loose list,
     * {@code completedAt} while it is open.
     */
    public record QuestView(Long id, String title, Difficulty difficulty, List<Stat> stats, Long questlineId,
                            String status, Instant completedAt) {

        static QuestView of(Quest quest) {
            return new QuestView(quest.getId(), quest.getTitle(), quest.getDifficulty(), quest.getStats(),
                    quest.getQuestlineId(), quest.getStatus(), quest.getCompletedAt());
        }
    }

    public record QuestCompletion(QuestView quest, Reward reward) { }

    /**
     * The loose list: quests in no questline, open ones oldest first, then those done today
     * (yesterday's are off the list). A questline's quests are shown under it instead.
     */
    @Transactional(readOnly = true)
    public List<QuestView> list(long userId) {
        AppUser user = users.findById(userId).orElseThrow();
        Instant startOfToday = user.today(clock).atStartOfDay(user.getTimezone()).toInstant();
        List<Quest> result = new ArrayList<>(quests.findLooseOpen(userId));
        result.addAll(quests.findLooseDoneSince(userId, startOfToday));
        return result.stream().map(QuestView::of).toList();
    }

    /** The quests put off for some other day, in the player's order. */
    @Transactional(readOnly = true)
    public List<QuestView> dormant(long userId) {
        return quests.findDormant(userId).stream().map(QuestView::of).toList();
    }

    /**
     * Under the player's lock, so two requests at the same moment cannot both be the 31st open
     * quest. {@code questlineId} may be null (the loose list); otherwise it must be the player's
     * own open questline.
     */
    @Transactional
    public QuestView create(long userId, String title, Difficulty difficulty, Set<Stat> stats, Long questlineId) {
        playerLock.lock(userId);
        ownOpenQuestline(userId, questlineId);
        placeForOneMore(userId);
        AppUser user = users.findById(userId).orElseThrow();
        Set<Stat> trained = stats == null || stats.isEmpty()
                ? Set.of(classes.findById(user.getClassCode()).orElseThrow().getMainStat())
                : stats;
        return QuestView.of(quests.save(new Quest(userId, title.strip(), difficulty, trained, questlineId,
                quests.maxPosition(userId) + 1, clock.instant())));
    }

    /**
     * Completes the quest and pays for it; done already, the same answer again. A dormant one has
     * to be woken first: 409. The lock comes first, so the quest is read after any other
     * completion of it has finished.
     */
    @Transactional
    public QuestCompletion complete(long userId, long questId) {
        playerLock.lock(userId);
        Quest quest = ownQuest(userId, questId);
        if (quest.isDormant()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A dormant quest must be woken first");
        }
        LocalDate today = users.findById(userId).orElseThrow().today(clock);

        var result = activityService.complete(userId, Completion.quest(questId, quest.getTitle(),
                quest.getDifficulty(), quest.getStats(), today));
        if (result.created()) {
            quest.complete(result.activity().getCreatedAt());
        }
        return new QuestCompletion(QuestView.of(quest), result.reward());
    }

    /**
     * Moves a quest into a questline, to the loose list with null, or with {@code dormant} among
     * the dormant quests, and puts it just before {@code beforeQuestId} there; with null, or a
     * quest that isn't in that list (it was done or moved meanwhile), it goes last. The same list
     * is a plain reorder. A dormant quest moved anywhere else is awake again, if there is a place
     * among the open ones: 400 otherwise. A done quest stays where it was done: 409.
     */
    @Transactional
    public QuestView move(long userId, long questId, Long questlineId, boolean dormant, Long beforeQuestId) {
        if (dormant && questlineId != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A dormant quest is in no questline");
        }
        playerLock.lock(userId);
        Quest quest = ownQuest(userId, questId);
        if (!quest.isOpen() && !quest.isDormant()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A finished quest stays where it is");
        }
        ownOpenQuestline(userId, questlineId);
        if (quest.isDormant() && !dormant) {
            placeForOneMore(userId);
        }
        List<Quest> order = new ArrayList<>(dormant ? quests.findDormant(userId)
                : questlineId == null ? quests.findLooseOpen(userId)
                : quests.findByQuestlineIdInOrderByPositionAscIdAsc(List.of(questlineId)));
        order.removeIf(other -> other.getId().equals(questId));
        int at = order.size();
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).getId().equals(beforeQuestId)) {
                at = i;
            }
        }
        order.add(at, quest);
        // The list is numbered again from the end of the player's positions, so that a quest
        // created or handed back later (always one past the highest) still comes last.
        int first = quests.maxPosition(userId) + 1;
        if (dormant) {
            quest.sleep(first + at);
        } else {
            quest.moveTo(questlineId, first + at);
        }
        for (int i = 0; i < order.size(); i++) {
            order.get(i).setPosition(first + i);
        }
        return QuestView.of(quest);
    }

    /** Drops an open or a dormant quest. A done one is a record of something real and stays: 409. */
    @Transactional
    public void delete(long userId, long questId) {
        playerLock.lock(userId);
        Quest quest = ownQuest(userId, questId);
        if (!quest.isOpen() && !quest.isDormant()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A finished quest cannot be deleted");
        }
        quests.delete(quest);
    }

    /**
     * Takes an open quest off the player's lists, out of its questline too, to stand as a wager.
     * Called under the player's lock by the wager that takes it; a done or a dormant quest is 409.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Quest giveAway(long userId, long questId) {
        Quest quest = ownQuest(userId, questId);
        if (!quest.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an open quest can be wagered");
        }
        quest.giveAway();
        quests.flush();
        return quest;
    }

    /** The quest behind a wager, for the guildmate who finished it. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Quest givenAway(long questId) {
        return quests.findById(questId).filter(Quest::isWagered).orElseThrow();
    }

    /** Nobody won the wager: the quest is open again, last on its player's loose list. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void handBack(long questId) {
        Quest quest = givenAway(questId);
        quest.handBack(quests.maxPosition(quest.getUserId()) + 1);
    }

    /** 400 when the player has as many open quests as they can. Dormant ones don't count. */
    private void placeForOneMore(long userId) {
        if (quests.countByUserIdAndStatus(userId, "OPEN") >= Rewards.MAX_OPEN_QUESTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At most %d quests can be open".formatted(Rewards.MAX_OPEN_QUESTS));
        }
    }

    /**
     * Checks that a quest may go into this questline: null (the loose list) always may; someone
     * else's questline is 404 like one that doesn't exist; a finished one takes no more: 409.
     */
    void ownOpenQuestline(long userId, Long questlineId) {
        if (questlineId == null) {
            return;
        }
        Questline questline = questlines.findById(questlineId).filter(q -> q.getUserId().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such questline"));
        if (!questline.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A finished questline takes no more quests");
        }
    }

    /**
     * Someone else's quest is 404, the same as one that doesn't exist: no hint that it does. One
     * the player gave away as a wager is no longer theirs to touch: 409.
     */
    private Quest ownQuest(long userId, long questId) {
        Quest quest = quests.findById(questId).filter(q -> q.getUserId().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such quest"));
        if (quest.isWagered()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This quest is a wager now");
        }
        return quest;
    }
}
