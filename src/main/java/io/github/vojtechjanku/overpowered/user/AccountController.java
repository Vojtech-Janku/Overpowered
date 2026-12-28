package io.github.vojtechjanku.overpowered.user;

import io.github.vojtechjanku.overpowered.user.AccountService.PlayerEmail;
import io.github.vojtechjanku.overpowered.user.MeController.MeResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the player logs in with (the nickname, the password, and the email, which nobody else ever
 * sees), and the preferences: when their day ends, and the bell at the wall.
 */
@RestController
@RequestMapping("/api/me")
class AccountController {

    private final AccountService accounts;
    private final PlayerRememberMe rememberMe;
    private final SessionRegistry sessions;

    AccountController(AccountService accounts, PlayerRememberMe rememberMe, SessionRegistry sessions) {
        this.accounts = accounts;
        this.rememberMe = rememberMe;
        this.sessions = sessions;
    }

    /** Both the login and the name others see. 409 if another player has it. */
    @PatchMapping("/nickname")
    MeResponse changeNickname(@Valid @RequestBody NicknameRequest body, Authentication login,
                              @AuthenticationPrincipal AppUserPrincipal me,
                              HttpServletRequest request, HttpServletResponse response) {
        AppUser user = accounts.changeNickname(me.id(), body.nickname());
        // An older cookie holds the name and ends with it; see PlayerRememberMe.
        rememberMe.loginSuccess(request, response, login);
        return MeResponse.of(user);
    }

    /** Logs the player's other devices out and keeps this one. 403 if {@code current} is wrong. */
    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@Valid @RequestBody PasswordRequest body, Authentication login,
                        @AuthenticationPrincipal AppUserPrincipal me,
                        HttpServletRequest request, HttpServletResponse response) {
        accounts.changePassword(me.id(), body.current(), body.password());
        String here = request.getSession().getId();
        sessions.getAllSessions(me, false).stream()
                .filter(session -> !session.getSessionId().equals(here))
                .forEach(SessionInformation::expireNow);
        // Every remember-me cookie ended with the old password, this device's too.
        rememberMe.loginSuccess(request, response, login);
    }

    /** When the player's day ends. It starts with their next day. 400 for an unknown time zone. */
    @PutMapping("/day")
    MeResponse changeDay(@Valid @RequestBody DayRequest body, @AuthenticationPrincipal AppUserPrincipal me) {
        return MeResponse.of(accounts.changeDay(me.id(), body.timezone(), body.endsAt()));
    }

    /** Whether a bell rings at the end of staring into a wall. */
    @PutMapping("/wall-bell")
    MeResponse setWallBell(@Valid @RequestBody WallBellRequest body, @AuthenticationPrincipal AppUserPrincipal me) {
        return MeResponse.of(accounts.setWallBell(me.id(), body.on()));
    }

    @GetMapping("/email")
    PlayerEmail email(@AuthenticationPrincipal AppUserPrincipal me) {
        return accounts.email(me.id());
    }

    /** Sends a link to the new address. 403 for a wrong password, 429 for too many emails. */
    @PutMapping("/email")
    PlayerEmail changeEmail(@Valid @RequestBody EmailRequest request, @AuthenticationPrincipal AppUserPrincipal me) {
        return accounts.changeEmail(me.id(), request.email(), request.password());
    }

    @DeleteMapping("/email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeEmail(@AuthenticationPrincipal AppUserPrincipal me) {
        accounts.removeEmail(me.id());
    }

    record NicknameRequest(
            @NotNull @Pattern(regexp = RegistrationRequest.USERNAME, message = RegistrationRequest.USERNAME_RULE)
            String nickname) {
    }

    record PasswordRequest(@NotBlank String current, @NewPassword String password) {
    }

    /** {@code endsAt} is a full hour counted from midnight: from -2, ten in the evening, to 4 in the morning. */
    record DayRequest(@NotNull @Min(-2) @Max(4) Integer endsAt, @NotBlank String timezone) {
    }

    record WallBellRequest(@NotNull Boolean on) {
    }

    record EmailRequest(
            @NotNull @Size(max = 254) @Pattern(regexp = RegistrationRequest.EMAIL, message = "an email address")
            String email,
            @NotBlank String password) {
    }
}
