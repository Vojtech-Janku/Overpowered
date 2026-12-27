package io.github.vojtechjanku.overpowered.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.session.HttpSessionEventPublisher;

/**
 * Session-cookie login for a same-origin frontend: Spring's form login, CSRF on, no JWT.
 *
 * <p>The pages are static files, so they cannot have the CSRF token rendered into them.
 * Instead they fetch it from {@code GET /api/auth/csrf} and send it back as the
 * {@code _csrf} form field (login, logout) or the {@code X-CSRF-TOKEN} header (JSON calls).
 *
 * <p>Every login also sets a remember-me cookie, so a player stays logged in for 30 days: a habit
 * app is opened once or twice a day, and the session alone would end after 30 idle minutes and
 * with every restart of the server.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    private static final Duration STAY_LOGGED_IN = Duration.ofDays(30);

    /** Signs the remember-me cookie; anyone who knows it could forge one, so production sets its own. */
    private final String rememberMeKey;

    SecurityConfig(@Value("${overpowered.remember-me-key}") String rememberMeKey) {
        this.rememberMeKey = rememberMeKey;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SessionRegistry sessions) {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login.html", "/register.html", "/css/**", "/js/**", "/img/**").permitAll()
                        // The PWA files: the browser fetches them without a session, and a
                        // redirect to the login page instead would make the app uninstallable.
                        .requestMatchers("/manifest.webmanifest", "/sw.js", "/icons/**", "/favicon.ico").permitAll()
                        // Which Android app is ours (android/README.md): the phone reads it without a login.
                        .requestMatchers("/.well-known/assetlinks.json").permitAll()
                        // The pages the links in our emails open.
                        .requestMatchers("/reset.html", "/confirm-email.html").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf", "/api/auth/options").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/classes").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/password/*",
                                "/api/auth/email/confirm").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/actuator/health", "/error").permitAll()
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login.html")
                        .loginProcessingUrl("/login")
                        .defaultSuccessUrl("/", true)
                        .failureUrl("/login.html?error")
                        .permitAll())
                // Logout clears this cookie as well as the session.
                .rememberMe(remember -> remember
                        .key(rememberMeKey)
                        .alwaysRemember(true)
                        .tokenValiditySeconds((int) STAY_LOGGED_IN.toSeconds()))
                // No limit on devices. The registry knows them all, so a new password can log them out.
                // Such a device is sent to the same address once more, now as nobody: an open page
                // still loads, and anything else ends as it does without a login.
                .sessionManagement(session -> session
                        .maximumSessions(-1)
                        .sessionRegistry(sessions)
                        .expiredSessionStrategy(expired -> expired.getResponse()
                                .sendRedirect(expired.getRequest().getRequestURI())))
                .logout(logout -> logout.logoutSuccessUrl("/login.html?logout"))
                // A browser page that needs a login is redirected to the login page;
                // an API call gets a plain 401 that the JavaScript can react to.
                .exceptionHandling(ex -> ex.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        PathPatternRequestMatcher.withDefaults().matcher("/api/**")));
        return http.build();
    }

    @Bean
    SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /** Tells the registry about sessions that ended by themselves, so it doesn't grow forever. */
    @Bean
    HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
