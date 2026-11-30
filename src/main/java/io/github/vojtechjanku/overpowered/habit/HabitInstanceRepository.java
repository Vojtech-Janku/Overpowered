package io.github.vojtechjanku.overpowered.habit;

import org.springframework.data.jpa.repository.JpaRepository;

public interface HabitInstanceRepository extends JpaRepository<HabitInstance, Long> { }
