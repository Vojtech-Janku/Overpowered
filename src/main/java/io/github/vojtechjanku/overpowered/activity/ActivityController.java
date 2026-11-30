package io.github.vojtechjanku.overpowered.activity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.vojtechjanku.overpowered.user.AppUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;


@RequestMapping("/api/activities")
@RestController
public class ActivityController {

    private final ActivityService service;
    private final ActivityRepository activities;

    public ActivityController(ActivityService service, ActivityRepository activities) {
        this.service = service;
        this.activities = activities;
    }

    @PostMapping
    public ResponseEntity<ActivityResponse> log(@Valid @RequestBody ActivityRequest request, 
                                                @AuthenticationPrincipal AppUserPrincipal me) {
        var result = service.log(me.id(), request.activityTypeCode(), request.amount(), 
                                request.clientRequestId(), null);
        var status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(ActivityResponse.of(result.activity()));
    }

    @GetMapping
    public List<ActivityResponse> list(@AuthenticationPrincipal AppUserPrincipal me) {
        return activities.findByUserIdOrderByCreatedAtDesc(me.id())
                .stream().map(ActivityResponse::of).toList();
    }
    
    record ActivityRequest(@NotBlank String activityTypeCode,
                           @NotNull @Positive BigDecimal amount,
                           @NotNull UUID clientRequestId) { }
    
    record ActivityResponse(Long id, String activityTypeCode, BigDecimal amount, Instant createdAt) {
        static ActivityResponse of(Activity a) {
            return new ActivityResponse(a.getId(), a.getActivityTypeCode(), a.getAmount(), a.getCreatedAt());
        }
    }
}
