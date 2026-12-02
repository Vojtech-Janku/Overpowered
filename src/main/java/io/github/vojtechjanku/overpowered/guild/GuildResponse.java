package io.github.vojtechjanku.overpowered.guild;

/** A guild as its members see it. The id is what the raid and leaderboard URLs take. */
public record GuildResponse(Long id, String name, String inviteCode, long memberCount) {

    static GuildResponse of(Guild guild, long memberCount) {
        return new GuildResponse(guild.getId(), guild.getName(), guild.getInviteCode(), memberCount);
    }
}
