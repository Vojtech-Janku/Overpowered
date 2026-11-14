package io.github.vojtechjanku.overpowered.user;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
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

    AuthController(RegistrationService registration) {
        this.registration = registration;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    MeController.MeResponse register(@Valid @RequestBody RegistrationRequest request) {
        return MeController.MeResponse.of(registration.register(request));
    }

    /** The static pages call this to get a token for their POSTs. */
    @GetMapping("/csrf")
    CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getParameterName(), token.getToken());
    }

    record CsrfResponse(String headerName, String parameterName, String token) {
    }
}
