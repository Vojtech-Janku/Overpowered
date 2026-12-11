package io.github.vojtechjanku.overpowered.mission;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.mission.MissionService.MissionCompletion;
import io.github.vojtechjanku.overpowered.mission.MissionService.MissionView;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;

@RestController
public class MissionController {

    private final MissionService service;

    public MissionController(MissionService service) {
        this.service = service;
    }

    @GetMapping("/api/missions/today")
    public MissionView today(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.today(me.id());
    }

    @PostMapping("/api/missions/today/complete")
    public MissionCompletion complete(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.complete(me.id());
    }
}
