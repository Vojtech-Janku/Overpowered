package io.github.vojtechjanku.overpowered.guild;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;

@RestController
public class RaidController {

    private final RaidService raids;

    public RaidController(RaidService raids) {
        this.raids = raids;
    }

    /** This week's raid, created on the first request of the week. Members only; anyone else gets 404. */
    @GetMapping("/api/guilds/{guildId}/raid")
    public RaidResponse raid(@PathVariable long guildId, @AuthenticationPrincipal AppUserPrincipal me) {
        return raids.raidFor(me.id(), guildId);
    }

    /** The raid of my guild, for the Dungeon. Not in a guild: 204, nothing to show rather than an error. */
    @GetMapping("/api/me/raid")
    public ResponseEntity<RaidResponse> myRaid(@AuthenticationPrincipal AppUserPrincipal me) {
        return raids.raidOf(me.id())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
