package io.github.vojtechjanku.overpowered.skill;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.skill.SkillService.SkillResult;
import io.github.vojtechjanku.overpowered.skill.SkillService.SkillView;
import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;

@RestController
public class SkillController {

    private final SkillService service;

    public SkillController(SkillService service) {
        this.service = service;
    }

    /** My class's skill and whether it is charged. */
    @GetMapping("/api/me/skill")
    public SkillView skill(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.view(me.id());
    }

    /** Uses my skill on my guild's boss. 409 without a guild, a boss to fight or a charge. */
    @PostMapping("/api/me/skill")
    public SkillResult use(@AuthenticationPrincipal AppUserPrincipal me) {
        return service.use(me.id());
    }
}
