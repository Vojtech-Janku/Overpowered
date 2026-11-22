package io.github.vojtechjanku.overpowered.progression;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.progression.StatusService.StatusResponse;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;


@RestController 
public class StatusController {

    private final StatusService service;

    public StatusController(StatusService service) {
        this.service = service;
    }


    @GetMapping("/api/me/status")
    public StatusResponse status(@AuthenticationPrincipal AppUserPrincipal me) {
        var result = service.status( me.id() );
        return result;
    }

}
