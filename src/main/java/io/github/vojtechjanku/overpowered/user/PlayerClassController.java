package io.github.vojtechjanku.overpowered.user;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PlayerClassController {
    
    private final PlayerClassRepository classes;

    PlayerClassController(PlayerClassRepository classes) {
        this.classes = classes;
    }

    @GetMapping("/api/classes")
    List<PlayerClassResponse> classes() {
        return classes.findAll().stream().map(PlayerClassResponse::of).toList();
    }

    record PlayerClassResponse(String code, String name, String tagline) {

        static PlayerClassResponse of(PlayerClass playerClass) {
            return new PlayerClassResponse(playerClass.getCode(), playerClass.getName(),
                    playerClass.getTagline());
        }
    }
    
}
