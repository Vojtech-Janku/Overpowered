package io.github.vojtechjanku.overpowered.activity;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;


@RequestMapping("/api/activities")
@RestController
public class ActivityController {


    @GetMapping
    public String activity(@RequestParam String param) {
        return new String();
    }

    @PostMapping
    public String postActivity(@RequestBody String entity) {
        //TODO: process POST request
        
        return entity;
    }
    
    
}
