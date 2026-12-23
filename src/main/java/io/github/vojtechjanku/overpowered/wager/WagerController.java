package io.github.vojtechjanku.overpowered.wager;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.progression.Rewards;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import io.github.vojtechjanku.overpowered.wager.WagerService.WagerView;
import io.github.vojtechjanku.overpowered.wager.WagerService.WagerWin;
import io.github.vojtechjanku.overpowered.wager.WagerService.WagersView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;

@RestController
public class WagerController {

    private final WagerService service;

    public WagerController(WagerService service) {
        this.service = service;
    }

    /** The guild's wagers. Not in a guild: an empty list, nothing to show rather than an error. */
    @GetMapping("/api/me/wagers")
    public WagersView list(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.list(me.id());
    }

    /**
     * Turns an open quest into a wager and pays the stake. Not the caller's quest: 404. Not
     * enough gold, no guildmate, already 3 open, or a quest that isn't open: 409.
     */
    @PostMapping("/api/me/quests/{id}/wager")
    @ResponseStatus(HttpStatus.CREATED)
    public WagerView place(@PathVariable long id, @Valid @RequestBody StakeRequest request,
                           @AuthenticationPrincipal AppUserPrincipal me) {
        return service.place(me.id(), id, request.stake());
    }

    /** Finishes a guildmate's wager. Won by someone else, over, or the caller's own: 409. */
    @PostMapping("/api/wagers/{id}/complete")
    public WagerWin complete(@PathVariable long id, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.complete(me.id(), id);
    }

    /** The player has looked at the wagers: nothing there is new to them any more. */
    @PostMapping("/api/me/wagers/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seen(@AuthenticationPrincipal AppUserPrincipal me) {
        service.seen(me.id());
    }

    record StakeRequest(@Min(Rewards.MIN_WAGER_STAKE) int stake) { }
}
