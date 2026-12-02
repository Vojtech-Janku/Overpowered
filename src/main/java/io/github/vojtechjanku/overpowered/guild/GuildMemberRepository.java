package io.github.vojtechjanku.overpowered.guild;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

/** The id is the player's id, so {@code findById(userId)} is "which guild is this player in". */
public interface GuildMemberRepository extends JpaRepository<GuildMember, Long> {

    List<GuildMember> findByGuildIdOrderByJoinedAt(Long guildId);

    long countByGuildId(Long guildId);
}