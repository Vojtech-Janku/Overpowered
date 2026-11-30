package io.github.vojtechjanku.overpowered.guild;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import io.github.vojtechjanku.overpowered.guild.GuildController.GuildResponse;

@Service 
public class GuildService {

    private final GuildRepository guilds;
    private final GuildMemberRepository members;
    private final JdbcClient jdbc;
    private final Clock clock;

    

    public GuildService(GuildRepository guilds, GuildMemberRepository members, JdbcClient jdbc, Clock clock) {
        this.guilds = guilds;
        this.members = members;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional 
    public void join(String inviteCode, Long userId) {
        var guild = guilds.findByInviteCode(inviteCode).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invite code invalid."));

        if (members.existsById(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User is already in a guild");
        }
        
        members.save(new GuildMember(userId, guild.getId(), clock.instant()));
    }
}
