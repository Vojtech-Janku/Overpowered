package io.github.vojtechjanku.overpowered.guild;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
public class GuildController {

    private final GuildService service;

    public GuildController(GuildService service) {
        this.service = service;
    }

    /** Creates a guild with the caller as its first member. Already in a guild: 409. */
    @PostMapping("/api/guilds")
    @ResponseStatus(HttpStatus.CREATED)
    public GuildResponse create(@Valid @RequestBody CreateGuildRequest request,
                                @AuthenticationPrincipal AppUserPrincipal me) {
        return service.create(me.id(), request.name().strip());
    }

    /** Unknown code: 404. Already in a guild: 409. */
    @PostMapping("/api/guilds/join")
    public GuildResponse join(@Valid @RequestBody JoinGuildRequest request,
                              @AuthenticationPrincipal AppUserPrincipal me) {
        return service.join(me.id(), request.inviteCode().strip());
    }

    /** Leaves the caller's guild; past hits and aura stay. Not in a guild: 404. */
    @PostMapping("/api/guilds/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@AuthenticationPrincipal AppUserPrincipal me) {
        service.leave(me.id());
    }

    /** The caller's guild. Not in one: 404. */
    @GetMapping("/api/me/guild")
    public GuildResponse myGuild(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.guildOf(me.id());
    }

    /** The guild's members in the order they joined: name, Aura and what their avatar looks like. Members only; anyone else gets 404. */
    @GetMapping("/api/guilds/{guildId}/members")
    public List<GuildService.MemberEntry> members(@PathVariable long guildId,
                                                  @AuthenticationPrincipal AppUserPrincipal me) {
        return service.members(me.id(), guildId);
    }

    record CreateGuildRequest(@NotBlank @Size(max = 64) String name) { }

    record JoinGuildRequest(@NotBlank @Size(max = 16) String inviteCode) { }
}
