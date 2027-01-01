package io.github.vojtechjanku.overpowered.user;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.rememberme.TokenBasedRememberMeServices;
import org.springframework.stereotype.Component;

/**
 * The cookie that keeps a player logged in. Spring's own holds the username, so a new nickname
 * would log every device out; this one holds the player's id. Both are signed with the password's
 * hash: a new password ends them, a first one too.
 *
 * <p>Cookies from before the nickname could change hold the username. They work until it changes.
 */
@Component
class PlayerRememberMe extends TokenBasedRememberMeServices {

    private static final Duration STAY_LOGGED_IN = Duration.ofDays(30);

    /** Before the id. No username can hold it, so the two kinds of cookies can't be mixed up. */
    private static final String ID = "#";

    /** In place of the hash for a player who logs in with Google only. Spring sets no cookie without one. */
    private static final String NO_PASSWORD = "no password";

    /** {@code key} signs the cookie; anyone who knows it could forge one, so production sets its own. */
    PlayerRememberMe(@Value("${overpowered.remember-me-key}") String key, AppUserRepository users) {
        super(key, inCookie -> remembered(inCookie, users));
        setAlwaysRemember(true);
        setTokenValiditySeconds((int) STAY_LOGGED_IN.toSeconds());
    }

    private static UserDetails remembered(String inCookie, AppUserRepository users) {
        // Anybody can send a made-up cookie, so what looks like an id may not be a number.
        var user = inCookie.matches(ID + "\\d{1,18}")
                ? users.findById(Long.valueOf(inCookie.substring(ID.length())))
                : users.findByUsername(inCookie);
        // Spring checks the signature with the principal's name, so that has to be what the cookie holds.
        return user.map(u -> new AppUserPrincipal(u, inCookie, u.hasPassword() ? u.getPasswordHash() : NO_PASSWORD))
                .orElseThrow(() -> new UsernameNotFoundException("No such user"));
    }

    @Override
    protected String retrieveUserName(Authentication login) {
        return ID + ((AppUserPrincipal) login.getPrincipal()).id();
    }

    /** Never the one in the session, which may be older than a new password: Spring then loads it. */
    @Override
    protected String retrievePassword(Authentication login) {
        return null;
    }
}
