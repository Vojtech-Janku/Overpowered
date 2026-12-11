package io.github.vojtechjanku.overpowered.aurafarm;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.aurafarm.FlexService.FlexView;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
public class FlexController {

    private final FlexService service;

    public FlexController(FlexService service) {
        this.service = service;
    }

    /** My flexes and my guildmates', newest first. */
    @GetMapping("/api/flexes")
    public List<FlexView> feed(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.feed(me.id());
    }

    @PostMapping("/api/flexes")
    @ResponseStatus(HttpStatus.CREATED)
    public FlexView post(@Valid @RequestBody FlexRequest request, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.post(me.id(), request.text());
    }

    /** Own flex: 400. Not in my feed: 404. Given already: nothing changes, the flex comes back. */
    @PostMapping("/api/flexes/{id}/kudos")
    public FlexView kudos(@PathVariable long id, @AuthenticationPrincipal AppUserPrincipal me) {
        return service.kudos(me.id(), id);
    }

    record FlexRequest(@NotBlank @Size(max = 140) String text) { }
}
