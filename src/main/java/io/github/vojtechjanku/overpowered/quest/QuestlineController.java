package io.github.vojtechjanku.overpowered.quest;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.quest.QuestlineService.QuestlineFinish;
import io.github.vojtechjanku.overpowered.quest.QuestlineService.QuestlineView;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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

    /** A new questline: just its title. Already 5 open: 400. */
    @PostMapping("/api/me/questlines")
    @ResponseStatus(HttpStatus.CREATED)
    public QuestlineView create(@Valid @RequestBody QuestlineRequest request,
                                @AuthenticationPrincipal AppUserPrincipal me) {
        return service.create(me.id(), request.title());
    }

    /**
     * Marks it finished: needs a done quest and no open one, else 409 (also once finished). The
     * first finished in the player's day pays Aura.
     */
    @PostMapping("/api/me/questlines/{id}/finish")
    public QuestlineFinish finish(@PathVariable long id, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.finish(me.id(), id);
    }

    /** Open questlines only: a finished one is 409, someone else's 404. Its quests go back to the loose list. */
    @DeleteMapping("/api/me/questlines/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id, @AuthenticationPrincipal AppUserPrincipal me) {
        service.delete(me.id(), id);
    }

    record QuestlineRequest(@NotBlank @Size(max = 64) String title) { }
}
