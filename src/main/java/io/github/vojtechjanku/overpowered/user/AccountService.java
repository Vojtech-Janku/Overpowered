package io.github.vojtechjanku.overpowered.user;

import java.time.Clock;
import java.time.ZoneId;
import java.util.Optional;

import io.github.vojtechjanku.overpowered.user.AccountLinks.Purpose;
import io.github.vojtechjanku.overpowered.user.AccountLinks.UsedLink;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * What a player logs in with: the nickname, the password, and the email, which also replaces a
 * forgotten password. And when their day ends.
 */
@Service
public class AccountService {

    /** {@code email} is confirmed; {@code pending} has a link waiting in its mailbox. */
    public record PlayerEmail(boolean available, String email, String pending) { }

    private final AppUserRepository users;
    private final AccountLinks links;
    private final AccountMail mail;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    AccountService(AppUserRepository users, AccountLinks links, AccountMail mail, PasswordEncoder passwordEncoder,
                   Clock clock) {
        this.users = users;
        this.links = links;
        this.mail = mail;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    /** The database's UNIQUE is the one real check, as at registration. */
    @Transactional
    public AppUser changeNickname(long userId, String nickname) {
        AppUser user = users.findById(userId).orElseThrow();
        user.rename(nickname);
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw problem(HttpStatus.CONFLICT, "Nickname '%s' is taken".formatted(nickname));
        }
    }

    /** The caller logs the player's other devices out. */
    @Transactional
    public void changePassword(long userId, String current, String password) {
        AppUser user = users.findById(userId).orElseThrow();
        requirePassword(user, current);
        setPassword(user, password);
    }

    @Transactional
    public AppUser changeDay(long userId, String timezone, int endsAt) {
        AppUser user = users.findById(userId).orElseThrow();
        user.changeDay(ianaZone(timezone), endsAt, clock);
        return users.save(user);
    }

    @Transactional
    public AppUser setWallBell(long userId, boolean on) {
        AppUser user = users.findById(userId).orElseThrow();
        user.setWallBell(on);
        return users.save(user);
    }

    /** Accepts region ids (Europe/Prague) only, not fixed offsets (+01:00), which ignore summer time. */
    static ZoneId ianaZone(String id) {
        if (!ZoneId.getAvailableZoneIds().contains(id)) {
            throw problem(HttpStatus.BAD_REQUEST, "Unknown timezone '%s'".formatted(id));
        }
        return ZoneId.of(id);
    }

    @Transactional(readOnly = true)
    public boolean hasPassword(long userId) {
        return users.findById(userId).orElseThrow().hasPassword();
    }

    /** 403 for a wrong one, and for a player who has none. */
    @Transactional(readOnly = true)
    public void checkPassword(long userId, String password) {
        requirePassword(users.findById(userId).orElseThrow(), password);
    }

    private void setPassword(AppUser user, String password) {
        user.setPasswordHash(passwordEncoder.encode(password));
        // An older email must not undo the new password.
        links.end(Purpose.RESET_PASSWORD, user.getId());
    }

    private void requirePassword(AppUser user, String password) {
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw problem(HttpStatus.FORBIDDEN, "Wrong password");
        }
    }

    /**
     * Whether to remind the player to add an email: there is none, not even one waiting to be
     * confirmed. It is for a forgotten password, so not a player who logs in with Google only.
     */
    @Transactional(readOnly = true)
    public boolean emailMissing(AppUser user) {
        return mail.available() && user.hasPassword() && user.getEmail() == null
                && links.unconfirmedEmail(user.getId()).isEmpty();
    }

    @Transactional(readOnly = true)
    public PlayerEmail email(long userId) {
        return emailOf(users.findById(userId).orElseThrow());
    }

    private PlayerEmail emailOf(AppUser user) {
        return new PlayerEmail(mail.available(), user.getEmail(), links.unconfirmedEmail(user.getId()).orElse(null));
    }

    /**
     * Sends a link to {@code email}; the address counts once the player opens it. It takes the
     * password: with their own address on it, whoever picks up an unlocked phone could take the
     * account over for good.
     */
    @Transactional
    public PlayerEmail changeEmail(long userId, String email, String password) {
        requireMail();
        AppUser user = users.findById(userId).orElseThrow();
        requirePassword(user, password);
        if (!sendConfirmation(user, email)) {
            throw problem(HttpStatus.TOO_MANY_REQUESTS, "Too many emails to this address, try again in an hour");
        }
        return emailOf(user);
    }

    /** A new player's email. It never stops a registration: they can add it later just as well. */
    @Transactional
    public void emailAtRegistration(AppUser user, String email) {
        if (email != null && !email.isBlank() && mail.available()) {
            sendConfirmation(user, email);
        }
    }

    private boolean sendConfirmation(AppUser user, String email) {
        if (!links.canSendTo(email)) {
            return false;
        }
        links.end(Purpose.CONFIRM_EMAIL, user.getId());
        links.send(Purpose.CONFIRM_EMAIL, user.getId(), user.getUsername(), email);
        return true;
    }

    /**
     * 409 if the address is another player's. Only here, because only the owner of the mailbox gets
     * this far: asking for it or registering with it must not tell a stranger who plays. The link
     * then stays good, in case the other player lets the address go.
     */
    @Transactional
    public void confirmEmail(String token) {
        UsedLink link = use(Purpose.CONFIRM_EMAIL, token);
        AppUser user = users.findById(link.userId()).orElseThrow();
        user.setEmail(link.email());
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw problem(HttpStatus.CONFLICT, "Another player has this email");
        }
        // A link in the old mailbox must not open the account any more.
        links.end(Purpose.RESET_PASSWORD, link.userId());
    }

    /** 409 for a player without a password: the email is their only way to one. */
    @Transactional
    public void removeEmail(long userId) {
        AppUser user = users.findById(userId).orElseThrow();
        if (!user.hasPassword()) {
            throw problem(HttpStatus.CONFLICT, "Set a password first");
        }
        user.setEmail(null);
        links.end(Purpose.CONFIRM_EMAIL, userId);
        links.end(Purpose.RESET_PASSWORD, userId);
    }

    /**
     * Sends a link to the player with this username or email. Says nothing about whether there
     * was one: anybody can ask, and the answer would tell them who plays.
     */
    @Transactional
    public void forgotPassword(String player) {
        requireMail();
        AppUserDetailsService.find(users, player.strip())
                .filter(user -> user.getEmail() != null && links.canSendTo(user.getEmail()))
                .ifPresent(user ->
                        links.send(Purpose.RESET_PASSWORD, user.getId(), user.getUsername(), user.getEmail()));
    }

    /** Sets the new password and returns the player, whose devices the caller logs out. */
    @Transactional
    public AppUser resetPassword(String token, String password) {
        UsedLink link = use(Purpose.RESET_PASSWORD, token);
        AppUser user = users.findById(link.userId()).orElseThrow();
        setPassword(user, password);
        return user;
    }

    private UsedLink use(Purpose purpose, String token) {
        Optional<UsedLink> link = links.use(purpose, token);
        return link.orElseThrow(() -> problem(HttpStatus.GONE, "This link does not work any more"));
    }

    private void requireMail() {
        if (!mail.available()) {
            throw problem(HttpStatus.SERVICE_UNAVAILABLE, "This server does not send email");
        }
    }

    /** Spring MVC turns an ErrorResponseException into an RFC 9457 problem+json response. */
    private static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }
}
