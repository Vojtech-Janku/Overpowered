package io.github.vojtechjanku.overpowered.user;

import java.util.Locale;
import java.util.Optional;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Tells Spring Security how to find a user at login. Spring Boot sees this bean and the
 * PasswordEncoder bean and wires them into form login; the password check itself is Spring's.
 */
@Service
class AppUserDetailsService implements UserDetailsService {

    private final AppUserRepository users;

    AppUserDetailsService(AppUserRepository users) {
        this.users = users;
    }

    /** {@code login} is a username or a confirmed email. */
    @Override
    public UserDetails loadUserByUsername(String login) {
        return find(users, login)
                .map(AppUserPrincipal::new)
                .orElseThrow(() -> new UsernameNotFoundException("No such user"));
    }

    /** The player with this username or confirmed email. A username can't hold an @. */
    static Optional<AppUser> find(AppUserRepository users, String login) {
        return login.contains("@")
                ? users.findByEmailIgnoreCase(login)
                : users.findByUsername(login.toLowerCase(Locale.ROOT));
    }
}
