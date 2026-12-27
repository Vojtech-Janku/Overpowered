package io.github.vojtechjanku.overpowered.user;

import java.time.Clock;
import java.time.ZoneId;
import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

import io.github.vojtechjanku.overpowered.habit.HabitService;

@Service
public class RegistrationService {

    private final AppUserRepository users;
    private final PlayerClassRepository classes;
    private final PasswordEncoder passwordEncoder;
    private final HabitService habitService;
    private final AccountService accounts;
    private final Clock clock;

    RegistrationService(AppUserRepository users, PlayerClassRepository classes, 
                        PasswordEncoder passwordEncoder, HabitService habitService,
                        AccountService accounts, Clock clock) {
        this.users = users;
        this.classes = classes;
        this.passwordEncoder = passwordEncoder;
        this.habitService = habitService;
        this.accounts = accounts;
        this.clock = clock;
    }

    /**
     * A new player with their class's starter habits, already on today's list: nothing to set up
     * (the spec's rule 3). One transaction, so a player never exists without their habits.
     */
    @Transactional
    public AppUser register(RegistrationRequest request) {
        ZoneId timezone = parseIanaZone(request.timezone());
        String classCode = checkClassExists(request.classCode());
        String displayName = request.displayName();
        if (displayName == null || displayName.isBlank()) {
            displayName = request.username();
        } else {
            displayName = displayName.strip();
        }

        var user = new AppUser(
                request.username().toLowerCase(Locale.ROOT),
                passwordEncoder.encode(request.password()),
                displayName,
                timezone,
                clock.instant(),
                classCode);
        // No "does this username exist?" query first: two requests could both pass it. The UNIQUE
        // constraint in the database is the one real check, so we insert and translate its error.
        AppUser saved;
        try {
            saved = users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw problem(HttpStatus.CONFLICT, "Username '%s' is taken".formatted(user.getUsername()));
        }
        habitService.addStarterHabits(saved);
        accounts.emailAtRegistration(saved, request.email());
        return saved;
    }

    /** Accepts region ids (Europe/Prague) only, not fixed offsets (+01:00), which ignore summer time. */
    private static ZoneId parseIanaZone(String id) {
        if (!ZoneId.getAvailableZoneIds().contains(id)) {
            throw problem(HttpStatus.BAD_REQUEST, "Unknown timezone '%s'".formatted(id));
        }
        return ZoneId.of(id);
    }

    private String checkClassExists(String classCode ) {
        if (!classes.existsById(classCode)) {
            throw problem(HttpStatus.BAD_REQUEST, "Unknown class '%s'".formatted(classCode));
        }
        return classCode;
    }

    /** Spring MVC turns an ErrorResponseException into an RFC 9457 problem+json response. */
    private static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }
}
