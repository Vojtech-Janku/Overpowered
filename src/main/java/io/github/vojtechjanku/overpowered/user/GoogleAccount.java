package io.github.vojtechjanku.overpowered.user;

import java.io.Serializable;
import java.util.Locale;

import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * A Google account whose owner has just been at Google.
 *
 * @param id      Google's own id of it, which never changes
 * @param email   null if Google hasn't checked it
 * @param vouched whether the address is surely still theirs: Google runs its mail. It checked any
 *                other address only once, and the mailbox may have gone to somebody else since.
 */
record GoogleAccount(String id, String email, boolean vouched) implements Serializable {

    /** The rule is Google's: https://developers.google.com/identity/gsi/web/guides/verify-google-id-token */
    static GoogleAccount of(OidcUser user) {
        String email = Boolean.TRUE.equals(user.getEmailVerified()) ? user.getEmail() : null;
        boolean googlesMail = email != null
                && (email.toLowerCase(Locale.ROOT).endsWith("@gmail.com") || user.getClaimAsString("hd") != null);
        return new GoogleAccount(user.getSubject(), email, googlesMail);
    }
}
