package io.github.vojtechjanku.overpowered.user;

import java.util.Collection;
import java.util.List;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The logged-in user as Spring Security keeps it in the session. It carries the database id,
 * so a controller can take {@code @AuthenticationPrincipal AppUserPrincipal me} and query by
 * {@code me.id()} without first looking the user up by name.
 */
public final class AppUserPrincipal implements UserDetails, CredentialsContainer {

    private static final List<GrantedAuthority> AUTHORITIES = List.of(new SimpleGrantedAuthority("ROLE_USER"));

    private final long id;
    private final String username;
    private String passwordHash;

    AppUserPrincipal(AppUser user) {
        this(user, user.getUsername());
    }

    /** {@code username} is what the login held; it may be older than the player's nickname. */
    AppUserPrincipal(AppUser user, String username) {
        this.id = user.getId();
        this.username = username;
        this.passwordHash = user.getPasswordHash();
    }

    AppUserPrincipal(AppUser user, String username, String passwordHash) {
        this.id = user.getId();
        this.username = username;
        this.passwordHash = passwordHash;
    }

    public long id() {
        return id;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return AUTHORITIES;
    }

    /** By player: the session registry finds every device of a player by this. */
    @Override
    public boolean equals(Object other) {
        return other instanceof AppUserPrincipal principal && principal.id == id;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(id);
    }

    /** Spring calls this after a successful login, so the hash does not sit in the session. */
    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }
}
