package io.github.vojtechjanku.overpowered.quest;

import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.progression.Difficulty;
import io.github.vojtechjanku.overpowered.progression.Stat;
import io.github.vojtechjanku.overpowered.quest.QuestService.QuestCompletion;
import io.github.vojtechjanku.overpowered.quest.QuestService.QuestView;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
public class QuestController {

    private final QuestService service;

    public QuestController(QuestService service) {
        this.service = service;
    }

    @GetMapping("/api/me/quests")
    public List<QuestView> list(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.list(me.id());
    }

    /** The quests put off for some other day, in the player's order. */
    @GetMapping("/api/me/quests/dormant")
    public List<QuestView> dormant(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.dormant(me.id());
    }

    /** A new quest in one line. Already 30 open: 400. */
    @PostMapping("/api/me/quests")
    @ResponseStatus(HttpStatus.CREATED)
    public QuestView create(@Valid @RequestBody QuestRequest request, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.create(me.id(), request.title(), request.difficulty(), request.stats(),
                request.questlineId());
    }

    /**
     * Moves a quest into a questline, to the loose list or among the dormant ones, before another
     * quest there or last: also how a list is put in order, and how a dormant quest is woken
     * (already 30 open: 400). A done one is 409.
     */
    @PatchMapping("/api/me/quests/{id}")
    public QuestView move(@PathVariable long id, @RequestBody MoveRequest request,
                          @AuthenticationPrincipal AppUserPrincipal me) {
        return service.move(me.id(), id, request.questlineId(), request.toDormant(), request.beforeQuestId());
    }

    @PostMapping("/api/me/quests/{id}/complete")
    public QuestCompletion complete(@PathVariable long id, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.complete(me.id(), id);
    }

    /** Open and dormant quests only: a done one is 409, someone else's 404. */
    @DeleteMapping("/api/me/quests/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id, @AuthenticationPrincipal AppUserPrincipal me) {
        service.delete(me.id(), id);
    }

    /**
     * {@code stats} may be left out or empty: the quest then trains the class's main stat.
     * {@code questlineId} left out puts it on the loose list.
     */
    record QuestRequest(@NotBlank @Size(max = 64) String title, @NotNull Difficulty difficulty,
                        Set<@NotNull Stat> stats, Long questlineId) { }

    /**
     * The questline to move into; null or left out means the loose list, or with {@code dormant}
     * the dormant quests, which are in no questline. {@code beforeQuestId} is the quest it goes
     * just before; null or left out means last.
     */
    record MoveRequest(Long questlineId, Boolean dormant, Long beforeQuestId) {

        /** Left out means no: an object, as JSON without it can't fill a primitive. */
        boolean toDormant() {
            return Boolean.TRUE.equals(dormant);
        }
    }
}
