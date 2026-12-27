package io.github.vojtechjanku.overpowered.user;

import io.github.vojtechjanku.overpowered.user.AccountService.PlayerEmail;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The player's own email, for a forgotten password. Nobody else ever sees it. */
@RestController
@RequestMapping("/api/me/email")
class PlayerEmailController {

    private final AccountService accounts;

    PlayerEmailController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    PlayerEmail email(@AuthenticationPrincipal AppUserPrincipal me) {
        return accounts.email(me.id());
    }

    /** Sends a link to the new address. 403 for a wrong password, 429 for too many emails. */
    @PutMapping
    PlayerEmail change(@Valid @RequestBody EmailRequest request, @AuthenticationPrincipal AppUserPrincipal me) {
        return accounts.changeEmail(me.id(), request.email(), request.password());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AppUserPrincipal me) {
        accounts.removeEmail(me.id());
    }

    record EmailRequest(
            @NotNull @Size(max = 254) @Pattern(regexp = RegistrationRequest.EMAIL, message = "an email address")
            String email,
            @NotBlank String password) {
    }
}
