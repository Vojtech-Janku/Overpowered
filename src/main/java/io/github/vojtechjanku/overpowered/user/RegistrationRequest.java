package io.github.vojtechjanku.overpowered.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of POST /api/auth/register. Bean Validation rejects bad input with a 400 before the service runs. */
public record RegistrationRequest(
        @NotBlank
        @Pattern(regexp = "[A-Za-z0-9_.-]{3,32}", message = "3 to 32 letters, digits, '.', '_' or '-'")
        String username,

        // BCrypt only uses the first 72 bytes of a password.
        @NotBlank @Size(min = 8, max = 72)
        String password,

        @NotBlank @Size(max = 64)
        String displayName,

        /** IANA zone id, e.g. Europe/Prague. The register page fills it in from the browser. */
        @NotBlank
        String timezone,

        @NotBlank
        String classCode) {
}
