package io.github.vojtechjanku.overpowered.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Registration and the CSRF token. Login and logout themselves are Spring Security's filters. */
@RestController
@RequestMapping("/api/auth")
class AuthController {

    private final RegistrationService registration;
    private final AccountService accounts;
    private final AccountMail mail;
    private final GoogleLogin google;
    private final SessionRegistry sessions;

    AuthController(RegistrationService registration, AccountService accounts, AccountMail mail,
                   GoogleLogin google, SessionRegistry sessions) {
        this.registration = registration;
        this.accounts = accounts;
        this.mail = mail;
        this.google = google;
        this.sessions = sessions;
    }

    /** A new player gives an email, but can play before confirming it. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    MeController.MeResponse register(@Valid @RequestBody RegistrationRequest request) {
        if (mail.available() && (request.email() == null || request.email().isEmpty())) {
            throw new ErrorResponseException(HttpStatus.BAD_REQUEST,
                    ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "An email is needed"), null);
        }
        return MeController.MeResponse.of(registration.register(request));
    }

    /** The static pages call this to get a token for their POSTs. */
    @GetMapping("/csrf")
    CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getParameterName(), token.getToken());
    }

    /** What the login and register pages may offer: email only where the server can send it, Google where it has its keys. */
    @GetMapping("/options")
    OptionsResponse options() {
        return new OptionsResponse(mail.available(), google.available());
    }

    /** Sends a link to the player's email. The answer is the same when there is no such player. */
    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        accounts.forgotPassword(request.player());
    }

    /** Sets a new password with the link's token and logs the player out everywhere. 410 for a link that has ended. */
    @PostMapping("/password/reset")
    ResetPasswordResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        AppUser user = accounts.resetPassword(request.token(), request.password());
        // The remember-me cookies end by themselves: they are signed with the old password.
        sessions.getAllSessions(new AppUserPrincipal(user), false).forEach(SessionInformation::expireNow);
        return new ResetPasswordResponse(user.getUsername());
    }

    /** Confirms the email with the link's token. 410 for a link that has ended. */
    @PostMapping("/email/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void confirmEmail(@Valid @RequestBody ConfirmEmailRequest request) {
        accounts.confirmEmail(request.token());
    }

    record OptionsResponse(boolean email, boolean google) {
    }

    /** {@code player} is a username or an email. */
    record ForgotPasswordRequest(@NotBlank @Size(max = 254) String player) {
    }

    record ResetPasswordRequest(@NotBlank String token, @NewPassword String password) {
    }

    record ResetPasswordResponse(String username) {
    }

    record ConfirmEmailRequest(@NotBlank String token) {
    }

    record CsrfResponse(String headerName, String parameterName, String token) {
    }
}
