package io.github.vojtechjanku.overpowered.guild;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.GetMapping;



@RestController 
public class GuildController {

    private final GuildRepository guilds;
    private final GuildService service;
    
    public GuildController(GuildRepository guilds, GuildService service) {
        this.guilds = guilds;
        this.service = service;
    }

    @PostMapping("/api/guilds")
    public String create(String name) {
        return name;
    }

    @PostMapping("/api/guilds/join")
    public void join( @Valid @RequestParam String inviteCode, @AuthenticationPrincipal AppUserPrincipal me ) {
        service.join(inviteCode, me.id());
    }

    @PostMapping("/api/guilds/leave")
    public GuildResponse leave(Long guildId, @AuthenticationPrincipal AppUserPrincipal me ) {
        return new GuildResponse(null, null);
    }

    @GetMapping("api/me/guild")
    public GuildResponse myGuild(@AuthenticationPrincipal AppUserPrincipal me) {
        return new GuildResponse(null, null);
    }
    
    


    

    public record GuildResponse( String code, String name ) {}
 

}
