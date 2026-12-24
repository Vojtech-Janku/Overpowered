package io.github.vojtechjanku.overpowered.quest;

import java.time.LocalDate;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.quest.QuestlineService.QuestlineResult;
import io.github.vojtechjanku.overpowered.quest.QuestlineService.QuestlineView;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
public class QuestlineController {

    private final QuestlineService service;

    public QuestlineController(QuestlineService service) {
        this.service = service;
    }

    @GetMapping("/api/me/questlines")
    public List<QuestlineView> list(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.list(me.id());
    }

    /** A new questline: its title and deadline. Already 5 open, or a deadline out of range: 400. */
    @PostMapping("/api/me/questlines")
    @ResponseStatus(HttpStatus.CREATED)
    public QuestlineView create(@Valid @RequestBody QuestlineRequest request,
                                @AuthenticationPrincipal AppUserPrincipal me) {
        return service.create(me.id(), request.title(), request.deadline());
    }

    /**
     * Marks it finished, before the deadline or as "I made it" after it: needs a done quest or
     * habit and no open quest, else 409 (also once closed). Every finish pays Aura.
     */
    @PostMapping("/api/me/questlines/{id}/finish")
    public QuestlineResult finish(@PathVariable long id, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.finish(me.id(), id);
    }

    /**
     * Puts a habit into a questline, whose end is then the habit's end too, or takes it out with
     * null. A questline that is over is 409; a habit that was off is switched on, and with 10
     * active already that is 400.
     */
    @PutMapping("/api/me/habits/{id}/questline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void moveHabit(@PathVariable long id, @RequestBody HabitQuestline request,
                          @AuthenticationPrincipal AppUserPrincipal me) {
        service.moveHabit(me.id(), id, request.questlineId());
    }

    /**
     * The answer "I didn't make it": only once the deadline has passed (409 before, and once
     * closed). Costs Aura; its open quests go back to the loose list.
     */
    @PostMapping("/api/me/questlines/{id}/fail")
    public QuestlineResult fail(@PathVariable long id, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.fail(me.id(), id);
    }

    /**
     * Open questlines before their deadline only: a closed or overdue one is 409, someone else's
     * 404. Its quests go back to the loose list.
     */
    @DeleteMapping("/api/me/questlines/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id, @AuthenticationPrincipal AppUserPrincipal me) {
        service.delete(me.id(), id);
    }

    /** Null or left out: in no questline. */
    record HabitQuestline(Long questlineId) { }

    record QuestlineRequest(@NotBlank @Size(max = 64) String title, @NotNull LocalDate deadline) { }
}
