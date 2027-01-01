package io.github.vojtechjanku.overpowered.user;

import io.github.vojtechjanku.overpowered.user.MeController.MeResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What the pages need for "Continue with Google". The way to Google and back is {@link GoogleLogin}'s. */
@RestController
@RequestMapping("/api")
class GoogleController {

    private final GoogleLogin google;
    private final GoogleAccounts googleAccounts;
    private final AccountService accounts;
    private final RegistrationService registration;

    GoogleController(GoogleLogin google, GoogleAccounts googleAccounts, AccountService accounts,
                     RegistrationService registration) {
        this.google = google;
        this.googleAccounts = googleAccounts;
        this.accounts = accounts;
        this.registration = registration;
    }

    /** Whether somebody has just come from Google and is nobody here yet. */
    @GetMapping("/auth/google")
    WaitingResponse waiting(HttpServletRequest request) {
        return google.waiting(request)
                .map(account -> new WaitingResponse(true, account.email()))
                .orElse(new WaitingResponse(false, null));
    }

    /** Registers them and logs them in. 409 for a taken nickname, 410 once their visit to Google is forgotten. */
    @PostMapping("/auth/register/google")
    @ResponseStatus(HttpStatus.CREATED)
    MeResponse register(@Valid @RequestBody GoogleRegistrationRequest body,
                        HttpServletRequest request, HttpServletResponse response) {
        GoogleAccount account = google.waiting(request).orElseThrow(() -> new ErrorResponseException(HttpStatus.GONE,
                ProblemDetail.forStatusAndDetail(HttpStatus.GONE, "Continue with Google once more"), null));
        AppUser user = registration.register(body, account);
        google.logIn(user, request, response);
        return MeResponse.of(user);
    }

    @GetMapping("/me/google")
    GoogleResponse google(@AuthenticationPrincipal AppUserPrincipal me) {
        return new GoogleResponse(google.available(), googleAccounts.isConnected(me.id()), accounts.hasPassword(me.id()));
    }

    /**
     * The page goes on to {@code /oauth2/authorization/google?connect}. It takes the password, as a
     * new email does: whoever picks up an unlocked phone could connect an account of theirs. 403 for a wrong one.
     */
    @PostMapping("/me/google")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void connect(@Valid @RequestBody ConnectRequest body, @AuthenticationPrincipal AppUserPrincipal me,
                 HttpServletRequest request) {
        accounts.checkPassword(me.id(), body.password());
        google.willConnect(me.id(), request);
    }

    /** 409 for a player who has no password to log in with instead. */
    @DeleteMapping("/me/google")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disconnect(@AuthenticationPrincipal AppUserPrincipal me) {
        googleAccounts.disconnect(me.id());
    }

    /** {@code email} is the Google account's, for the page to show whose it is. Null if Google hasn't checked it. */
    record WaitingResponse(boolean waiting, String email) {
    }

    /** {@code password} is false for a player who registered through Google and hasn't set one. */
    record GoogleResponse(boolean available, boolean connected, boolean password) {
    }

    record GoogleRegistrationRequest(
            @NotNull @Pattern(regexp = RegistrationRequest.USERNAME, message = RegistrationRequest.USERNAME_RULE)
            String username,
            @NotBlank String timezone,
            @NotBlank String classCode) {
    }

    record ConnectRequest(@NotBlank String password) {
    }
}
