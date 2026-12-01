package io.github.vojtechjanku.overpowered.guild;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GuildRepository extends JpaRepository<Guild, Long> {

    Optional<Guild> findByInviteCode(String inviteCode);

    boolean existsByInviteCode(String inviteCode);
}