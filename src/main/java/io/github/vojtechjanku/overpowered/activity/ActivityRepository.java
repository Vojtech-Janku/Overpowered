package io.github.vojtechjanku.overpowered.activity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityRepository extends JpaRepository<Activity, Long> {

    List<Activity> findByUserIdOrderByCreatedAtDesc(Long userId); 
    Optional<Activity> findByUserIdAndClientRequestId(Long userId, UUID clientRequestId);

 }
