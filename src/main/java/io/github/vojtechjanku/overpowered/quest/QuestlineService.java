package io.github.vojtechjanku.overpowered.quest;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.habit.HabitService;
import io.github.vojtechjanku.overpowered.habit.HabitService.QuestlineHabit;
import io.github.vojtechjanku.overpowered.petrification.PetrificationService;
import io.github.vojtechjanku.overpowered.progression.Reward;
import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.quest.QuestService.QuestView;
import io.github.vojtechjanku.overpowered.user.AppUserRepository;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/**
 * Questlines: a goal with its quests stacked under it, due by a deadline, and the habits that last
 * as long as it does. There is no count of done quests: the stack is the progress. The player marks one finished, and every finish on a
 * later day than it started pays Aura. "Overdue" is never stored: it is the deadline against the
 * player's today.
 */
@Service
public class QuestlineService {

    private final QuestlineRepository questlines;
    private final QuestRepository quests;
    private final AppUserRepository users;
    private final HabitService habits;
    private final PetrificationService petrification;
    private final JdbcClient jdbc;
    private final PlayerLock playerLock;
    private final Clock clock;

    public QuestlineService(QuestlineRepository questlines, QuestRepository quests, AppUserRepository users,
                            HabitService habits, PetrificationService petrification, JdbcClient jdbc,
                            PlayerLock playerLock, Clock clock) {
        this.questlines = questlines;
        this.quests = quests;
        this.users = users;
        this.habits = habits;
        this.petrification = petrification;
        this.jdbc = jdbc;
        this.playerLock = playerLock;
        this.clock = clock;
    }

    /**
     * A questline as the client sees it, with its habits and all its quests, open and done, in the
     * player's order.
     * {@code daysLeft} counts from the player's today to the deadline: 0 on the deadline day,
     * negative once it has passed and the player is asked whether they made it.
     */
    public record QuestlineView(Long id, String title, LocalDate deadline, long daysLeft, String status,
                                Instant closedAt, List<QuestlineHabit> habits, List<QuestView> quests) {

        static QuestlineView of(Questline questline, LocalDate today, List<QuestlineHabit> habits,
                                List<QuestView> quests) {
            return new QuestlineView(questline.getId(), questline.getTitle(), questline.getDeadline(),
                    ChronoUnit.DAYS.between(today, questline.getDeadline()), questline.getStatus(),
                    questline.getClosedAt(), habits, quests);
        }
    }

    /** A closed questline and the Aura it paid (a finish) or cost (a fail). */
    public record QuestlineResult(QuestlineView questline, Reward reward) { }

    /** The open questlines, overdue ones included, oldest first, each with its stack of quests. */
    @Transactional(readOnly = true)
    public List<QuestlineView> list(long userId) {
        LocalDate today = today(userId);
        List<Questline> open = questlines.findByUserIdAndStatusOrderByCreatedAtAscIdAsc(userId, "OPEN");
        List<Long> ids = open.stream().map(Questline::getId).toList();
        Map<Long, List<QuestlineHabit>> habitsIn = habits.inQuestlines(ids);
        Map<Long, List<QuestView>> stacks = quests
                .findByQuestlineIdInOrderByPositionAscIdAsc(ids)
                .stream()
                .collect(Collectors.groupingBy(Quest::getQuestlineId,
                        Collectors.mapping(QuestView::of, Collectors.toList())));
        return open.stream()
                .map(questline -> QuestlineView.of(questline, today,
                        habitsIn.getOrDefault(questline.getId(), List.of()),
                        stacks.getOrDefault(questline.getId(), List.of())))
                .toList();
    }

    /**
     * Under the player's lock, so two requests at the same moment cannot both be the 6th open one.
     * The deadline is the player's today at the earliest, a year ahead at the latest: 400 otherwise.
     */
    @Transactional
    public QuestlineView create(long userId, String title, LocalDate deadline) {
        playerLock.lock(userId);
        if (questlines.countByUserIdAndStatus(userId, "OPEN") >= Rewards.MAX_OPEN_QUESTLINES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At most %d questlines can be open".formatted(Rewards.MAX_OPEN_QUESTLINES));
        }
        LocalDate today = today(userId);
        if (deadline.isBefore(today) || deadline.isAfter(today.plusDays(Rewards.QUESTLINE_MAX_DAYS_AHEAD))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The deadline must be from today to %d days ahead".formatted(Rewards.QUESTLINE_MAX_DAYS_AHEAD));
        }
        Questline questline = questlines.save(new Questline(userId, title.strip(), deadline, today, clock.instant()));
        return QuestlineView.of(questline, today, List.of(), List.of());
    }

    /**
     * Puts one of the player's habits into a questline, or takes it out with null. A closed
     * questline takes no habit, nor does one past its deadline, the habit's last day: 409.
     */
    @Transactional
    public void moveHabit(long userId, long habitId, Long questlineId) {
        playerLock.lock(userId);
        if (questlineId != null) {
            Questline questline = ownQuestline(userId, questlineId);
            if (!questline.isOpen() || questline.getDeadline().isBefore(today(userId))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The questline is over");
            }
        }
        habits.setQuestline(userId, habitId, questlineId);
    }

    /**
     * Marks the questline finished: it needs a done quest, or a habit done since it started, and no
     * open quest (409 otherwise, and 409 once closed). Its habits are switched off. Also the answer "I made it" once the deadline has passed. A finish pays Aura
     * when it comes on a later day than the start, both in the player's time zone; one started
     * today finishes but pays nothing. The unique index on the event's questline_id makes sure it
     * pays once.
     */
    @Transactional
    public QuestlineResult finish(long userId, long questlineId) {
        playerLock.lock(userId);
        petrification.requireFlesh(userId);
        Questline questline = ownQuestline(userId, questlineId);
        if (!questline.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The questline is already closed");
        }
        if (quests.countByQuestlineIdAndStatus(questlineId, "OPEN") > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The questline still has open quests");
        }
        if (quests.countByQuestlineIdAndStatus(questlineId, "DONE") == 0 && !hasDoneHabit(questlineId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Nothing in the questline is done yet");
        }
        Instant now = clock.instant();
        questline.finish(now);
        LocalDate today = today(userId);
        habits.endWithQuestline(questlineId, today);
        boolean startedEarlier = questline.getStartedOn().isBefore(today);
        int paid = startedEarlier ? closingAura(userId, questline, "QUESTLINE", Rewards.QUESTLINE_AURA, now) : 0;
        return new QuestlineResult(QuestlineView.of(questline, today, List.of(), stackOf(questlineId)),
                paid == 1 ? Reward.aura(Rewards.QUESTLINE_AURA) : Reward.NOTHING);
    }

    /**
     * The answer "I didn't make it", once the deadline has passed (409 before, and once closed):
     * the questline fails and costs Aura. Its open quests go back to the loose list; its done ones
     * stay with it as a record. Its habits stay switched off, as they are since the deadline.
     */
    @Transactional
    public QuestlineResult fail(long userId, long questlineId) {
        playerLock.lock(userId);
        petrification.requireFlesh(userId);
        Questline questline = ownQuestline(userId, questlineId);
        if (!questline.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The questline is already closed");
        }
        LocalDate today = today(userId);
        if (!questline.getDeadline().isBefore(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The deadline hasn't passed yet");
        }
        int cost = closeAsFailed(userId, questline);
        return new QuestlineResult(QuestlineView.of(questline, today, List.of(), stackOf(questlineId)),
                cost == 1 ? Reward.aura(Rewards.QUESTLINE_FAILED_AURA) : Reward.NOTHING);
    }

    /**
     * Fails every questline left unanswered for {@link Rewards#QUESTLINE_ANSWER_DAYS} days after
     * its deadline, the same as "I didn't". Days spent in stone don't count: a statue cannot answer.
     * Run by {@link QuestlineDeadlineJob}; a questline fails once, so running it again changes nothing.
     */
    @Transactional
    public void failUnanswered(long userId) {
        playerLock.lock(userId);
        LocalDate today = today(userId);
        LocalDate lastDayToAnswer = today.minusDays(Rewards.QUESTLINE_ANSWER_DAYS);
        for (Questline questline : questlines.findByUserIdAndStatusAndDeadlineBefore(userId, "OPEN", lastDayToAnswer)) {
            int inStone = petrification.daysInStone(userId, questline.getDeadline().plusDays(1), today);
            if (questline.getDeadline().plusDays(inStone).isBefore(lastDayToAnswer)) {
                closeAsFailed(userId, questline);
            }
        }
    }

    /** Fails it, ends its habits, sends its open quests back to the loose list, and charges the Aura: 1 if charged. */
    private int closeAsFailed(long userId, Questline questline) {
        Instant now = clock.instant();
        questline.fail(now);
        habits.endWithQuestline(questline.getId(), today(userId));
        // Handed back in their order, after everything already on the loose list.
        int position = quests.maxPosition(userId);
        for (Quest quest : quests.findByQuestlineIdInOrderByPositionAscIdAsc(List.of(questline.getId()))) {
            if (quest.isOpen()) {
                quest.moveTo(null, ++position);
            }
        }
        return closingAura(userId, questline, "QUESTLINE_FAILED", Rewards.QUESTLINE_FAILED_AURA, now);
    }

    /**
     * Drops an open questline. Its quests are not deleted: the database puts them back on the
     * loose list (ON DELETE SET NULL). Its habits go on without it, the same way. A closed one is a record and stays: 409. So does one whose
     * deadline has passed: it waits for the answer, and dropping it would dodge a fail.
     */
    @Transactional
    public void delete(long userId, long questlineId) {
        playerLock.lock(userId);
        Questline questline = ownQuestline(userId, questlineId);
        if (!questline.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A closed questline cannot be deleted");
        }
        if (questline.getDeadline().isBefore(today(userId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The deadline has passed: answer whether you made it");
        }
        questlines.delete(questline);
    }

    /** The Aura of a closed questline, as an event naming it: 1 if written, 0 if it already had one. */
    private int closingAura(long userId, Questline questline, String source, int amount, Instant now) {
        return jdbc.sql("""
                        INSERT INTO xp_event (user_id, stat, amount, source, questline_id, created_at)
                        VALUES (:userId, 'AURA', :amount, :source, :questlineId, :now)
                        ON CONFLICT (questline_id) WHERE questline_id IS NOT NULL DO NOTHING
                        """)
                .param("userId", userId)
                .param("amount", amount)
                .param("source", source)
                .param("questlineId", questline.getId())
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    private boolean hasDoneHabit(long questlineId) {
        return habits.inQuestlines(List.of(questlineId)).getOrDefault(questlineId, List.of()).stream()
                .anyMatch(habit -> habit.timesDone() > 0);
    }

    private List<QuestView> stackOf(long questlineId) {
        return quests.findByQuestlineIdInOrderByPositionAscIdAsc(List.of(questlineId)).stream()
                .map(QuestView::of).toList();
    }

    private LocalDate today(long userId) {
        return users.findById(userId).orElseThrow().today(clock);
    }

    /** Someone else's questline is 404, the same as one that doesn't exist. */
    private Questline ownQuestline(long userId, long questlineId) {
        return questlines.findById(questlineId).filter(q -> q.getUserId().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such questline"));
    }
}
