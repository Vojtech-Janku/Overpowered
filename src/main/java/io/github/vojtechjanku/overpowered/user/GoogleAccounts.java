package io.github.vojtechjanku.overpowered.user;

import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/** Which player a Google account belongs to: at most one, and a player has at most one (V51). */
@Service
class GoogleAccounts {

    private final AppUserRepository users;

    GoogleAccounts(AppUserRepository users) {
        this.users = users;
    }

    /**
     * The player this account logs in. The first time that can be a player who has confirmed the
     * same email here, if Google vouches for it; they are connected from then on.
     */
    @Transactional
    public Optional<AppUser> playerOf(GoogleAccount account) {
        Optional<AppUser> connected = users.findByGoogleId(account.id());
        if (connected.isPresent() || !account.vouched()) {
            return connected;
        }
        Optional<AppUser> sameEmail = users.findByEmail(account.email());
        // One who is connected to another account of theirs stays so; the email lets them in too.
        sameEmail.filter(user -> user.getGoogleId() == null).ifPresent(user -> user.setGoogleId(account.id()));
        return sameEmail;
    }

    @Transactional(readOnly = true)
    public boolean isPlayersEmail(String email) {
        return email != null && users.findByEmail(email).isPresent();
    }

    @Transactional(readOnly = true)
    public boolean isConnected(long userId) {
        return users.findById(userId).orElseThrow().getGoogleId() != null;
    }

    /** False if the account is another player's. The caller has made sure it is the player who asks. */
    public boolean connect(long userId, GoogleAccount account) {
        AppUser user = users.findById(userId).orElseThrow();
        user.setGoogleId(account.id());
        try {
            users.saveAndFlush(user);
            return true;
        } catch (DataIntegrityViolationException e) {
            return false;
        }
    }

    /** 409 for a player without a password, who couldn't log in any more. */
    @Transactional
    public void disconnect(long userId) {
        AppUser user = users.findById(userId).orElseThrow();
        if (!user.hasPassword()) {
            throw new ErrorResponseException(HttpStatus.CONFLICT,
                    ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Set a password first"), null);
        }
        user.setGoogleId(null);
    }
}
