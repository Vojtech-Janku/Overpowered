package io.github.vojtechjanku.overpowered.quest;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.quest.QuestService.QuestView;
import io.github.vojtechjanku.overpowered.user.PlayerLock;

/**
 * Questlines: a goal with its quests stacked under it. There is no count of done quests: the
 * stack is the progress.
 */
@Service
public class QuestlineService {

    private final QuestlineRepository questlines;
    private final QuestRepository quests;
    private final PlayerLock playerLock;
    private final Clock clock;

    public QuestlineService(QuestlineRepository questlines, QuestRepository quests, PlayerLock playerLock,
                            Clock clock) {
        this.questlines = questlines;
        this.quests = quests;
        this.playerLock = playerLock;
        this.clock = clock;
    }

    /** A questline as the client sees it, with all its quests, open and done, oldest first. */
    public record QuestlineView(Long id, String title, String status, Instant finishedAt, List<QuestView> quests) {

        static QuestlineView of(Questline questline, List<QuestView> quests) {
            return new QuestlineView(questline.getId(), questline.getTitle(), questline.getStatus(),
                    questline.getFinishedAt(), quests);
        }
    }

    /** The open questlines, oldest first, each with its stack of quests. */
    @Transactional(readOnly = true)
    public List<QuestlineView> list(long userId) {
        List<Questline> open = questlines.findByUserIdAndStatusOrderByCreatedAtAscIdAsc(userId, "OPEN");
        Map<Long, List<QuestView>> stacks = quests
                .findByQuestlineIdInOrderByCreatedAtAscIdAsc(open.stream().map(Questline::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(Quest::getQuestlineId,
                        Collectors.mapping(QuestView::of, Collectors.toList())));
        return open.stream()
                .map(questline -> QuestlineView.of(questline, stacks.getOrDefault(questline.getId(), List.of())))
                .toList();
    }

    /** Under the player's lock, so two requests at the same moment cannot both be the 6th open one. */
    @Transactional
    public QuestlineView create(long userId, String title) {
        playerLock.lock(userId);
        if (questlines.countByUserIdAndStatus(userId, "OPEN") >= Rewards.MAX_OPEN_QUESTLINES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At most %d questlines can be open".formatted(Rewards.MAX_OPEN_QUESTLINES));
        }
        return QuestlineView.of(questlines.save(new Questline(userId, title.strip(), clock.instant())), List.of());
    }

    /**
     * Drops an open questline. Its quests are not deleted: the database puts them back on the
     * loose list (ON DELETE SET NULL). A finished one is a record and stays: 409.
     */
    @Transactional
    public void delete(long userId, long questlineId) {
        playerLock.lock(userId);
        Questline questline = ownQuestline(userId, questlineId);
        if (!questline.isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A finished questline cannot be deleted");
        }
        questlines.delete(questline);
    }

    /** Someone else's questline is 404, the same as one that doesn't exist. */
    private Questline ownQuestline(long userId, long questlineId) {
        return questlines.findById(questlineId).filter(q -> q.getUserId().equals(userId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such questline"));
    }
}
