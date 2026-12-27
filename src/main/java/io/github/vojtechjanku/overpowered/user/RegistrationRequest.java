package io.github.vojtechjanku.overpowered.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of POST /api/auth/register. Bean Validation rejects bad input with a 400 before the service runs. */
public record RegistrationRequest(
        @NotBlank
        @Pattern(regexp = USERNAME, message = USERNAME_RULE)
        String username,

        @NewPassword
        String password,

        @Size(max = 64)
        String displayName,

        /** IANA zone id, e.g. Europe/Prague. The register page fills it in from the browser. */
        @NotBlank
        String timezone,

        @NotBlank
        String classCode,

        /** To log in with and for a forgotten password. Empty only where the server can't send email. */
        @Size(max = 254) @Pattern(regexp = "|" + EMAIL, message = "an email address")
        String email) {

    static final String USERNAME = "[A-Za-z0-9_.-]{3,32}";
    static final String USERNAME_RULE = "3 to 32 letters, digits, '.', '_' or '-'";

    /**
     * One address and nothing more: no spaces, no second address after a comma. The lengths keep
     * the check quick: without them, a megabyte of dots would take it hours.
     */
    static final String EMAIL =
            "[^\\s@,;<>\"]{1,254}@[^\\s@,;<>\"]{1,254}\\.[^\\s@,;<>\"]{1,254}";
}
