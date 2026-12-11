package io.github.vojtechjanku.overpowered.activity;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityRepository extends JpaRepository<Activity, Long> {

    Optional<Activity> findByUserIdAndClientRequestId(Long userId, UUID clientRequestId);
}
